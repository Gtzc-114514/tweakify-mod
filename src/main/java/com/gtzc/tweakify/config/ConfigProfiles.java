package com.gtzc.tweakify.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 配置档案：把当前整套配置存成命名档案，需要时一键切换。
 *
 * <p>档案独立存放在 {@code config/tweakify-mod-profiles.json}：
 * 主配置表示「当前状态」，档案表示「备选状态」。两者语义分离，
 * 主配置的体积也不会随档案数量膨胀。
 *
 * <p>加载时只覆盖档案里实际存在的字段：模组升级新增的字段保持当前值，
 * 不会被旧档案重置成默认值；档案里已废弃的字段名会被静默跳过。
 *
 * <p>失败语义分四种（{@link Result}）：档案不存在、档案文件损坏、文件读失败、写盘失败，
 * 便于命令层给出可操作的提示；文件损坏时 {@link #save} 会先备份再重建，
 * 不会静默覆盖掉已有的全部档案。
 */
public final class ConfigProfiles {
	private static final Logger LOGGER = LoggerFactory.getLogger("tweakify-mod-config");
	private static final String FILE_NAME = "tweakify-mod-profiles.json";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Type FILE_TYPE = new TypeToken<Map<String, JsonObject>>() {
	}.getType();

	// 档案文件只有一个：读-改-写整体串行化，避免并发的 save/delete 互相吞掉更新。
	// 这把锁只保护文件内容，不参与 TweakifyModConfig 的 monitor，因此不会与之形成锁环。
	private static final Object FILE_LOCK = new Object();

	private ConfigProfiles() {
	}

	// 档案操作结果：四种失败语义一一对应，
	// 避免「读失败」与「写失败」共用一个值导致命令层文案错配。
	public enum Result {
		OK,
		// 档案不存在（或参数非法）。
		NOT_FOUND,
		// 档案文件损坏，且无法安全处理（备份失败时不覆盖原文件）。
		BROKEN,
		// 文件读不出来（被独占、权限不足等），不能当作损坏处理。
		READ_FAILED,
		// 文件写入失败。
		WRITE_FAILED
	}

	// 已解析的档案：配置对象 + 档案里实际存在的字段名。
	public record Loaded(TweakifyModConfig config, Set<String> fieldNames) {
	}

	// 读取结果：profile 为 null 时用 status 区分「不存在」与「损坏」。
	public record ReadResult(Loaded profile, Result status) {
		public ReadResult {
			// profile 与 status 必须一致：避免构造出「成功但没有内容」这类矛盾状态。
			if ((status == Result.OK) != (profile != null)) {
				throw new IllegalArgumentException("ReadResult: profile and status disagree");
			}
		}

		public boolean ok() {
			return status == Result.OK;
		}
	}

	// 保存结果：带备份路径，便于在「已备份但写盘失败」时告知用户旧档案位置。
	public record SaveOutcome(Result result, Path backupPath) {
		static SaveOutcome of(Result result) {
			return new SaveOutcome(result, null);
		}
	}

	// 档案列表 + 文件状态：损坏或读失败时列表为空，调用方需要知道原因，
	// 否则 list 会误报“还没有任何档案”。
	public record NamesResult(List<String> names, Result status) {
	}

	// 已读取的档案文件：
	// corrupt = 内容无法解析，可以备份后重建；
	// readFailed = 读取本身失败（文件被独占、权限不足等），不能当作损坏处理。
	private record ProfilesFile(Map<String, JsonObject> profiles, boolean corrupt, boolean readFailed) {
		static ProfilesFile empty() {
			return new ProfilesFile(new LinkedHashMap<>(), false, false);
		}

		static ProfilesFile corrupted() {
			return new ProfilesFile(new LinkedHashMap<>(), true, false);
		}

		static ProfilesFile unreadable() {
			return new ProfilesFile(new LinkedHashMap<>(), false, true);
		}
	}

	// 档案名列表（按写入顺序），附带文件状态。
	public static NamesResult names() {
		return names(storagePath());
	}

	// 读取并解析档案。
	public static ReadResult read(String name) {
		return read(storagePath(), name);
	}

	// 把当前配置整套保存为档案（同名覆盖）。
	public static SaveOutcome save(String name, TweakifyModConfig config) {
		return save(storagePath(), name, config);
	}

	// 删除档案。
	public static Result delete(String name) {
		return delete(storagePath(), name);
	}

	// --- 包私有入口：测试注入临时路径，避免依赖 FabricLoader 环境 ---

	static NamesResult names(Path path) {
		ProfilesFile file = readAll(path);
		if (file.readFailed()) {
			return new NamesResult(List.of(), Result.READ_FAILED);
		}
		if (file.corrupt()) {
			return new NamesResult(List.of(), Result.BROKEN);
		}
		return new NamesResult(List.copyOf(file.profiles().keySet()), Result.OK);
	}

	static ReadResult read(Path path, String name) {
		if (name == null || name.isBlank()) {
			return new ReadResult(null, Result.NOT_FOUND);
		}
		ProfilesFile file = readAll(path);
		if (file.readFailed()) {
			// 读失败：既不能确认档案存在，也不能断言它损坏。
			return new ReadResult(null, Result.READ_FAILED);
		}
		if (file.corrupt()) {
			return new ReadResult(null, Result.BROKEN);
		}
		JsonObject json = file.profiles().get(name);
		if (json == null) {
			return new ReadResult(null, Result.NOT_FOUND);
		}
		try {
			TweakifyModConfig config = ConfigStorage.fromJsonTree(json);
			Set<String> fieldNames = new LinkedHashSet<>(json.keySet());
			// 档案是独立于主配置的第二条数据入口：旧档案也要跑版本迁移，
			// 否则旧档案里的 armorStandArms 会被导入、而父开关不跟着打开（功能静默失效）。
			JsonElement version = json.get("configVersion");
			int loadedVersion = version != null && !version.isJsonNull() ? config.configVersion : 0;
			if (ConfigMigration.migrateArmorStandGroup(config, json, loadedVersion)) {
				// 迁移写入的键在档案里原本不存在：补进字段名，否则 applyFrom 会跳过它。
				fieldNames.add(TweakifyModConfig.BETTER_ARMOR_STANDS_FIELD);
			}
			// 旧档案里的姿态预设代码同样要对齐基岩版官方姿势。
			// 迁移只改写已有键（root.has 才执行），键本来就在 fieldNames 里，无需补键。
			ConfigMigration.migrateArmorStandPosePresets(config, json, loadedVersion);
			// 旧档案里的固定三个高亮预设要迁移成预设列表；迁移写入的键原本不存在，
			// 必须补进 fieldNames，applyFrom 才会把它复制到目标配置。
			if (ConfigMigration.migrateHighlightPresets(config, json)) {
				fieldNames.add(TweakifyModConfig.HIGHLIGHT_PRESETS_FIELD);
			}
			return new ReadResult(new Loaded(config, Set.copyOf(fieldNames)), Result.OK);
		} catch (RuntimeException e) {
			// 单份档案损坏只影响这一份，不能连带其它档案一起失效。
			LOGGER.error("Failed to parse config profile: {}", name, e);
			return new ReadResult(null, Result.BROKEN);
		}
	}

	static SaveOutcome save(Path path, String name, TweakifyModConfig config) {
		if (name == null || name.isBlank() || config == null) {
			return SaveOutcome.of(Result.NOT_FOUND);
		}
		// 序列化在配置锁内完成（toJsonTree 是 synchronized）：与客户端线程的写共用同一把锁，
		// 避免拖滑块时存下“半新半旧”的档案（例如成对字段只更新了一半）。
		// 放在 FILE_LOCK 之外，避免两把锁嵌套形成潜在死锁。
		JsonObject profile = config.toJsonTree();
		synchronized (FILE_LOCK) {
			ProfilesFile file = readAll(path);
			if (file.readFailed()) {
				// 读不出来时既不能备份也不能重建：直接报读失败，绝不覆盖原文件。
				return SaveOutcome.of(Result.READ_FAILED);
			}
			Path backupPath = null;
			if (file.corrupt()) {
				// 损坏的档案文件不直接覆盖：先备份再重建，避免一次性丢掉已有的全部档案。
				backupPath = ConfigStorage.backupBrokenTo(path);
				if (backupPath == null) {
					return SaveOutcome.of(Result.BROKEN);
				}
				file = ProfilesFile.empty();
			}
			Map<String, JsonObject> profiles = file.profiles();
			profiles.put(name, profile);
			return new SaveOutcome(writeAll(path, profiles) ? Result.OK : Result.WRITE_FAILED, backupPath);
		}
	}

	static Result delete(Path path, String name) {
		if (name == null || name.isBlank()) {
			return Result.NOT_FOUND;
		}
		synchronized (FILE_LOCK) {
			ProfilesFile file = readAll(path);
			if (file.readFailed()) {
				return Result.READ_FAILED;
			}
			if (file.corrupt()) {
				// 文件损坏时既不删也不覆盖：留给 save 走「备份后重建」的流程。
				return Result.BROKEN;
			}
			if (file.profiles().remove(name) == null) {
				return Result.NOT_FOUND;
			}
			return writeAll(path, file.profiles()) ? Result.OK : Result.WRITE_FAILED;
		}
	}

	private static ProfilesFile readAll(Path path) {
		if (!Files.exists(path)) {
			return ProfilesFile.empty();
		}
		String json;
		try {
			json = Files.readString(path);
		} catch (IOException e) {
			// 读失败不等于内容损坏：不能把内容完好的文件当成损坏搬走并清空。
			LOGGER.error("Failed to read config profiles", e);
			return ProfilesFile.unreadable();
		}
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject()) {
				throw new JsonParseException("Profiles root must be a JSON object");
			}
			// 逐条校验：Map<String, JsonObject> 的类型参数在运行期被擦除，
			// 直接交给 Gson 会把 {"bad": 42} 静默塞成 JsonPrimitive（堆污染），
			// 导致 list 能列出它、load 却报损坏。这里显式跳过非对象条目。
			Map<String, JsonObject> profiles = new LinkedHashMap<>();
			for (Map.Entry<String, JsonElement> entry : parsed.getAsJsonObject().entrySet()) {
				if (!entry.getValue().isJsonObject()) {
					LOGGER.warn("Ignoring non-object profile entry: {}", entry.getKey());
					continue;
				}
				profiles.put(entry.getKey(), entry.getValue().getAsJsonObject());
			}
			return new ProfilesFile(profiles, false, false);
		} catch (JsonParseException | IllegalStateException e) {
			LOGGER.error("Failed to parse config profiles, treating as broken", e);
			return ProfilesFile.corrupted();
		}
	}

	private static boolean writeAll(Path path, Map<String, JsonObject> profiles) {
		return ConfigStorage.writeAtomically(GSON.toJson(profiles, FILE_TYPE), path);
	}

	private static Path storagePath() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
	}
}
