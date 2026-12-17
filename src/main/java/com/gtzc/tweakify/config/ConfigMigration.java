package com.gtzc.tweakify.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 配置迁移与旧键清洗：从原始 JSON 读取已移除/改名的旧键，写入当前配置字段，
 * 返回是否发生修正（调用方据此决定是否回写文件）。
 *
 * <p>与 {@link TweakifyModConfig} 同包：只操作配置分区的公开字段与字段表写入接口，
 * 不持有状态；新增版本迁移时在此追加方法，并在 {@code load} 的 corrected 聚合处接线。
 */
final class ConfigMigration {
	private static final Logger LOGGER = LoggerFactory.getLogger("tweakify-mod-config");

	private ConfigMigration() {
	}

	// 修正配置版本：旧文件（缺少该字段）按 0 处理并升级到当前版本。
	static boolean sanitizeConfigVersion(TweakifyModConfig config, boolean versionPresent) {
		int detected = versionPresent ? config.configVersion : 0;
		if (detected == TweakifyModConfig.CURRENT_CONFIG_VERSION) {
			return false;
		}
		LOGGER.info("Upgrading config version {} -> {}", detected, TweakifyModConfig.CURRENT_CONFIG_VERSION);
		config.configVersion = TweakifyModConfig.CURRENT_CONFIG_VERSION;
		return true;
	}

	// 版本 2：滚动列表记忆默认改为开启。版本 1 里该开关默认关闭，
	// 统一升级为开，避免旧配置文件一直停在关闭状态。
	static boolean migrateScrollListMemoryDefault(TweakifyModConfig config, int loadedVersion) {
		if (loadedVersion >= 2 || config.general.scrollListMemory) {
			return false;
		}
		LOGGER.info("Enabling scrollListMemory for configs older than version 2");
		config.general.scrollListMemory = true;
		return true;
	}

	// 版本 3：相机运动与物品分组取代旧的“运动相机横移倾斜”与“创造物品栏条目合并”。
	// 旧字段已从配置类移除，Gson 会忽略它们，因此需要从原始 JSON 里读出旧值迁移。
	static boolean migrateLegacyFeatureKeys(TweakifyModConfig config, JsonObject root) {
		boolean changed = false;
		if (!root.has("cameraMotion") && root.has("motionCameraTilt")) {
			config.functions.cameraMotion = legacyBoolean(root, "motionCameraTilt");
			changed = true;
		}
		if (!root.has("hotkeyCameraMotion") && root.has("hotkeyMotionCameraTilt")) {
			config.functions.hotkeyCameraMotion = legacyString(root, "hotkeyMotionCameraTilt");
			changed = true;
		}
		if (!root.has("itemGroups") && root.has("mergeCreativeItemEntries")) {
			config.functions.itemGroups = legacyBoolean(root, "mergeCreativeItemEntries");
			changed = true;
		}
		if (!root.has("hotkeyItemGroups") && root.has("hotkeyMergeCreativeItemEntries")) {
			config.functions.hotkeyItemGroups = legacyString(root, "hotkeyMergeCreativeItemEntries");
			changed = true;
		}
		// 更好的指令了解拆分为指令用途/指令注释后，旧快捷键迁移到新的根开关。
		if (!root.has("hotkeyBetterCommandHints") && root.has("hotkeyCommandUsageHint")) {
			config.functions.hotkeyBetterCommandHints = legacyString(root, "hotkeyCommandUsageHint");
			changed = true;
		}
		// 优化标签已移除快捷键：旧文件里的字段没有对应配置字段，Gson 会忽略；
		// 这里标记一次修正，让下一次写盘把旧键清掉。
		if (root.has("hotkeyMiniHudFpsOptimization")) {
			LOGGER.info("Removing obsolete config hotkey: hotkeyMiniHudFpsOptimization");
			changed = true;
		}
		if (changed) {
			LOGGER.info("Migrating legacy config keys");
		}
		return changed;
	}

