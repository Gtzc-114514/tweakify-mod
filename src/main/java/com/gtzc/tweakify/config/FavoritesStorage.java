package com.gtzc.tweakify.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.gtzc.tweakify.util.AsyncFileWriter;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 收藏夹数据：配置项收藏、存档收藏与背包物品收藏共用一份独立的小文件。
 *
 * <p>收藏数据不进入主配置：主配置的字段表与界面选项一一对应，收藏集合是纯运行期 UI 状态，
 * 混进主配置会让“已修改/统计/档案快照”多出一批无意义的条目。
 *
 * <p>落盘复用 {@link ConfigStorage} 的原子替换与提交序号机制：
 * 序号在提交时分配，退出时的同步兜底写拿到更晚的序号，排队中的旧快照不会反向覆盖新内容。
 */
public final class FavoritesStorage {
	private static final Logger LOGGER = LoggerFactory.getLogger("tweakify-mod-favorites");

	public static final String FILE_NAME = "tweakify-mod-favorites.json";
	private static final String CONFIGS_KEY = "configs";
	private static final String WORLDS_KEY = "worlds";
	private static final String ITEMS_KEY = "items";

	// 背包物品收藏的槽位范围：与 PlayerInventory 的非装备槽位一致（快捷栏 + 主背包）。
	public static final int MIN_ITEM_FAVORITE_SLOT = 0;
	public static final int MAX_ITEM_FAVORITE_SLOT = 35;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static final Set<String> CONFIG_FAVORITES = new LinkedHashSet<>();
	private static final Set<String> WORLD_FAVORITES = new LinkedHashSet<>();
	// 槽位 -> 收藏物品；TreeMap 保证写盘顺序稳定（按槽位升序）。
	private static final Map<Integer, ItemFavorite> ITEM_FAVORITES = new TreeMap<>();
	// 热路径快照：HUD/容器每帧按槽位查询收藏，避免 synchronized 与每次复制列表；
	// 写操作与加载完成后重建，单个 volatile 资源整体发布，避免 map 与 list 分开发布的撕裂读。
	private static volatile Snapshot snapshot = Snapshot.EMPTY;

	// 一个背包收藏：槽位 + 物品标识 + 数量 + 完整物品数据（用于死亡后的变暗物品虚影）。
	// data 是客户端序列化后的物品 JSON，存储层不解析，避免依赖注册表。
	public record ItemFavorite(int slot, String itemId, int count, String data) {
		public ItemFavorite {
			if (slot < MIN_ITEM_FAVORITE_SLOT || slot > MAX_ITEM_FAVORITE_SLOT) {
				throw new IllegalArgumentException("item favorite slot out of range: " + slot);
			}
			if (itemId == null || itemId.isBlank()) {
				throw new IllegalArgumentException("item favorite id must not be blank");
			}
			count = Math.max(1, count);
		}
	}

	// 物品收藏的不可变只读视图：槽位查询与按槽位升序的列表总是来自同一版本。
	private record Snapshot(Map<Integer, ItemFavorite> view, List<ItemFavorite> list) {
		private static final Snapshot EMPTY = new Snapshot(Map.of(), List.of());
	}

	// 测试可注入的路径；生产环境走 config 目录。
	private static Path filePathOverride;
	private static volatile boolean loaded;

	private FavoritesStorage() {
	}

	public static synchronized boolean isConfigFavorite(String configName) {
		ensureLoaded();
		return configName != null && CONFIG_FAVORITES.contains(configName);
	}

	// 切换收藏并返回切换后的状态；空名字不写盘，直接按未收藏处理。
	public static synchronized boolean toggleConfigFavorite(String configName) {
		ensureLoaded();
		if (configName == null || configName.isBlank()) {
			return false;
		}
		boolean favorite = !CONFIG_FAVORITES.remove(configName);
		if (favorite) {
			CONFIG_FAVORITES.add(configName);
		}
		scheduleSave();
		return favorite;
	}

	public static synchronized boolean isWorldFavorite(String levelId) {
		ensureLoaded();
		return levelId != null && WORLD_FAVORITES.contains(levelId);
	}