	// 版本 4：定位栏玩家过滤由“单名单 + 模式”改为“包含/排除”两个名单。
	// 旧键不参与反序列化：从原始 JSON 读出后按当前模式写入对应名单，返回 true 让写盘时清掉旧键。
	static boolean migrateLocatorHeadOptions(TweakifyModConfig config, JsonObject root) {
		JsonElement legacy = root.get("locatorBarHeadFilterNames");
		if (legacy == null || !legacy.isJsonArray()) {
			return false;
		}
		boolean exclude = TweakifyModConfig.LOCATOR_HEAD_FILTER_EXCLUDE.equals(
			config.functions.locatorBarHeadFilter);
		List<String> target = exclude
			? config.functions.locatorBarHeadExcludedPlayers
			: config.functions.locatorBarHeadIncludedPlayers;
		if (target.isEmpty()) {
			List<String> migrated = new ArrayList<>();
			for (JsonElement name : legacy.getAsJsonArray()) {
				if (name.isJsonPrimitive() && name.getAsJsonPrimitive().isString()) {
					String value = name.getAsString().trim();
					if (!value.isEmpty()) {
						migrated.add(value);
					}
				}
			}
			// 整体替换引用：保持“名单只在写入时替换实例”的不变量，逐帧身份缓存才能正确失效。
			config.setStringList(exclude
				? TweakifyModConfig.LOCATOR_HEAD_EXCLUDED_PLAYERS_FIELD
				: TweakifyModConfig.LOCATOR_HEAD_INCLUDED_PLAYERS_FIELD, migrated);
		}
		LOGGER.info("Migrating locator filter names into {}",
			exclude ? TweakifyModConfig.LOCATOR_HEAD_EXCLUDED_PLAYERS_FIELD
				: TweakifyModConfig.LOCATOR_HEAD_INCLUDED_PLAYERS_FIELD);
		return true;
	}

	// 版本 5：盔甲架手臂并入「更好的盔甲架」父开关。
	// 旧配置里已经打开手臂的玩家自动打开父开关，避免升级后功能静默失效；
	// 已经写了新键的配置尊重用户自己的选择。
	static boolean migrateArmorStandGroup(TweakifyModConfig config, JsonObject root, int loadedVersion) {
		if (loadedVersion >= 5 || root.has(TweakifyModConfig.BETTER_ARMOR_STANDS_FIELD)) {
			return false;
		}
		if (!legacyBoolean(root, "armorStandArms")) {
			return false;
		}
		LOGGER.info("Enabling betterArmorStands for configs older than version 5");
		config.functions.betterArmorStands = true;
		return true;
	}

	// 版本 6：姿态预设代码对齐基岩版官方 13 姿势。
	// 旧代码映射到最接近的官方姿势（waving→salute、bowing→solemn、thinking→athena、cheering→honor），
	// 旧坐姿没有对应姿势，迁移时移除；列表全部由旧代码组成且全部被移除时回落到默认列表，
	// 避免升级后功能静默失效。用户主动清空的列表保持不变。
	static boolean migrateArmorStandPosePresets(TweakifyModConfig config, JsonObject root, int loadedVersion) {
		if (loadedVersion >= 6 || !root.has(TweakifyModConfig.ARMOR_STAND_POSE_PRESETS_FIELD)) {
			return false;
		}
		List<String> current = config.functions.armorStandPosePresets;
		if (current == null || current.isEmpty()) {
			// 显式 JSON null 交给后续 sanitizeAllItems 回写为空列表；主动清空同样保持不变。
			return false;
		}
		List<String> mapped = mapLegacyArmorStandPoseCodes(current);
		if (mapped.equals(current)) {
			return false;
		}
		if (mapped.isEmpty()) {
			mapped = TweakifyModConfig.defaultArmorStandPosePresets();
		}
		LOGGER.info("Migrating armor stand pose presets: {} -> {}", current, mapped);
		config.setStringList(TweakifyModConfig.ARMOR_STAND_POSE_PRESETS_FIELD, mapped);
		return true;
	}

	// 旧代码 → 基岩版官方姿势；新代码与未知代码原样保留，顺序不变，去重；可省略 minecraft: 前缀。
	static List<String> mapLegacyArmorStandPoseCodes(List<String> codes) {
		List<String> mapped = new ArrayList<>();
		if (codes == null) {
			return mapped;
		}
		for (String raw : codes) {
			if (raw == null) {
				continue;
			}
			String code = raw.trim();
			if (code.isEmpty()) {
				continue;
			}
			String normalized = code.toLowerCase(Locale.ROOT);
			if (normalized.startsWith("minecraft:")) {
				normalized = normalized.substring("minecraft:".length());
			}
			String replacement = switch (normalized) {
				case "waving" -> TweakifyModConfig.ARMOR_STAND_POSE_SALUTE;
				case "bowing" -> TweakifyModConfig.ARMOR_STAND_POSE_SOLEMN;
				case "thinking" -> TweakifyModConfig.ARMOR_STAND_POSE_ATHENA;
				case "cheering" -> TweakifyModConfig.ARMOR_STAND_POSE_HONOR;
				case "sitting" -> "";
				// 已知代码统一成小写规范形式；未知代码保留原样，不破坏用户自定义数据。
				default -> TweakifyModConfig.SUPPORTED_ARMOR_STAND_POSE_PRESETS.contains(normalized)
					? normalized : code;
			};
			if (replacement.isEmpty() || mapped.contains(replacement)) {
				continue;
			}
			mapped.add(replacement);
		}
		return mapped;
	}