	public static synchronized boolean toggleWorldFavorite(String levelId) {
		ensureLoaded();
		if (levelId == null || levelId.isBlank()) {
			return false;
		}
		boolean favorite = !WORLD_FAVORITES.remove(levelId);
		if (favorite) {
			WORLD_FAVORITES.add(levelId);
		}
		scheduleSave();
		return favorite;
	}

	public static synchronized List<String> configFavorites() {
		ensureLoaded();
		return List.copyOf(CONFIG_FAVORITES);
	}

	public static synchronized List<String> worldFavorites() {
		ensureLoaded();
		return List.copyOf(WORLD_FAVORITES);
	}

	// 槽位上的物品收藏；没有收藏时返回 null。已加载后走无锁快照，供渲染帧查询。
	public static ItemFavorite itemFavorite(int slot) {
		if (loaded) {
			return snapshot.view().get(slot);
		}
		return itemFavoriteAfterLoad(slot);
	}

	private static synchronized ItemFavorite itemFavoriteAfterLoad(int slot) {
		ensureLoaded();
		return snapshot.view().get(slot);
	}

	public static boolean isItemFavorite(int slot) {
		return itemFavorite(slot) != null;
	}

	// 记录/覆盖一个槽位的收藏：只保存可序列化的字段，物品数据由客户端传入。
	public static synchronized void setItemFavorite(int slot, String itemId, int count, String data) {
		ensureLoaded();
		if (slot < MIN_ITEM_FAVORITE_SLOT || slot > MAX_ITEM_FAVORITE_SLOT
			|| itemId == null || itemId.isBlank()) {
			return;
		}
		ITEM_FAVORITES.put(slot, new ItemFavorite(slot, itemId, Math.max(1, count), data));
		refreshItemSnapshots();
		scheduleSave();
	}

	// 取消收藏：槽位没有记录时不写盘。
	public static synchronized void clearItemFavorite(int slot) {
		ensureLoaded();
		if (ITEM_FAVORITES.remove(slot) != null) {
			refreshItemSnapshots();
			scheduleSave();
		}
	}

	// 全部物品收藏快照（按槽位升序）。已加载后直接返回不可变快照，不重复复制。
	public static List<ItemFavorite> itemFavorites() {
		if (loaded) {
			return snapshot.list();
		}
		return itemFavoritesAfterLoad();
	}

	private static synchronized List<ItemFavorite> itemFavoritesAfterLoad() {
		ensureLoaded();
		return snapshot.list();
	}

	// 已收藏槽位快照：避免外部修改内部集合。
	public static synchronized Set<Integer> itemFavoriteSlots() {
		ensureLoaded();
		return Collections.unmodifiableSet(new LinkedHashSet<>(snapshot.view().keySet()));
	}

	// 收敛世界收藏：只保留仍然存在的存档（外部删档/改名后清理悬空记录）。
	// 调用方只在读到有效的单人存档列表时调用，列表为空时不应清理以免误删。
	public static synchronized void retainWorldFavorites(Collection<String> levelIds) {
		ensureLoaded();
		Set<String> existing = new HashSet<>(levelIds);
		if (WORLD_FAVORITES.retainAll(existing)) {
			scheduleSave();
		}
	}

	// 只读快照：供收藏标签在遍历配置树时反复查询，避免外部修改内部集合。
	public static synchronized Set<String> configFavoriteSnapshot() {
		ensureLoaded();
		return Collections.unmodifiableSet(new LinkedHashSet<>(CONFIG_FAVORITES));
	}

	// 不触发磁盘加载的快照：配置列表的收藏置顶在启动早期调用，
	// 测试环境里 FabricLoader 没有游戏目录，不能在渲染/构建列表时抛 NPE。
	// 正式客户端启动时会主动调用 {@link #ensureLoaded()}，因此游戏内首次打开配置界面即可置顶。
	public static synchronized Set<String> loadedConfigFavoriteSnapshot() {
		if (!loaded) {
			return Set.of();
		}
		return Collections.unmodifiableSet(new LinkedHashSet<>(CONFIG_FAVORITES));
	}