	// 版本 7：固定三个高亮预设改为可自由增删的预设列表。
	// 旧字段已从配置类移除，Gson 会忽略它们，因此从原始 JSON 读取后写入新的编码列表；
	// 只保留“已启用或有选择器”的旧预设，避免给所有人凭空添加三个空预设。
	// 以键是否存在为准而不是只看版本号：迁移写入新键后不会重复执行，
	// 同时也能修复「版本已升到 7、但上次写盘中断导致旧键残留」的配置。
	static boolean migrateHighlightPresets(TweakifyModConfig config, JsonObject root) {
		JsonElement current = root.get(TweakifyModConfig.HIGHLIGHT_PRESETS_FIELD);
		// JSON null 视为缺键：旧配置里同时残留旧键时仍应迁移；显式空数组 [] 表示用户已清空，
		// 必须保留这个意图，不能再从旧键复活预设。
		boolean hasCurrentValue = current != null && !current.isJsonNull();
		if (hasCurrentValue) {
			return false;
		}
		boolean hasLegacy = false;
		List<HighlightPreset> presets = new ArrayList<>();
		for (int index = 1; index <= 3; index++) {
			String prefix = "highlightPreset" + index;
			hasLegacy |= root.has(prefix) || root.has(prefix + "Style")
				|| root.has(prefix + "Color") || root.has(prefix + "Entities");
			boolean enabled = legacyBoolean(root, prefix);
			String style = legacyStringOrDefault(root, prefix + "Style",
				TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT);
			String color = legacyStringOrDefault(root, prefix + "Color",
				TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT);
			List<String> entities = EntityHighlightMatcher.sanitizeSelectors(
				legacyStringList(root, prefix + "Entities"));
			if (!enabled && entities.isEmpty()) {
				continue;
			}
			presets.add(new HighlightPreset("Preset " + index, enabled, style, color, entities));
		}
		if (!hasLegacy) {
			return false;
		}
		config.setStringList(TweakifyModConfig.HIGHLIGHT_PRESETS_FIELD,
			HighlightPresetCodec.encodeAll(presets));
		LOGGER.info("Migrating legacy highlight presets into {} entries", presets.size());
		return true;
	}

	// 旧配置文件缺少物品列表键时补回默认值。
	// 这三个列表的空列表语义是“不做任何限制”，而不是“使用默认值”：
	// Gson 反序列化缺键会保留字段初始化器的空列表，对应功能就会静默失效。
	// 用 root.has() 而不是判断列表是否为空，是为了保留用户主动清空列表的意图。
	static boolean applyMissingListDefaults(TweakifyModConfig config, JsonObject root) {
		boolean changed = false;
		if (!root.has(TweakifyModConfig.RESTRICTED_OFFHAND_ITEMS_FIELD)) {
			LOGGER.info("Filling missing default list: {}", TweakifyModConfig.RESTRICTED_OFFHAND_ITEMS_FIELD);
			config.setStringList(TweakifyModConfig.RESTRICTED_OFFHAND_ITEMS_FIELD,
				TweakifyModConfig.defaultLightSourceItemIds());
			changed = true;
		}
		if (!root.has(TweakifyModConfig.MAIN_HAND_USE_COOLDOWN_ITEMS_FIELD)) {
			LOGGER.info("Filling missing default list: {}", TweakifyModConfig.MAIN_HAND_USE_COOLDOWN_ITEMS_FIELD);
			config.setStringList(TweakifyModConfig.MAIN_HAND_USE_COOLDOWN_ITEMS_FIELD,
				TweakifyModConfig.defaultInteractableItemIds());
			changed = true;
		}
		if (!root.has(TweakifyModConfig.OFFHAND_USE_COOLDOWN_ITEMS_FIELD)) {
			LOGGER.info("Filling missing default list: {}", TweakifyModConfig.OFFHAND_USE_COOLDOWN_ITEMS_FIELD);
			config.setStringList(TweakifyModConfig.OFFHAND_USE_COOLDOWN_ITEMS_FIELD,
				TweakifyModConfig.defaultInteractableItemIds());
			changed = true;
		}
		return changed;
	}

	private static boolean legacyBoolean(JsonObject root, String key) {
		JsonElement value = root.get(key);
		return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
			&& value.getAsBoolean();
	}

	private static String legacyStringOrDefault(JsonObject root, String key, String fallback) {
		JsonElement value = root.get(key);
		return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
			&& !value.getAsString().isBlank() ? value.getAsString() : fallback;
	}

	private static List<String> legacyStringList(JsonObject root, String key) {
		JsonElement value = root.get(key);
		if (value == null || !value.isJsonArray()) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		for (JsonElement element : value.getAsJsonArray()) {
			if (element != null && element.isJsonPrimitive()) {
				result.add(element.getAsString());
			}
		}
		return result;
	}

	private static String legacyString(JsonObject root, String key) {
		JsonElement value = root.get(key);
		return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
			? value.getAsString() : "";
	}
}