	private static Path path() {
		return filePathOverride != null
			? filePathOverride
			: FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
	}

	// 主动加载一次收藏文件：客户端初始化时调用，确保首次打开配置界面就能按收藏置顶。
	// 加载完成后才置 loaded=true：避免其他线程在读取一半时看到空快照。
	public static synchronized void ensureLoaded() {
		if (loaded) {
			return;
		}
		loadFromDisk();
		refreshItemSnapshots();
		loaded = true;
	}

	private static void loadFromDisk() {
		Path path = path();
		if (!Files.exists(path)) {
			return;
		}
		try {
			String json = Files.readString(path);
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject()) {
				throw new JsonParseException("Favorites root must be a JSON object");
			}
			JsonObject root = parsed.getAsJsonObject();
			readSet(root.get(CONFIGS_KEY), CONFIG_FAVORITES);
			readSet(root.get(WORLDS_KEY), WORLD_FAVORITES);
			readItems(root.get(ITEMS_KEY));
			LOGGER.info("Loaded {} config favorites, {} world favorites and {} item favorites",
				CONFIG_FAVORITES.size(), WORLD_FAVORITES.size(), ITEM_FAVORITES.size());
		} catch (JsonParseException e) {
			// 内容损坏：备份后从空收藏重新开始，不让坏文件阻止游戏启动。
			LOGGER.error("Failed to parse favorites file {}, backing it up", path, e);
			clearAll();
			ConfigStorage.backupBroken(path);
		} catch (IOException e) {
			// 读取失败（权限/被占用）：保留原文件不备份，本次会话按空收藏处理。
			LOGGER.error("Failed to read favorites file {}", path, e);
			clearAll();
		} catch (RuntimeException e) {
			LOGGER.error("Failed to load favorites file {}, backing it up", path, e);
			clearAll();
			ConfigStorage.backupBroken(path);
		}
	}

	private static void clearAll() {
		CONFIG_FAVORITES.clear();
		WORLD_FAVORITES.clear();
		ITEM_FAVORITES.clear();
		refreshItemSnapshots();
	}

	// 重建物品收藏快照：只在写操作/加载/清空后调用，渲染帧只读 volatile 快照。
	private static void refreshItemSnapshots() {
		if (ITEM_FAVORITES.isEmpty()) {
			snapshot = Snapshot.EMPTY;
			return;
		}
		Map<Integer, ItemFavorite> view = Collections.unmodifiableMap(new TreeMap<>(ITEM_FAVORITES));
		snapshot = new Snapshot(view, List.copyOf(view.values()));
	}

	// 只接受字符串元素；其它类型（手工编辑写坏）静默跳过，不影响其余收藏。
	private static void readSet(JsonElement element, Set<String> target) {
		if (element == null || !element.isJsonArray()) {
			return;
		}
		for (JsonElement value : element.getAsJsonArray()) {
			if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
				continue;
			}
			String name = value.getAsString().trim();
			if (!name.isEmpty()) {
				target.add(name);
			}
		}
	}

	// 物品收藏数组：槽位越界、缺少物品 ID 或类型不符的条目静默跳过。
	private static void readItems(JsonElement element) {
		if (element == null || !element.isJsonArray()) {
			return;
		}
		for (JsonElement value : element.getAsJsonArray()) {
			if (!value.isJsonObject()) {
				continue;
			}
			JsonObject entry = value.getAsJsonObject();
			int slot = readInt(entry, "slot", -1);
			String itemId = readString(entry, "item");
			if (slot < MIN_ITEM_FAVORITE_SLOT || slot > MAX_ITEM_FAVORITE_SLOT
				|| itemId == null || itemId.isBlank()) {
				continue;
			}
			int count = Math.max(1, readInt(entry, "count", 1));
			String data = readString(entry, "data");
			ITEM_FAVORITES.put(slot, new ItemFavorite(slot, itemId, count, data));
		}
	}

	private static int readInt(JsonObject entry, String key, int fallback) {
		JsonElement element = entry.get(key);
		if (element == null || !element.isJsonPrimitive()
			|| !element.getAsJsonPrimitive().isNumber()) {
			return fallback;
		}
		try {
			return element.getAsInt();
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static String readString(JsonObject entry, String key) {
		JsonElement element = entry.get(key);
		if (element == null || !element.isJsonPrimitive()
			|| !element.getAsJsonPrimitive().isString()) {
			return null;
		}
		return element.getAsString();
	}

	// 收藏切换频率很低：每次切换提交一份完整快照即可，不做额外节流。
	private static void scheduleSave() {
		String json = toJson();
		Path path = path();
		// 序号必须在提交时分配：排队中的旧快照不能覆盖退出兜底写的新内容。
		long sequence = ConfigStorage.nextWriteSequence();
		AsyncFileWriter.execute(() -> {
			if (!ConfigStorage.writeAtomically(json, path, sequence)) {
				LOGGER.warn("Failed to save favorites to {}", path);
			}
		});
	}

	// 包私有：JSON 组装与磁盘读写拆开，测试可直接校验序列化结果。
	static String toJson() {
		JsonObject root = new JsonObject();
		root.add(CONFIGS_KEY, toJsonArray(CONFIG_FAVORITES));
		root.add(WORLDS_KEY, toJsonArray(WORLD_FAVORITES));
		root.add(ITEMS_KEY, itemsToJson());
		return GSON.toJson(root);
	}

	private static JsonArray itemsToJson() {
		JsonArray array = new JsonArray();
		for (ItemFavorite favorite : ITEM_FAVORITES.values()) {
			JsonObject entry = new JsonObject();
			entry.addProperty("slot", favorite.slot());
			entry.addProperty("item", favorite.itemId());
			entry.addProperty("count", favorite.count());
			if (favorite.data() != null && !favorite.data().isBlank()) {
				entry.addProperty("data", favorite.data());
			}
			array.add(entry);
		}
		return array;
	}

	private static JsonArray toJsonArray(Set<String> values) {
		JsonArray array = new JsonArray();
		for (String value : values) {
			array.add(value);
		}
		return array;
	}

	// 客户端退出：直接同步写当前内存快照。
	// 写盘线程随后会被关闭，排队中的旧快照可能被丢弃，因此必须有一次同步兜底。
	// 用限时版本：写盘线程卡在慢盘/被杀软占用时不能让客户端无限期卡在退出界面。
	public static synchronized void flushOnShutdown() {
		ensureLoaded();
		Path path = path();
		long sequence = ConfigStorage.nextWriteSequence();
		Boolean written = ConfigStorage.tryWriteAtomically(toJson(), path, sequence, 2000L);
		if (!Boolean.TRUE.equals(written)) {
			LOGGER.warn("Failed or timed out writing favorites synchronously on shutdown: {}", path);
		}
	}

	// 客户端退出（非阻塞）：把当前快照提交到共享写盘队列后立即返回。
	// 由 AsyncFileWriter.shutdownAsync 的非 daemon 收尾线程在后台排空队列。
	public static synchronized void flushOnShutdownAsync() {
		ensureLoaded();
		Path path = path();
		String json = toJson();
		long sequence = ConfigStorage.nextWriteSequence();
		if (!AsyncFileWriter.execute(() -> {
			if (!ConfigStorage.writeAtomically(json, path, sequence)) {
				LOGGER.warn("Failed to save favorites on shutdown: {}", path);
			}
		})) {
			LOGGER.warn("File writer already shut down; favorites may not be saved on shutdown: {}", path);
		}
	}

	// 测试钩子（生产代码不得调用）：清空内存并指向临时文件；首次查询时从该文件加载。
	public static synchronized void resetForTest(Path path) {
		clearAll();
		loaded = false;
		filePathOverride = path;
	}

	// 测试钩子（生产代码不得调用）：清空内存并恢复生产路径。
	public static synchronized void clearForTest() {
		clearAll();
		loaded = false;
		filePathOverride = null;
	}
}
