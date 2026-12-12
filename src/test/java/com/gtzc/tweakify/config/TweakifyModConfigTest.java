package com.gtzc.tweakify.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtzc.tweakify.util.AsyncFileWriter;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TweakifyModConfigTest {
	// CI 的共享 runner 可能在线程调度与慢盘上停顿数百毫秒；等待上限放宽只影响失败场景的耗时，
	// 正常路径仍然立即返回。
	private static final long DRAIN_TIMEOUT_MILLIS = 15_000L;
	private static final long START_TIMEOUT_SECONDS = 10L;
	// 锁未被占用时 setter 应立即完成；上限取 1500ms（低于 save() 内部 2000ms 的等待超时），
	// 保留对「有界持锁」的判别力。
	private static final long PROBE_TIMEOUT_MILLIS = 1_500L;

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			latch.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// 轮询线程状态：只要状态在超时前到达就返回 true，不依赖单次采样时机。
	private static boolean awaitThreadState(Thread thread, Thread.State state, long timeoutSeconds)
			throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
		while (thread.getState() != state && System.nanoTime() < deadline) {
			Thread.sleep(5L);
		}
		return thread.getState() == state;
	}

	// 读取线程此刻持有的监视器列表：直接判定「等待期间是否持锁」，不依赖任何耗时阈值。
	// ThreadMXBean 的三参重载只接受 id 数组，且 Thread.getId() 在 Java 19 起已废弃。
	private static boolean holdsMonitor(Thread thread, Object monitor) {
		ThreadInfo[] infos = ManagementFactory.getThreadMXBean()
			.getThreadInfo(new long[] {thread.threadId()}, true, false);
		if (infos == null || infos.length == 0 || infos[0] == null) {
			return false;
		}
		int target = System.identityHashCode(monitor);
		return Arrays.stream(infos[0].getLockedMonitors())
			.anyMatch(locked -> locked.getIdentityHashCode() == target);
	}

	@BeforeAll
	static void bootstrapMinecraft() {
		// 注册表在首次访问前必须初始化，否则 BuiltInRegistries 会抛异常；
		// bootStrap 依赖版本信息，单测环境下需先手动探测。
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@TempDir
	Path tempDir;

	private Path configPath() {
		return tempDir.resolve("tweakify-mod.json");
	}

	private static HighlightPreset preset(String name, boolean enabled, String... entities) {
		return new HighlightPreset(name, enabled, TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT,
			TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, List.of(entities));
	}

	// 直接按字段名写入原始值：模拟 Gson 把 JSON null / 非法内容赋给字段的结果。
	private static void setRawField(TweakifyModConfig config, String name, Object value) {
		config.setFieldRaw(name, value);
	}

	// --- 分区校验器覆盖断言 ---

	// 测试用分区：只声明一个数值字段，构造期执行覆盖断言。
	private static final class ProbeSection extends ConfigSection {
		volatile int value = 0;

		ProbeSection(List<String> sanitizedFieldNames) {
			assertSanitizerCoverage(sanitizedFieldNames);
		}
	}

	@Nested
	class LoadAndDefaults {

		// --- load() ---

		@Test
		void loadCreatesDefaultFileWhenMissing() {
			Path path = configPath();
			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(Files.exists(path), "default config file should be created");
			assertTrue(config.functions.blockOffhandFallback);
			assertEquals("zh_cn", config.general.language);
			assertTrue(config.general.followSystemLanguage);
			assertFalse(config.functions.interceptBlockInteraction);
			assertFalse(config.functions.interceptEntityInteraction);
			assertFalse(config.functions.miningCooldown);
			assertTrue(config.functions.useCooldown);
			assertFalse(config.functions.mainHandUseCooldown);
			assertFalse(config.functions.offhandUseCooldown);
			assertFalse(config.modified.disableUseItemSlowdown);
			assertFalse(config.modified.disableHurtShake);
			assertFalse(config.functions.disableFlightDrift);
			assertFalse(config.functions.flightDriftVertical);
			assertFalse(config.modified.disableHurtTint);
			assertFalse(config.functions.disableDimensionTeleport);
			assertTrue(config.functions.disableNetherPortalTeleport);
			assertTrue(config.functions.disableEndPortalTeleport);
			assertFalse(config.modified.disableUnderwaterMiningPenalty);
			assertFalse(config.modified.disableAirMiningPenalty);
			assertFalse(config.functions.attackRangeDisplay);
			assertEquals("flat", config.functions.attackRangeDisplayMode);
			assertEquals("wireframe", config.functions.attackRangeRenderMode);
			assertFalse(config.functions.attackRangeIncludeSelf);
			assertEquals(48, config.functions.attackRangeMaxDistance);
			assertEquals(64, config.functions.attackRangeMaxTargets);
			assertEquals(32, config.functions.highlightSingleLayerBedrockMaxMarkers);
			assertTrue(config.getAttackRangeEntities().isEmpty());
			assertFalse(config.modified.nightVisionFadeOut);
			assertFalse(config.modified.enchantmentLevelArabic);
			assertFalse(config.fix.fixBoatStuckOnDirtPath);
			assertTrue(config.getNetherPortalTeleportBlacklist().isEmpty());
			assertTrue(config.getEndPortalTeleportBlacklist().isEmpty());
			assertTrue(config.getEndGatewayTeleportBlacklist().isEmpty());
			assertTrue(config.functions.disableEndGatewayTeleport, "end gateway teleport is blocked by default");
			assertEquals("G,C", config.general.hotkeyOpenConfigGui, "open config hotkey should default to G + C");
			assertEquals("", config.functions.hotkeyMiningCooldown, "toggle hotkeys should default to unset");
			assertEquals("", config.functions.hotkeyUseCooldown);
			assertEquals("", config.functions.hotkeyPickFluidBucket);
			assertEquals("", config.functions.hotkeySurvivalPickBlock);
			assertEquals("", config.modified.hotkeyDisableOverlayEffects);
			assertEquals("", config.functions.hotkeyDisableFlightDrift);
			List<String> items = config.getRestrictedOffhandItems();
			assertTrue(items.contains("minecraft:torch"), "default list should contain torch");
			assertEquals(items.size(), items.stream().distinct().count(), "default list must not contain duplicates");
			assertTrue(config.getMainHandUseCooldownItems().contains("minecraft:stone"), "main hand list should contain stone");
			assertTrue(config.getOffhandUseCooldownItems().contains("minecraft:stone"), "offhand list should contain stone");
		}


		@Test
		void loadParsesValidConfig() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "blockOffhandFallback": false,
				  "interceptBlockInteraction": false,
				  "interceptEntityInteraction": true,
				  "restrictedOffhandItems": ["minecraft:torch", "minecraft:lantern"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertFalse(config.functions.blockOffhandFallback);
			assertFalse(config.functions.interceptBlockInteraction);
			assertTrue(config.functions.interceptEntityInteraction);
			assertEquals(List.of("minecraft:torch", "minecraft:lantern"), config.getRestrictedOffhandItems());
		}

		// 旧配置里的已移除键不能导致整份配置被判定损坏；已知字段照常读取，
		// 新快照也不再写回该键。
		@Test
		void loadIgnoresRemovedRegistryPickerEntityModelsKey() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "registryPickerEntityModels": false,
				  "betterRegistryPicker": false,
				  "language": "en_us"
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertFalse(config.general.betterRegistryPicker, "known fields should still load");
			assertEquals("en_us", config.general.language);
			assertFalse(config.toJsonTree().has("registryPickerEntityModels"),
				"removed config key must not be written back");
		}


		@Test
		void loadParsesHotkeysAndSaveRoundTrips() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "hotkeyMiningCooldown": "X",
				  "hotkeyUseCooldown": "Y",
				  "hotkeySurvivalPickBlock": "Z",
				  "hotkeyOpenConfigGui": "G,C"
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals("X", config.functions.hotkeyMiningCooldown);
			assertEquals("Y", config.functions.hotkeyUseCooldown);
			assertEquals("Z", config.functions.hotkeySurvivalPickBlock);
			assertEquals("G,C", config.general.hotkeyOpenConfigGui);

			config.general.hotkeyOpenConfigGui = "H,J";
			assertTrue(config.save());
			TweakifyModConfig reloaded = TweakifyModConfig.load(path);
			assertEquals("H,J", reloaded.general.hotkeyOpenConfigGui);
			assertEquals("X", reloaded.functions.hotkeyMiningCooldown);
		}


		@Test
		void loadBacksUpBrokenJsonAndWritesDefaults() throws IOException {
			Path path = configPath();
			Files.writeString(path, "{ this is not json");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.functions.blockOffhandFallback, "fallback defaults should apply");
			assertTrue(Files.exists(path), "a new default config should be written");
			try (Stream<Path> backups = Files.list(tempDir)) {
				long backupCount = backups
					.filter(p -> p.getFileName().toString().startsWith("tweakify-mod.json.broken-"))
					.count();
				assertEquals(1, backupCount, "broken config should be backed up exactly once");
			}
		}


		// 列表里混入数字/布尔元素时，旧版 Gson 会按 List<String> 泛型把它们转成字符串再清洗；
		// 拆分后必须保持同样行为，不能因为元素类型不匹配把整份配置判定为损坏。
		@Test
		void loadCoercesNonStringListElements() throws IOException {
			Path path = configPath();
			Files.writeString(path, "{\"restrictedOffhandItems\": [1, true]}");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("minecraft:1", "minecraft:true"), config.getRestrictedOffhandItems());
			try (Stream<Path> files = Files.list(tempDir)) {
				assertFalse(files.anyMatch(file -> file.getFileName().toString().contains(".broken-")),
					"non-string list elements must not be treated as a broken config");
			}
		}


		// 列表字段在配置文件里写成 null：必须回写空列表，不能留到 rebuildCache 抛 NPE。
		@Test
		void loadReplacesNullItemListWithEmptyList() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "restrictedOffhandItems": null,
				  "highlightPresets": null
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.getRestrictedOffhandItems().isEmpty(), "null list should load as an empty list");
			assertTrue(config.getHighlightPresets().isEmpty());
			String rewritten = Files.readString(path);
			assertTrue(rewritten.contains("\"restrictedOffhandItems\": []"),
				"null list should be rewritten as an empty array");
		}


		// 快捷键字段在配置文件里写成 null：必须回写空字符串。
		// 否则 MaLiLib 的 KeybindMulti.setValueFromString 会在 String.split 处抛 NPE，进游戏即崩。
		@Test
		void loadReplacesNullHotkeyWithEmptyString() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "hotkeyOpenConfigGui": null,
				  "hotkeyMiningCooldown": null
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals("", config.general.hotkeyOpenConfigGui, "null hotkey should load as an empty binding");
			assertEquals("", config.functions.hotkeyMiningCooldown);
			String rewritten = Files.readString(path);
			assertTrue(rewritten.contains("\"hotkeyOpenConfigGui\": \"\""),
				"null hotkey should be rewritten as an empty string");
		}


		// 列表字段写成非数组（类型不匹配）：整个配置回退默认值，并把损坏文件备份。
		@Test
		void loadFallsBackWhenListHasWrongType() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "restrictedOffhandItems": 42
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.getRestrictedOffhandItems().contains("minecraft:torch"),
				"defaults should be restored when a list has the wrong JSON type");
			try (Stream<Path> backups = Files.list(tempDir)) {
				assertEquals(1, backups
					.filter(p -> p.getFileName().toString().startsWith("tweakify-mod.json.broken-"))
					.count(), "broken config should be backed up once");
			}
		}


		@Test
		void loadHandlesNullRoot() throws IOException {
			Path path = configPath();
			Files.writeString(path, "null");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.functions.blockOffhandFallback);
			assertTrue(Files.exists(path));
		}


		@Test
		void loadKeepsExistingFileOnReadError() throws IOException {
			// 把配置路径指向一个目录：读取会抛 IOException，原路径必须原样保留。
			Path dir = tempDir.resolve("config-is-a-directory");
			Files.createDirectories(dir);

			TweakifyModConfig config = TweakifyModConfig.load(dir);

			assertTrue(config.functions.blockOffhandFallback, "in-memory defaults should still apply");
			assertTrue(Files.isDirectory(dir), "existing path must not be replaced or backed up");
		}


		// 新功能开关的默认值与快捷键默认值。
		@Test
		void loadDefaultsNewFeatureFields() {
			TweakifyModConfig config = TweakifyModConfig.load(configPath());

			assertFalse(config.functions.piglinGoldArmorSwap);
			assertEquals(TweakifyModConfig.PIGLIN_ARMOR_SWAP_AUTO, config.functions.piglinGoldArmorSwapMode);
			assertFalse(config.functions.chatInputMemory);
			assertFalse(config.optimization.signTextOptimization,
				"sign text optimization should be off by default");
			assertTrue(config.functions.disabledSpawnAllowPlayerSpawn, "player spawning should be allowed by default");
			assertEquals("", config.functions.hotkeyPiglinGoldArmorSwap);
			assertFalse(config.functions.helpfulBlockSelection, "helpful block selection should be off by default");
			assertFalse(config.modified.hideChatSigning, "chat signing hiding should be off by default");
			assertFalse(config.modified.customWindowIcon, "custom window icon should be off by default");
			assertEquals("", config.modified.customWindowIconPath, "icon path should be empty by default");
		}


		@Test
		void loadDefaultsMissingInteractionSwitches() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "restrictedOffhandItems": ["minecraft:torch"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertFalse(config.functions.interceptBlockInteraction, "block interaction interception should default to off");
			assertFalse(config.functions.interceptEntityInteraction, "entity interaction interception should default to off");
			assertEquals("G,C", config.general.hotkeyOpenConfigGui, "open config hotkey should default to G + C");
			assertEquals("", config.functions.hotkeyUseCooldown, "toggle hotkeys should default to unset");
			assertEquals("", config.functions.hotkeyMiningCooldown);
			assertEquals("", config.functions.hotkeySurvivalPickBlock);
		}


		// 旧配置缺少物品列表键：必须补回默认值，
		// 否则“受限副手物品”与“主/副手使用冷却”会因空列表而静默失效。
		@Test
		void loadFillsMissingItemListDefaults() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 2,
				  "language": "en_us"
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.getRestrictedOffhandItems().contains("minecraft:torch"),
				"missing list key should be filled with the light source defaults");
			assertTrue(config.getMainHandUseCooldownItems().contains("minecraft:stone"),
				"missing main hand list should be filled with the interactable defaults");
			assertTrue(config.getOffhandUseCooldownItems().contains("minecraft:stone"),
				"missing offhand list should be filled with the interactable defaults");
			String rewritten = Files.readString(path);
			assertTrue(rewritten.contains("\"restrictedOffhandItems\""),
				"filled defaults should be written back to disk");
		}


		// 用户主动写成空数组的列表必须保持为空，不能被默认值覆盖。
		@Test
		void loadKeepsExplicitlyEmptyItemLists() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 2,
				  "restrictedOffhandItems": [],
				  "mainHandUseCooldownItems": [],
				  "offhandUseCooldownItems": []
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.getRestrictedOffhandItems().isEmpty(),
				"explicitly empty list must be preserved");
			assertTrue(config.getMainHandUseCooldownItems().isEmpty());
			assertTrue(config.getOffhandUseCooldownItems().isEmpty());
		}


		@Test
		void loadParsesNewCooldownFields() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "miningCooldown": true,
				  "useCooldown": true,
				  "mainHandUseCooldown": false,
				  "offhandUseCooldown": false,
				  "hotkeyMiningCooldown": "X",
				  "hotkeyUseCooldown": "Y",
				  "mainHandUseCooldownItems": ["minecraft:apple"],
				  "offhandUseCooldownItems": ["minecraft:stone"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.functions.miningCooldown);
			assertTrue(config.functions.useCooldown);
			assertFalse(config.functions.mainHandUseCooldown);
			assertFalse(config.functions.offhandUseCooldown);
			assertEquals("X", config.functions.hotkeyMiningCooldown);
			assertEquals("Y", config.functions.hotkeyUseCooldown);
			assertEquals(List.of("minecraft:apple"), config.getMainHandUseCooldownItems());
			assertEquals(List.of("minecraft:stone"), config.getOffhandUseCooldownItems());
		}
	}

	@Nested
	class Migration {

		@Test
		void loadUpgradesMissingConfigVersion() throws IOException {
			Path path = configPath();
			Files.writeString(path, "{\"language\":\"en_us\"}");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(TweakifyModConfig.CURRENT_CONFIG_VERSION, config.configVersion);
			assertTrue(Files.readString(path).contains("\"configVersion\""),
				"upgraded version should be written back");
		}


		// 旧版“运动相机横移倾斜 / 创造物品栏条目合并”字段已移除，读取时必须迁移到新开关与快捷键。
		@Test
		void loadMigratesLegacyCameraAndItemGroupKeys() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 2,
				  "motionCameraTilt": true,
				  "hotkeyMotionCameraTilt": "K",
				  "mergeCreativeItemEntries": true,
				  "hotkeyMergeCreativeItemEntries": "L"
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.functions.cameraMotion, "legacy motionCameraTilt should migrate to cameraMotion");
			assertEquals("K", config.functions.hotkeyCameraMotion);
			assertTrue(config.functions.itemGroups, "legacy mergeCreativeItemEntries should migrate to itemGroups");
			assertEquals("L", config.functions.hotkeyItemGroups);
			assertEquals(TweakifyModConfig.CURRENT_CONFIG_VERSION, config.configVersion);
			String rewritten = Files.readString(path);
			assertTrue(rewritten.contains("\"cameraMotion\": true"), "migrated value should be written back");
			assertTrue(rewritten.contains("\"itemGroups\": true"));
			assertTrue(rewritten.contains("\"hotkeyCameraMotion\": \"K\""));
			assertTrue(rewritten.contains("\"hotkeyItemGroups\": \"L\""));
		}


		// 版本 4：定位栏单名单 + 模式迁移成 included/excluded 双名单，描边粗细数字迁移成四档代码。
		@Test
		void loadMigratesLocatorFilterNamesAndBorderThickness() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 3,
				  "locatorBarHeadFilter": "exclude",
				  "locatorBarHeadFilterNames": ["Notch", "jeb_"],
				  "locatorBarHeadBorderThickness": 2
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("Notch", "jeb_"), config.functions.locatorBarHeadExcludedPlayers,
				"EXCLUDE 模式的旧名单应迁移到排除名单");
			assertTrue(config.functions.locatorBarHeadIncludedPlayers.isEmpty());
			assertEquals(TweakifyModConfig.LOCATOR_HEAD_BORDER_THICK,
				config.functions.locatorBarHeadBorderThickness, "旧数字 2 应迁移为粗档");
			assertEquals(TweakifyModConfig.CURRENT_CONFIG_VERSION, config.configVersion);
			String rewritten = Files.readString(path);
			assertFalse(rewritten.contains("locatorBarHeadFilterNames"), "旧键应在下次写盘时移除");
			assertTrue(rewritten.contains("\"locatorBarHeadExcludedPlayers\""));
			assertTrue(rewritten.contains("\"locatorBarHeadBorderThickness\": \"thick\""));
		}


		// 版本 4：默认（all）/ 包含模式下，旧名单迁移到包含名单，旧整数 1 迁移为 normal。
		@Test
		void loadMigratesLegacyLocatorFilterNamesIntoIncludedList() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 3,
				  "locatorBarHeadFilterNames": ["Alice"],
				  "locatorBarHeadBorderThickness": 1
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("Alice"), config.functions.locatorBarHeadIncludedPlayers,
				"默认/包含模式的旧名单应迁移到包含名单");
			assertTrue(config.functions.locatorBarHeadExcludedPlayers.isEmpty());
			assertEquals(TweakifyModConfig.LOCATOR_HEAD_BORDER_NORMAL,
				config.functions.locatorBarHeadBorderThickness, "旧数字 1 应迁移为标准档");
			assertFalse(Files.readString(path).contains("locatorBarHeadFilterNames"), "旧键应在写盘后消失");
		}


		@Test
		void loadIgnoresRemovedMiniHudHotkey() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 3,
				  "miniHudFpsOptimization": true,
				  "hotkeyMiniHudFpsOptimization": "M"
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.optimization.miniHudFpsOptimization, "optimization switch should still load");
			String rewritten = Files.readString(path);
			assertFalse(rewritten.contains("hotkeyMiniHudFpsOptimization"),
				"obsolete hotkey field should be removed on the next save");
		}


		// 版本 5：盔甲架手臂并入「更好的盔甲架」父开关，旧配置必须自动打开父开关。
		@Test
		void loadMigratesArmorStandArmsIntoParentSwitch() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 4,
				  "armorStandArms": true
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.functions.armorStandArms, "手臂开关本身保留");
			assertTrue(config.functions.betterArmorStands, "旧配置的手臂开启应自动打开父开关");
			assertEquals(TweakifyModConfig.CURRENT_CONFIG_VERSION, config.configVersion);
			assertTrue(Files.readString(path).contains("\"betterArmorStands\": true"));
		}

		// 已经写了新键的配置尊重用户选择，不再由旧手臂开关覆盖。
		@Test
		void loadKeepsExplicitBetterArmorStandsValue() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 4,
				  "armorStandArms": true,
				  "betterArmorStands": false
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertFalse(config.functions.betterArmorStands);
		}

		// 缺版本号的旧配置同样要跑 v5 迁移（loadedVersion 按 0 处理）。
		@Test
		void loadMigratesArmorStandsWithoutVersionField() throws IOException {
			Path path = configPath();
			Files.writeString(path, "{\"armorStandArms\": true}");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.functions.betterArmorStands);
		}

		// JSON null 等同于缺版本号：版本号必须被重写为当前版本，且与迁移判定保持一致，
		// 不能出现「版本号看起来已是最新、迁移却按旧版本处理」的矛盾。
		@Test
		void loadTreatsNullConfigVersionAsMissing() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": null,
				  "armorStandArms": true
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(TweakifyModConfig.CURRENT_CONFIG_VERSION, config.configVersion);
			assertTrue(config.functions.betterArmorStands, "null 版本号按旧配置跑 v5 迁移");
			assertTrue(Files.readString(path).contains(
				"\"configVersion\": " + TweakifyModConfig.CURRENT_CONFIG_VERSION),
				"null 版本号应被重写为当前版本");
		}

		// 姿态预设是代码列表而不是物品 ID 列表：清洗不得把它写成命名空间形式，
		// 否则 ArmorStandPoses.resolve 全部落空、姿态功能静默失效。
		@Test
		void loadKeepsArmorStandPosePresetCodes() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 6,
				  "armorStandPosePresets": ["default", "salute", "honor"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("default", "salute", "honor"), config.functions.armorStandPosePresets);
			assertTrue(Files.readString(path).contains("\"default\""), "写盘后仍是裸代码");
			// 再读一次：确认不会被第二次加载清洗。
			assertEquals(List.of("default", "salute", "honor"),
				TweakifyModConfig.load(path).functions.armorStandPosePresets);
		}

		// v5 的自建姿态代码映射到基岩版官方 13 姿势；没有对应姿势的坐姿被移除。
		@Test
		void loadMigratesLegacyArmorStandPosePresets() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 5,
				  "armorStandPosePresets": ["default", "sitting", "waving", "bowing", "thinking", "cheering"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("default", "salute", "solemn", "athena", "honor"),
				config.functions.armorStandPosePresets);
			assertEquals(TweakifyModConfig.CURRENT_CONFIG_VERSION, config.configVersion);
		}

		// 只选了旧坐姿：迁移后为空会回落到默认列表，避免升级后姿态功能静默失效。
		@Test
		void loadFallsBackToDefaultPosePresetsWhenAllLegacyCodesAreDropped() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 5,
				  "armorStandPosePresets": ["sitting"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(TweakifyModConfig.defaultArmorStandPosePresets(),
				config.functions.armorStandPosePresets);
		}

		// 用户主动清空的列表保持不变：迁移不能把功能重新打开。
		@Test
		void loadKeepsEmptyPosePresetList() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 5,
				  "armorStandPosePresets": []
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.functions.armorStandPosePresets.isEmpty());
		}

		// 显式 null 列表交给 sanitizeAllItems 回写为空列表：迁移不能抛 NPE 导致整份配置回退默认。
		@Test
		void loadKeepsOtherSettingsWhenPosePresetListIsNull() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 5,
				  "blockOffhandFallback": false,
				  "armorStandPosePresets": null
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertFalse(config.functions.blockOffhandFallback, "其它设置不能被重置");
			assertTrue(config.functions.armorStandPosePresets.isEmpty(), "null 应被清洗为空列表");
		}

		// 旧代码大小写、命名空间与重复项：统一规范化后映射并去重。
		@Test
		void loadMigratesMixedCaseLegacyPresetCodes() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 5,
				  "armorStandPosePresets": ["MINECRAFT:Waving", "salute", "Salute", "Sitting"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("salute"), config.functions.armorStandPosePresets);
		}

		// 已是 v6 的配置不再迁移：手工写入的旧代码原样保留（运行时会被忽略，文档已说明）。
		@Test
		void loadDoesNotRewriteLegacyCodesInCurrentVersion() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 6,
				  "armorStandPosePresets": ["waving"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("waving"), config.functions.armorStandPosePresets);
		}

		// 版本 7：旧三个固定预设迁移为预设列表，顺序保持 1 → 2 → 3；
		// 未启用且没有选择器的空预设不写入，避免凭空多出空项。
		@Test
		void loadMigratesLegacyHighlightPresets() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 6,
				  "highlightPreset1": true,
				  "highlightPreset1Entities": ["minecraft:item", "bad id!"],
				  "highlightPreset2": true,
				  "highlightPreset2Style": "rainbow",
				  "highlightPreset2Color": "red",
				  "highlightPreset2Entities": ["zombie", "minecraft:*"],
				  "highlightPreset3": false,
				  "highlightPreset3Entities": []
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(2, config.highlightPresetCount(), "empty disabled preset 3 should be dropped");
			HighlightPreset first = config.highlightPresetAt(0);
			HighlightPreset second = config.highlightPresetAt(1);
			assertNotNull(first);
			assertNotNull(second);
			assertEquals("Preset 1", first.name());
			assertTrue(first.enabled());
			assertEquals(List.of("minecraft:item"), first.entities());
			assertEquals("Preset 2", second.name());
			assertEquals("rainbow", second.style());
			assertEquals("red", second.color());
			assertEquals(List.of("minecraft:zombie", "minecraft:*"), second.entities());

			String rewritten = Files.readString(path);
			assertTrue(rewritten.contains("\"highlightPresets\""), "new preset list should be written back");
			assertFalse(rewritten.contains("\"highlightPreset1\""), "legacy keys should be removed on save");
		}

		@Test
		void loadDoesNotCreateEmptyPresetsFromLegacyConfig() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 6,
				  "highlightPreset1": false,
				  "highlightPreset2": false,
				  "highlightPreset3": false,
				  "highlightPreset1Entities": [],
				  "highlightPreset2Entities": [],
				  "highlightPreset3Entities": []
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.getHighlightPresets().isEmpty());
		}

		// 新字段显式写成 null 等同于缺键：旧预设仍应迁移；显式空数组则尊重“已清空”。
		@Test
		void loadMigratesLegacyPresetsWhenNewFieldIsNull() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 6,
				  "highlightPresets": null,
				  "highlightPreset1": true,
				  "highlightPreset1Entities": ["minecraft:item"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(1, config.highlightPresetCount());
			assertEquals(List.of("minecraft:item"), config.highlightPresetAt(0).entities());
		}

		@Test
		void loadKeepsExplicitlyEmptyNewPresetList() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 6,
				  "highlightPresets": [],
				  "highlightPreset1": true,
				  "highlightPreset1Entities": ["minecraft:item"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertTrue(config.getHighlightPresets().isEmpty(), "显式空数组不能被旧预设复活");
		}

		// 版本号已是 7、但新键缺失且旧键残留（异常中断/手工编辑）：仍应能恢复预设。
		@Test
		void loadMigratesLegacyPresetsEvenWhenVersionIsSeven() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "configVersion": 7,
				  "highlightPreset1": true,
				  "highlightPreset1Entities": ["minecraft:item"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(1, config.highlightPresetCount());
		}
	}

	@Nested
	class SerializationAndPersistence {

		// 异步写盘路径：序列化与落盘分开后，两者组合必须与同步 save() 结果一致。
		@Test
		void toJsonAndWriteJsonRoundTripLikeSave() {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = false;
			config.general.hotkeyOpenConfigGui = "H,J";
			config.replaceMainHandUseCooldownItems(List.of("minecraft:apple"));

			String json = config.toJson();
			assertTrue(json.contains("\"blockOffhandFallback\": false"),
				"toJson should serialize the current values");
			assertTrue(config.writeJson(json, config.allocateWriteSequence()),
				"writeJson should write the given text");

			TweakifyModConfig reloaded = TweakifyModConfig.load(path);
			assertFalse(reloaded.functions.blockOffhandFallback);
			assertEquals("H,J", reloaded.general.hotkeyOpenConfigGui);
			assertEquals(List.of("minecraft:apple"), reloaded.getMainHandUseCooldownItems());
		}


		// --- save() / restoreSnapshot() ---

		@Test
		void saveWritesReadableConfig() {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = false;
			config.functions.interceptBlockInteraction = false;
			config.functions.interceptEntityInteraction = true;
			config.replaceRestrictedOffhandItems(List.of("minecraft:torch"));

			assertTrue(config.save());

			TweakifyModConfig reloaded = TweakifyModConfig.load(path);
			assertFalse(reloaded.functions.blockOffhandFallback);
			assertFalse(reloaded.functions.interceptBlockInteraction);
			assertTrue(reloaded.functions.interceptEntityInteraction);
			assertEquals(List.of("minecraft:torch"), reloaded.getRestrictedOffhandItems());
		}


		// 退出兜底：不经过写盘队列，直接同步写当前内存快照。
		@Test
		void writeSynchronouslyWritesCurrentSnapshot() {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = false;
			config.general.hotkeyOpenConfigGui = "H,J";

			assertEquals(Boolean.TRUE, config.writeSynchronously());

			TweakifyModConfig reloaded = TweakifyModConfig.load(path);
			assertFalse(reloaded.functions.blockOffhandFallback);
			assertEquals("H,J", reloaded.general.hotkeyOpenConfigGui);
		}


		// 退出同步兜底写分配更晚的落盘序号：真正入队但延迟执行的旧任务必须被跳过，
		// 不能在同步写之后把磁盘覆盖回旧快照。
		@Test
		void writeSynchronouslyWinsOverStaleQueuedWrite() throws Exception {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = false;

			CountDownLatch blocked = new CountDownLatch(1);
			CountDownLatch release = new CountDownLatch(1);
			AsyncFileWriter.execute(() -> {
				blocked.countDown();
				awaitQuietly(release);
			});

			try {
				assertTrue(blocked.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS), "the writer should be blocked");
				// 真正入队：序号必须在 prepareSaveHandle 提交时分配；
				// 若改成执行期分配，旧任务会在同步写之后拿到更大序号并把磁盘覆盖回旧值。
				AsyncFileWriter.WriteHandle stale = config.prepareSaveHandle();
				assertTrue(stale != null, "the stale snapshot should be queued");

				config.functions.blockOffhandFallback = true;
				assertEquals(Boolean.TRUE, config.writeSynchronously());

				release.countDown();
				assertTrue(Boolean.TRUE.equals(AsyncFileWriter.await(stale, DRAIN_TIMEOUT_MILLIS, false)),
					"the stale queued task should be skipped as already covered");

				assertTrue(TweakifyModConfig.load(path).functions.blockOffhandFallback,
					"the stale queued task must not overwrite the synchronous snapshot");
			} finally {
				release.countDown();
				AsyncFileWriter.drain(DRAIN_TIMEOUT_MILLIS);
			}
		}


		// 写锁被占用时必须区分“锁超时”（null）与“写盘失败”（false）。
		@Test
		void writeSynchronouslyReportsLockTimeout() throws Exception {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			ReentrantLock lock = ConfigStorage.writeLockForTest();
			CountDownLatch locked = new CountDownLatch(1);
			CountDownLatch release = new CountDownLatch(1);
			Thread holder = new Thread(() -> {
				lock.lock();
				try {
					locked.countDown();
					// 有界等待：即使 finally 前的异常导致 release 未被调用，也不能永久持住全局写锁。
					release.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} finally {
					lock.unlock();
				}
			});
			holder.start();
			try {
				assertTrue(locked.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS), "the write lock should be held");
				assertNull(config.writeSynchronously(),
					"持有写锁时同步兜底应报告锁超时，而不是写盘失败");
			} finally {
				release.countDown();
				holder.join(TimeUnit.SECONDS.toMillis(START_TIMEOUT_SECONDS));
			}
		}


		// 等待写盘时必须释放配置锁：慢盘场景下客户端 tick 的 setter 不能被 save() 阻塞。
		@Test
		void saveDoesNotHoldConfigLockWhileWaiting() throws Exception {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			CountDownLatch writerBusy = new CountDownLatch(1);
			CountDownLatch release = new CountDownLatch(1);
			AsyncFileWriter.execute(() -> {
				writerBusy.countDown();
				awaitQuietly(release);
			});

			AtomicBoolean saveResult = new AtomicBoolean();
			Thread saver = new Thread(() -> saveResult.set(config.save()));
			saver.start();
			try {
				assertTrue(writerBusy.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS),
					"the blocking write should start");

				// 等到 save 真正进入 Future.get 的等待，而不是还没入队（避免假通过）。
				assertTrue(awaitThreadState(saver, Thread.State.TIMED_WAITING, START_TIMEOUT_SECONDS),
					"save should be waiting for the writer thread");

				// 核心契约：等待写盘期间不能持有配置监视器。
				// 直接读线程转储里的 lockedMonitors，不依赖耗时阈值：
				// 只要 await 被移进 synchronized 块，无论持锁多久都会在这里被捕获。
				assertFalse(holdsMonitor(saver, config),
					"save() must not hold the config monitor while waiting for the writer");

				// 补充证据：另一个线程的 setter 必须能在有限时间内完成（锁未被占用）。
				CountDownLatch probeDone = new CountDownLatch(1);
				Thread probe = new Thread(() -> {
					config.setBoolean("betterBold", true);
					probeDone.countDown();
				});
				probe.start();
				assertTrue(probeDone.await(PROBE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
					"setBoolean must not block while save() is waiting for the writer");
				assertTrue(saver.isAlive(), "save should still be waiting when the setter finishes");
			} finally {
				// 任一断言失败也要放行：写盘线程是两个测试类共用的静态单线程，
				// 卡在闸门上会把后续用例的等待窗口一起吃掉。
				release.countDown();
			}
			saver.join(TimeUnit.SECONDS.toMillis(START_TIMEOUT_SECONDS));
			assertFalse(saver.isAlive(), "save should finish after the blocking write");
			assertTrue(saveResult.get(), "save should succeed once the queue drains");
		}


		// 保存失败/超时回滚后提交的兜底快照最终必须落盘（异步，不阻塞调用方）。
		@Test
		void submitSaveAsyncWritesCurrentSnapshot() throws IOException {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = false;
			config.general.hotkeyOpenConfigGui = "H,J";

			config.submitSaveAsync();

			// 写盘队列是串行的：drain 提交的屏障排在此次写盘之后，返回即代表写盘已结束。
			// 直接读文件断言，不再轮询文件内容（轮询会引入与写盘时机无关的 flaky）。
			assertTrue(AsyncFileWriter.drain(DRAIN_TIMEOUT_MILLIS), "the queued write should finish");

			// 写盘失败时文件不存在：先单独断言存在性，避免只抛一个没有上下文的 NoSuchFileException。
			assertTrue(Files.exists(path), "submitSaveAsync should create the config file");
			String written = Files.readString(path);
			assertTrue(written.contains("\"blockOffhandFallback\": false")
				&& written.contains("\"hotkeyOpenConfigGui\": \"H,J\""),
				"submitSaveAsync should write the current snapshot; file content: " + written);
		}


		// 写盘任务执行时不能再读配置：提交后修改的字段不能出现在本次落盘内容里。
		@Test
		void prepareSaveHandleWritesSnapshotTakenAtSubmitTime() throws Exception {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = false;
			config.replaceRestrictedOffhandItems(List.of("minecraft:torch"));

			CountDownLatch blocked = new CountDownLatch(1);
			CountDownLatch release = new CountDownLatch(1);
			AsyncFileWriter.execute(() -> {
				blocked.countDown();
				awaitQuietly(release);
			});

			AsyncFileWriter.WriteHandle handle = null;
			try {
				assertTrue(blocked.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS),
					"the blocking write should start");
				handle = config.prepareSaveHandle();
				// 提交之后、任务执行之前修改字段：落盘内容必须仍是提交时刻的快照。
				config.functions.blockOffhandFallback = true;
				config.replaceRestrictedOffhandItems(List.of("minecraft:debug_stick"));
			} finally {
				release.countDown();
			}

			assertTrue(Boolean.TRUE.equals(AsyncFileWriter.await(handle, DRAIN_TIMEOUT_MILLIS, false)),
				"the queued snapshot write should succeed");
			String written = Files.readString(path);
			assertTrue(written.contains("\"blockOffhandFallback\": false"),
				"the write must use the snapshot captured at submit time; file content: " + written);
			assertTrue(written.contains("minecraft:torch"));
			assertFalse(written.contains("minecraft:debug_stick"),
				"changes made after submit must not reach this write");
		}


		// 提交时分配落盘序号：排队中的旧快照即使延后执行，也不能覆盖之后同步写的新快照。
		// 若序号改到执行期分配，本用例就会失败——这才能区分“提交顺序”与“队列执行顺序”。
		@Test
		void prepareSaveHandleSubmitsInCallOrder() throws Exception {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = false;

			CountDownLatch blocked = new CountDownLatch(1);
			CountDownLatch release = new CountDownLatch(1);
			AsyncFileWriter.execute(() -> {
				blocked.countDown();
				awaitQuietly(release);
			});

			AsyncFileWriter.WriteHandle older = null;
			try {
				assertTrue(blocked.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS),
					"the blocking write should start");
				// 旧快照（false）先提交，但被阻塞任务挡在队列里。
				older = config.prepareSaveHandle();
				// 新值走退出兜底同步写，拿到更晚序号并立即落盘。
				config.functions.blockOffhandFallback = true;
				assertTrue(Boolean.TRUE.equals(config.writeSynchronously()),
					"the synchronous fallback should write the newer snapshot");
			} finally {
				release.countDown();
			}

			// 放行后才执行的旧任务必须被判定为陈旧写而跳过，不能把 false 写回去。
			assertTrue(Boolean.TRUE.equals(AsyncFileWriter.await(older, DRAIN_TIMEOUT_MILLIS, false)),
				"the stale queued write should report success after being skipped");
			assertTrue(Files.readString(path).contains("\"blockOffhandFallback\": true"),
				"a queued stale snapshot must not overwrite the newer synchronous write");
		}


		// 快照树的格式化结果必须与直接 toJson 完全一致：键序、null 跳过与缩进都不能漂移，
		// 否则同一份配置会因保存路径（同步保存 vs 异步 flush）不同而产生内容差异。
		@Test
		void snapshotJsonTreeMatchesDirectToJson() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.functions.blockOffhandFallback = false;
			config.functions.attackRangeMaxDistance = 96;
			config.general.hotkeyOpenConfigGui = "H,J";
			config.replaceRestrictedOffhandItems(List.of("minecraft:torch", "minecraft:debug_stick"));

			String direct = config.toJson();
			String fromSnapshotTree = ConfigStorage.GSON.toJson(config.toJsonTreeSnapshot());

			assertEquals(direct, fromSnapshotTree,
				"the snapshot tree must serialize to exactly the same text as toJson()");
		}


		// 树一旦构建就与后续修改隔离：写盘任务拿到的必须是提交时刻的值，
		// 否则慢盘场景下“改了又改”会让磁盘内容取决于任务执行时机。
		@Test
		void snapshotJsonTreeFreezesValuesAtBuildTime() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.functions.blockOffhandFallback = false;
			config.replaceRestrictedOffhandItems(List.of("minecraft:torch"));
			JsonObject tree = config.toJsonTreeSnapshot();

			config.functions.blockOffhandFallback = true;
			config.replaceRestrictedOffhandItems(List.of("minecraft:debug_stick"));

			String frozen = ConfigStorage.GSON.toJson(tree);
			assertTrue(frozen.contains("\"blockOffhandFallback\": false"),
				"the tree must keep the value captured at build time");
			assertTrue(frozen.contains("minecraft:torch"), "the tree must keep the captured list");
			assertFalse(frozen.contains("minecraft:debug_stick"),
				"later changes must not leak into an already built tree");
		}


		// 快照必须覆盖所有可持久化字段：新增字段后若回滚漏存，这里会直接失败。
		@Test
		void snapshotRestoresEveryPersistentField() throws IOException {
			// 目标是带内容的目录：原子移动会失败，从而触发回滚分支。
			Path dir = tempDir.resolve("rollback-target");
			Files.createDirectories(dir);
			Files.writeString(dir.resolve("occupied"), "x");

			TweakifyModConfig config = new TweakifyModConfig(dir);
			Map<String, Object> before = new LinkedHashMap<>();
			// 用扁平字段表而不是 getDeclaredFields()：字段拆进分区对象后，
			// 后者只能看到分区字段本身，这条测试会静默失去判别力。
			Map<String, ConfigFieldRef> fields = TweakifyModConfig.fieldRefs();
			for (Map.Entry<String, ConfigFieldRef> entry : fields.entrySet()) {
				Object value = entry.getValue().get(config);
				before.put(entry.getKey(), value instanceof List<?> list ? List.copyOf(list) : value);
			}

			TweakifyModConfig.Snapshot snapshot = config.snapshot();
			for (ConfigFieldRef ref : fields.values()) {
				Object value = ref.get(config);
				if (value instanceof Boolean bool) {
					ref.set(config, !bool);
				} else if (value instanceof String text) {
					ref.set(config, text + "-changed");
				} else if (value instanceof Integer number) {
					ref.set(config, number + 1);
				} else if (value instanceof Double number) {
					ref.set(config, number + 0.5);
				} else if (value instanceof List<?>) {
					ref.set(config, new ArrayList<>(List.of("minecraft:stone")));
				}
			}

			assertFalse(config.save(), "writing to a directory must fail");
			config.restoreSnapshot(snapshot);
			for (Map.Entry<String, ConfigFieldRef> entry : fields.entrySet()) {
				assertEquals(before.get(entry.getKey()), entry.getValue().get(config),
					entry.getKey() + " must roll back to the snapshot value");
			}
		}
	}

	@Nested
	class RollbackAndApply {

		@Test
		void saveFailureRollsBackToSnapshot() throws IOException {
			// 目标是带内容的目录：原子移动会失败，状态必须回滚到快照。
			Path dir = tempDir.resolve("unwritable-target");
			Files.createDirectories(dir);
			Files.writeString(dir.resolve("occupied"), "x");

			TweakifyModConfig config = new TweakifyModConfig(dir);
			config.functions.blockOffhandFallback = false;
			config.functions.interceptBlockInteraction = false;
			config.general.hotkeyOpenConfigGui = "H,J";
			TweakifyModConfig.Snapshot snapshot = config.snapshot();
			config.functions.blockOffhandFallback = true;
			config.functions.interceptBlockInteraction = true;
			config.general.hotkeyOpenConfigGui = "X,Y";
			config.general.language = "ru_ru";
			config.general.followSystemLanguage = false;
			config.modified.disableUseItemSlowdown = true;
			config.modified.disableHurtShake = true;
			config.functions.disableFlightDrift = true;
			config.functions.flightDriftVertical = true;
			config.modified.disableHurtTint = true;
			config.functions.disableDimensionTeleport = true;
			config.functions.disableNetherPortalTeleport = false;
			config.functions.disableEndPortalTeleport = false;
			config.modified.disableUnderwaterMiningPenalty = true;
			config.modified.disableAirMiningPenalty = true;
			config.replaceNetherPortalTeleportBlacklist(List.of("minecraft:zombie"));
			config.replaceEndPortalTeleportBlacklist(List.of("minecraft:item"));

			assertFalse(config.save(), "writing to a directory must fail");
			config.restoreSnapshot(snapshot);
			assertFalse(config.functions.blockOffhandFallback, "state must roll back to snapshot");
			assertFalse(config.functions.interceptBlockInteraction, "block interaction switch must roll back to snapshot");
			assertFalse(config.functions.interceptEntityInteraction);
			assertFalse(config.modified.disableUseItemSlowdown, "new switches must roll back to snapshot");
			assertFalse(config.modified.disableHurtShake);
			assertFalse(config.functions.disableFlightDrift);
			assertFalse(config.functions.flightDriftVertical);
			assertFalse(config.modified.disableHurtTint);
			assertFalse(config.functions.disableDimensionTeleport);
			assertTrue(config.functions.disableNetherPortalTeleport);
			assertTrue(config.functions.disableEndPortalTeleport);
			assertFalse(config.modified.disableUnderwaterMiningPenalty);
			assertFalse(config.modified.disableAirMiningPenalty);
			assertTrue(config.getNetherPortalTeleportBlacklist().isEmpty());
			assertTrue(config.getEndPortalTeleportBlacklist().isEmpty());
			assertEquals("zh_cn", config.general.language);
			assertTrue(config.general.followSystemLanguage);
			assertEquals("H,J", config.general.hotkeyOpenConfigGui, "hotkeys must roll back to snapshot");
		}


		// restoreSnapshot 只回滚内存：异步写盘失败时由客户端线程调用，不能又触发一次磁盘写入。
		@Test
		void restoreSnapshotRollsBackMemoryWithoutWritingDisk() throws IOException {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = true;
			config.replaceRestrictedOffhandItems(List.of("minecraft:torch"));
			assertTrue(config.save());
			String onDisk = Files.readString(path);

			TweakifyModConfig.Snapshot snapshot = config.snapshot();
			config.functions.blockOffhandFallback = false;
			config.general.hotkeyOpenConfigGui = "X,Y";
			config.replaceRestrictedOffhandItems(List.of("minecraft:lantern"));

			config.restoreSnapshot(snapshot);

			assertTrue(config.functions.blockOffhandFallback, "restoreSnapshot must roll back in-memory values");
			assertEquals("G,C", config.general.hotkeyOpenConfigGui);
			assertEquals(List.of("minecraft:torch"), config.getRestrictedOffhandItems());
			assertEquals(onDisk, Files.readString(path), "restoreSnapshot must not touch the config file");
		}


		// 命令路径：没有真正改变时不写盘，成功时改动会落盘。
		@Test
		void applyAndSaveReportsUnchangedWithoutWriting() {
			Path path = configPath();
			TweakifyModConfig config = new TweakifyModConfig(path);
			config.functions.blockOffhandFallback = true;

			assertEquals(TweakifyModConfig.ApplyResult.UNCHANGED,
				config.applyAndSave(() -> false), "no change should skip writing");
			assertTrue(config.functions.blockOffhandFallback);

			assertEquals(TweakifyModConfig.ApplyResult.SAVED, config.applyAndSave(() -> {
				config.setBoolean("blockOffhandFallback", false);
				return true;
			}));
			assertFalse(config.functions.blockOffhandFallback);
			assertFalse(TweakifyModConfig.load(path).functions.blockOffhandFallback, "saved value must reach disk");
		}


		// 写盘失败时只回滚命令改动的那个字段，其它字段保持调用方设置的值。
		@Test
		void applyAndSaveRollsBackOnlyMutatedFieldOnFailure() throws IOException {
			// 目标是带内容的目录：原子移动会失败，从而触发回滚分支。
			Path dir = tempDir.resolve("command-rollback-target");
			Files.createDirectories(dir);
			Files.writeString(dir.resolve("occupied"), "x");

			TweakifyModConfig config = new TweakifyModConfig(dir);
			config.functions.blockOffhandFallback = true;
			config.modified.disableHurtShake = true;

			TweakifyModConfig.ApplyResult result = config.applyAndSave(() -> {
				config.setBoolean("blockOffhandFallback", false);
				return true;
			});

			assertEquals(TweakifyModConfig.ApplyResult.SAVE_FAILED, result);
			assertTrue(config.functions.blockOffhandFallback, "the mutated field must roll back");
			assertTrue(config.modified.disableHurtShake, "unrelated fields must not be touched by the rollback");
			// applyAndSave 失败后会异步提交兜底快照；等待它结束，避免临时文件残留影响 @TempDir 清理。
			assertTrue(AsyncFileWriter.drain(DRAIN_TIMEOUT_MILLIS));
		}


		// 写盘等待期间被其它线程改过的字段不能被回滚覆盖：只有仍未变的字段回到 before。
		@Test
		void rollbackChangedFieldsKeepsConcurrentEdits() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.functions.blockOffhandFallback = true;
			config.modified.disableHurtShake = false;
			TweakifyModConfig.Snapshot before = config.snapshot();

			config.functions.blockOffhandFallback = false;
			config.modified.disableHurtShake = true;
			TweakifyModConfig.Snapshot after = config.snapshot();

			// 模拟等待期间另一线程把 blockOffhandFallback 改回 true（当前值 != after）。
			config.functions.blockOffhandFallback = true;

			config.rollbackChangedFieldsIfUnchanged(before, after);

			assertTrue(config.functions.blockOffhandFallback, "concurrent edit must be preserved, not rolled back");
			assertFalse(config.modified.disableHurtShake, "unchanged field should roll back to the before snapshot");
		}


		// 档案加载只覆盖档案里存在的字段：旧档案缺少的新字段保持当前值，
		// 版本号与未知字段名都会被跳过。
		@Test
		void applyFromOnlyOverridesFieldsPresentInProfile() {
			TweakifyModConfig current = new TweakifyModConfig(configPath());
			current.functions.miningCooldown = true;
			current.modified.disableHurtShake = true;

			TweakifyModConfig profile = new TweakifyModConfig(configPath());
			profile.modified.disableHurtShake = false;

			current.applyFrom(profile, Set.of("disableHurtShake", "configVersion", "noSuchField"));

			assertFalse(current.modified.disableHurtShake, "field present in profile must be overridden");
			assertTrue(current.functions.miningCooldown, "field missing from profile must keep current value");
		}


		// 档案里列表写成 null 时，applyFrom 必须保持当前值而不是写入 null：
		// 否则 rebuildCache 会在每 tick 的热路径上抛 NPE。
		@Test
		void applyFromIgnoresNullFields() {
			TweakifyModConfig current = new TweakifyModConfig(configPath());
			current.replaceRestrictedOffhandItems(List.of("minecraft:torch"));

			TweakifyModConfig profile = new TweakifyModConfig(configPath());
			setRawField(profile, "restrictedOffhandItems", null);
			profile.general.language = null;

			current.applyFrom(profile, Set.of("restrictedOffhandItems", "language"));

			assertEquals(List.of("minecraft:torch"), current.getRestrictedOffhandItems(),
				"null list in profile must not overwrite the current list");
			assertEquals("zh_cn", current.general.language,
				"null string in profile must not clear the current value");
		}


		// 档案列表里含 null 元素时，applyFrom 必须过滤掉而不是让 List.copyOf 抛 NPE。
		@Test
		void applyFromFiltersNullElementsInList() {
			List<String> withNull = new ArrayList<>();
			withNull.add("minecraft:torch");
			withNull.add(null);

			TweakifyModConfig current = new TweakifyModConfig(configPath());
			TweakifyModConfig profile = new TweakifyModConfig(configPath());
			setRawField(profile, "restrictedOffhandItems", withNull);

			current.applyFrom(profile, Set.of("restrictedOffhandItems"));

			assertEquals(List.of("minecraft:torch"), current.getRestrictedOffhandItems());
		}


		// 档案里数值越界时，applyFrom 必须复用 load() 的夹紧逻辑。
		@Test
		void applyFromClampsOutOfRangeNumbers() {
			TweakifyModConfig current = new TweakifyModConfig(configPath());
			TweakifyModConfig profile = new TweakifyModConfig(configPath());
			profile.functions.attackRangeMaxDistance = 9999;
			profile.functions.attackRangeMaxTargets = 1;

			current.applyFrom(profile, Set.of("attackRangeMaxDistance", "attackRangeMaxTargets"));

			assertEquals(TweakifyModConfig.MAX_ATTACK_RANGE_DISTANCE, current.functions.attackRangeMaxDistance);
			assertEquals(TweakifyModConfig.MIN_ATTACK_RANGE_TARGETS, current.functions.attackRangeMaxTargets);
		}
	}

	@Nested
	class FieldTableAndSanitizers {

		// 序列化必须保持扁平：字段拆进分区对象后 JSON 键仍等于字段名，不允许出现嵌套对象。
		@Test
		void jsonStaysFlatAndCoversEveryNonNullField() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());

			JsonObject json = JsonParser.parseString(config.toJson()).getAsJsonObject();

			Set<String> expected = TweakifyModConfig.fieldRefs().entrySet().stream()
				.filter(entry -> entry.getValue().get(config) != null)
				.map(Map.Entry::getKey)
				.collect(Collectors.toCollection(LinkedHashSet::new));
			assertEquals(expected, json.keySet(), "JSON keys must match the flat field table");
			for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
				assertFalse(entry.getValue().isJsonObject(),
					"nested JSON object found for field: " + entry.getKey());
			}
		}


		// 登记了不存在的字段名（拼错或跨分区）时必须启动失败，而不是静默跳过。
		@Test
		void sanitizerRegisteredForUnknownFieldFailsAtConstruction() {
			IllegalStateException error = assertThrows(IllegalStateException.class,
				() -> new ProbeSection(List.of("valeu")));

			assertTrue(error.getMessage().contains("unknown config field"),
				"拼错的字段名必须被识别为未知字段：" + error.getMessage());
		}


		// 同一字段被重复登记时必须启动失败，避免 sanitize() 静默执行两遍。
		@Test
		void duplicateSanitizerRegistrationFailsAtConstruction() {
			IllegalStateException error = assertThrows(IllegalStateException.class,
				() -> new ProbeSection(List.of("value", "value")));

			assertTrue(error.getMessage().contains("more than one sanitizer"),
				"重复登记必须被识别：" + error.getMessage());
		}


		// 数值字段漏登记校验器时必须启动失败。
		@Test
		void missingSanitizerFailsAtConstruction() {
			IllegalStateException error = assertThrows(IllegalStateException.class,
				() -> new ProbeSection(List.of()));

			assertTrue(error.getMessage().contains("without sanitizer"),
				"漏登记的数值字段必须被识别：" + error.getMessage());
		}


		// 正常登记时构造成功：守卫断言本身不能误报。
		@Test
		void sanitizerCoverageAcceptsValidRegistration() {
			assertDoesNotThrow(() -> new ProbeSection(List.of("value")));
		}


		// 表驱动校验器必须覆盖所有需要清洗的字段：
		// 类加载期断言已经保证一次，这里再做一次正向校验，
		// 防止有人把断言降级为日志后新增数值字段再次静默漏检。
		@Test
		void fieldSanitizersCoverEveryValueField() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			Set<String> covered = new HashSet<>(config.sanitizedFieldNames());
			for (String name : TweakifyModConfig.fieldsRequiringSanitizer()) {
				assertTrue(covered.contains(name), "config field without sanitizer: " + name);
			}
		}


		@Test
		void loadSanitizesAndRewritesConfig() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "restrictedOffhandItems": ["torch", "minecraft:torch", "not a valid id!", null],
				  "attackRangeMaxDistance": 9999,
				  "attackRangeMaxTargets": 1,
				  "highlightSingleLayerBedrockMaxMarkers": 9999
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("minecraft:torch"), config.getRestrictedOffhandItems(),
				"ids should be normalized, de-duplicated and invalid entries dropped");
			assertEquals(128, config.functions.attackRangeMaxDistance, "attack range distance should be clamped");
			assertEquals(8, config.functions.attackRangeMaxTargets, "attack range target count should be clamped");
			assertEquals(256, config.functions.highlightSingleLayerBedrockMaxMarkers, "bedrock marker count should be clamped");
			String rewritten = Files.readString(path);
			assertFalse(rewritten.contains("not a valid id"), "corrected config should be rewritten to disk");
			assertFalse(rewritten.contains("9999"), "clamped values should be rewritten to disk");
		}


		// 新功能的枚举字段同样需要清洗：非法模式回退。
		@Test
		void loadSanitizesNewFeatureFields() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "piglinGoldArmorSwapMode": "not-a-mode"
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(TweakifyModConfig.PIGLIN_ARMOR_SWAP_AUTO, config.functions.piglinGoldArmorSwapMode,
				"unsupported mode should fall back to auto");
		}


		// 图标路径只做首尾空白清洗；JSON null 回写为空字符串（空路径表示不加载图标）。
		@Test
		void loadSanitizesWindowIconPath() throws IOException {
			Path path = configPath();
			Files.writeString(path, "{\"customWindowIconPath\":\"  icons/icon.png  \"}");
			assertEquals("icons/icon.png", TweakifyModConfig.load(path).modified.customWindowIconPath);

			Files.writeString(path, "{\"customWindowIconPath\":null}");
			assertEquals("", TweakifyModConfig.load(path).modified.customWindowIconPath);
		}


		// 新增的药水显示缩放百分比必须夹回 50 ~ 200。
		@Test
		void loadClampsStatusEffectScale() throws IOException {
			Path path = configPath();
			Files.writeString(path, "{\"statusEffectDurationScale\":999}");
			assertEquals(TweakifyModConfig.MAX_STATUS_EFFECT_SCALE,
				TweakifyModConfig.load(path).functions.statusEffectDurationScale);

			Files.writeString(path, "{\"statusEffectDurationScale\":1}");
			assertEquals(TweakifyModConfig.MIN_STATUS_EFFECT_SCALE,
				TweakifyModConfig.load(path).functions.statusEffectDurationScale);
		}


		// --- 注册表相关 ---

		@Test
		void loadSanitizesBlockOutlineSettings() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "blockOutlineWidth": 99,
				  "blockOutlineAnimationSpeed": 999,
				  "blockOutlinePalette": "not-a-color",
				  "blockOutlineColorMode": "not-a-mode"
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH, config.functions.blockOutlineWidth);
			assertEquals(TweakifyModConfig.MAX_BLOCK_OUTLINE_ANIMATION_SPEED, config.functions.blockOutlineAnimationSpeed);
			assertEquals(TweakifyModConfig.BLOCK_OUTLINE_PALETTE_WHITE, config.functions.blockOutlinePalette);
			assertEquals(TweakifyModConfig.BLOCK_OUTLINE_MODE_PALETTE, config.functions.blockOutlineColorMode);
			assertTrue(Files.readString(path).contains(
				"\"blockOutlineWidth\": " + TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH));

			Files.writeString(path, "{\"blockOutlineWidth\": -5, \"blockOutlineAnimationSpeed\": 1}");
			TweakifyModConfig low = TweakifyModConfig.load(path);
			assertEquals(TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH, low.functions.blockOutlineWidth);
			assertEquals(TweakifyModConfig.MIN_BLOCK_OUTLINE_ANIMATION_SPEED, low.functions.blockOutlineAnimationSpeed);

			Files.writeString(path, "{\"blockOutlineWidth\": 2.3}");
			TweakifyModConfig rounded = TweakifyModConfig.load(path);
			assertEquals(2.5, rounded.functions.blockOutlineWidth, 1.0e-6);
		}


		@Test
		void loadHandlesNullBlockOutlineOptions() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "blockOutlinePalette": null,
				  "blockOutlineColorMode": null,
				  "blockOutlineWidth": 2.5
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(TweakifyModConfig.BLOCK_OUTLINE_PALETTE_WHITE, config.functions.blockOutlinePalette);
			assertEquals(TweakifyModConfig.BLOCK_OUTLINE_MODE_PALETTE, config.functions.blockOutlineColorMode);
			assertEquals(2.5, config.functions.blockOutlineWidth, 1.0e-6);
			try (Stream<Path> files = Files.list(tempDir)) {
				assertFalse(files.anyMatch(file -> file.getFileName().toString().contains(".broken-")),
					"null enum values must not be treated as a broken config");
			}
		}


		// 新增的数值/枚举子设置必须在 load() 被夹紧或回退，而不是原样接受。
		@Test
		void loadSanitizesFunctionSubSettings() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "autoStepUpHeight": "not-a-height",
				  "throwSpawnEggVelocity": 999,
				  "pickFluidBucketFluids": "not-a-scope",
				  "barrierVisibilityScanRadius": 1,
				  "barrierVisibilityParticleInterval": 9999,
				  "highlightSingleLayerBedrockScanRadius": 999,
				  "highlightSingleLayerBedrockColor": "not-a-color",
				  "attackRangePalette": "not-a-palette",
				  "statusEffectDurationLowThreshold": 9999,
				  "statusEffectDurationColorMode": "not-a-mode",
				  "chatSelectionOpacity": 999,
				  "entityHighlightStyle": "not-a-style",
				  "entityHighlightBlinkPeriod": 9999,
				  "entityHighlightColor": "not-a-color",
				  "entityHighlightMaxDistance": 9999,
				  "highlightPresets": ["Broken", "Kept|1|not-a-style|not-a-color|cow, minecraft:cow, bad id!, minecraft:*"],
				  "sprintFovIntensity": 999,
				  "keepLastTorchMinCount": 99,
				  "keepMiningProgressMaxDistance": 99,
				  "tooExpensiveMaxLevelCost": 99999,
				  "wartBlockDecompositionOutput": 99,
				  "curseRemovalScope": "not-a-scope",
				  "underwaterMiningPenaltyKeep": 999,
				  "airMiningPenaltyKeep": 999,
				  "bedTooFarMaxDistance": 999,
				  "enchantmentLevelArabicStyle": "not-a-style",
				  "smithingTemplateKeepChance": 999,
				  "betterBoldOffsetPercent": 999,
				  "miniHudRefreshIntervalMs": 1,
				  "useItemSlowdownKeepPercent": 999,
				  "rememberSelectedTabFallback": "not-a-tab",
				  "ironGolemRideMinecartMaxDistance": 999
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(TweakifyModConfig.AUTO_STEP_UP_HEIGHT_ONE_BLOCK, config.functions.autoStepUpHeight);
			assertEquals(TweakifyModConfig.MAX_SPAWN_EGG_VELOCITY, config.functions.throwSpawnEggVelocity);
			assertEquals(TweakifyModConfig.FLUID_PICK_WATER_AND_LAVA, config.functions.pickFluidBucketFluids);
			assertEquals(TweakifyModConfig.MIN_BARRIER_SCAN_RADIUS, config.functions.barrierVisibilityScanRadius);
			assertEquals(TweakifyModConfig.MAX_BARRIER_PARTICLE_INTERVAL,
				config.functions.barrierVisibilityParticleInterval);
			assertEquals(TweakifyModConfig.MAX_BEDROCK_SCAN_RADIUS,
				config.functions.highlightSingleLayerBedrockScanRadius);
			assertEquals(TweakifyModConfig.BEDROCK_COLOR_GOLD, config.functions.highlightSingleLayerBedrockColor);
			assertEquals(TweakifyModConfig.ATTACK_RANGE_PALETTE_BLUE, config.functions.attackRangePalette);
			assertEquals(TweakifyModConfig.MAX_STATUS_DURATION_THRESHOLD,
				config.functions.statusEffectDurationLowThreshold);
			assertEquals(TweakifyModConfig.STATUS_COLOR_AUTO, config.functions.statusEffectDurationColorMode);
			assertEquals(TweakifyModConfig.MAX_CHAT_SELECTION_OPACITY, config.functions.chatSelectionOpacity);
			assertEquals(TweakifyModConfig.ENTITY_HIGHLIGHT_STYLE_OUTLINE, config.functions.entityHighlightStyle);
			assertEquals(TweakifyModConfig.MAX_ENTITY_HIGHLIGHT_BLINK_PERIOD,
				config.functions.entityHighlightBlinkPeriod);
			assertEquals(TweakifyModConfig.ENTITY_HIGHLIGHT_COLOR_VANILLA, config.functions.entityHighlightColor);
			assertEquals(TweakifyModConfig.MAX_ENTITY_HIGHLIGHT_MAX_DISTANCE,
				config.functions.entityHighlightMaxDistance);
			assertEquals(1, config.highlightPresetCount(), "malformed preset rows must be dropped");
			HighlightPreset preset = config.highlightPresetAt(0);
			assertNotNull(preset);
			assertEquals("Kept", preset.name());
			assertEquals(TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, preset.style());
			assertEquals(TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, preset.color());
			assertEquals(List.of("minecraft:cow", "minecraft:*"), preset.entities());
			assertEquals(TweakifyModConfig.MAX_SPRINT_FOV_INTENSITY, config.modified.sprintFovIntensity);
			assertEquals(TweakifyModConfig.MAX_KEEP_LAST_TORCH_COUNT, config.modified.keepLastTorchMinCount);
			assertEquals(TweakifyModConfig.MAX_KEEP_MINING_PROGRESS_DISTANCE,
				config.modified.keepMiningProgressMaxDistance);
			assertEquals(TweakifyModConfig.MAX_TOO_EXPENSIVE_MAX_LEVEL_COST,
				config.modified.tooExpensiveMaxLevelCost);
			assertEquals(TweakifyModConfig.MAX_WART_DECOMPOSITION_OUTPUT,
				config.modified.wartBlockDecompositionOutput);
			assertEquals(TweakifyModConfig.CURSE_SCOPE_ALL, config.modified.curseRemovalScope);
			assertEquals(TweakifyModConfig.MAX_MINING_PENALTY_KEEP_PERCENT,
				config.modified.underwaterMiningPenaltyKeep);
			assertEquals(TweakifyModConfig.MAX_MINING_PENALTY_KEEP_PERCENT,
				config.modified.airMiningPenaltyKeep);
			assertEquals(TweakifyModConfig.MAX_BED_TOO_FAR_DISTANCE, config.modified.bedTooFarMaxDistance);
			assertEquals(TweakifyModConfig.ENCHANTMENT_LEVEL_STYLE_PLAIN,
				config.modified.enchantmentLevelArabicStyle);
			assertEquals(TweakifyModConfig.MAX_SMITHING_TEMPLATE_KEEP_CHANCE,
				config.modified.smithingTemplateKeepChance);
			assertEquals(TweakifyModConfig.MAX_BETTER_BOLD_OFFSET_PERCENT,
				config.fix.betterBoldOffsetPercent);
			assertEquals(TweakifyModConfig.MIN_MINIHUD_REFRESH_INTERVAL_MS,
				config.optimization.miniHudRefreshIntervalMs);
			assertEquals(TweakifyModConfig.MAX_USE_ITEM_SLOWDOWN_KEEP_PERCENT,
				config.modified.useItemSlowdownKeepPercent);
			assertEquals(TweakifyModConfig.CONFIG_TAB_ALL, config.general.rememberSelectedTabFallback);
			assertEquals(TweakifyModConfig.MAX_IRON_GOLEM_PICKUP_DISTANCE,
				config.modified.ironGolemRideMinecartMaxDistance);
		}
	}

	@Nested
	class ListsAndCaches {

		// --- 清洗 / 增删 ---

		@Test
		void addAndRemoveItemNormalizeIds() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());

			assertTrue(config.addItem("torch"));
			assertEquals(List.of("minecraft:torch"), config.getRestrictedOffhandItems());
			assertFalse(config.addItem("minecraft:torch"), "duplicate must not be added");
			assertFalse(config.addItem(null));
			assertFalse(config.addItem("   "));
			assertFalse(config.addItem("invalid id with spaces!"));

			assertTrue(config.removeItem("minecraft:torch"));
			assertFalse(config.removeItem("minecraft:torch"), "already removed");
			assertFalse(config.removeItem(null));
		}


		@Test
		void getRestrictedItemsReturnsDefensiveCopy() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.addItem("minecraft:torch");

			List<String> copy = config.getRestrictedOffhandItems();
			assertThrows(UnsupportedOperationException.class, () -> copy.add("minecraft:lantern"));
			assertEquals(List.of("minecraft:torch"), config.getRestrictedOffhandItems());
		}


		@Test
		void replaceItemsSanitizesInput() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());

			config.replaceRestrictedOffhandItems(List.of("torch", "minecraft:torch", "bad id!"));

			assertEquals(List.of("minecraft:torch"), config.getRestrictedOffhandItems());

			config.replaceRestrictedOffhandItems(null);
			assertTrue(config.getRestrictedOffhandItems().isEmpty());
		}


		@Test
		void sanitizesNewItemLists() throws IOException {
			Path path = configPath();
			Files.writeString(path, """
				{
				  "mainHandUseCooldownItems": ["apple", "minecraft:apple", "bad id!"],
				  "offhandUseCooldownItems": [null],
				  "attackRangeEntities": ["player", "minecraft:player", "bad id!"]
				}
				""");

			TweakifyModConfig config = TweakifyModConfig.load(path);

			assertEquals(List.of("minecraft:apple"), config.getMainHandUseCooldownItems());
			assertTrue(config.getOffhandUseCooldownItems().isEmpty());
			assertEquals(List.of("minecraft:player"), config.getAttackRangeEntities());
		}


		@Test
		void replaceNewItemListsSanitizeInput() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());

			config.replaceMainHandUseCooldownItems(List.of("apple", "minecraft:apple", "bad id!"));
			assertEquals(List.of("minecraft:apple"), config.getMainHandUseCooldownItems());

			config.replaceOffhandUseCooldownItems(null);
			assertTrue(config.getOffhandUseCooldownItems().isEmpty());
		}


		@Test
		void defaultInteractableItemsContainCommonItems() {
			List<String> defaults = TweakifyModConfig.defaultInteractableItemIds();
			assertTrue(defaults.contains("minecraft:stone"), "blocks are placeable");
			assertTrue(defaults.contains("minecraft:snowball"), "snowball is a projectile");
			assertTrue(defaults.contains("minecraft:fishing_rod"), "fishing rod is usable");
		}


		@Test
		void defaultLightSourcesContainTorch() {
			List<String> defaults = TweakifyModConfig.defaultLightSourceItemIds();
			assertTrue(defaults.contains("minecraft:torch"));
		}


		@Test
		void registryLookupWorksForRealItems() {
			assertTrue(TweakifyModConfig.isRegisteredItem("minecraft:torch"));
			assertFalse(TweakifyModConfig.isRegisteredItem("minecraft:definitely_not_an_item"));
			assertFalse(TweakifyModConfig.isRegisteredItem(null));
			assertFalse(TweakifyModConfig.isRegisteredItem("bad id!"));
		}


		@Test
		void isOffhandRestrictedChecksCache() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.addItem("minecraft:torch");

			assertTrue(config.isOffhandRestricted(Items.TORCH));
			assertFalse(config.isOffhandRestricted(Items.STICK));
			assertFalse(config.isOffhandRestricted((Item) null));
			assertFalse(config.isOffhandRestricted(Items.AIR));
		}


		@Test
		void isMainAndOffhandUseRestrictedCheckCache() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.replaceMainHandUseCooldownItems(List.of("minecraft:apple"));
			config.replaceOffhandUseCooldownItems(List.of("minecraft:stone"));

			assertTrue(config.isMainHandUseRestricted(Items.APPLE));
			assertFalse(config.isMainHandUseRestricted(Items.STICK));
			assertTrue(config.isOffhandUseRestricted(Items.STONE));
			assertFalse(config.isOffhandUseRestricted(Items.STICK));
		}


		// --- 实体高亮 ---

		@Test
		void highlightRequiresMasterSwitchAndEnabledPreset() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.replaceHighlightPresets(List.of(preset("items", true, "minecraft:item")));

			assertFalse(config.shouldHighlightEntity(EntityTypes.ITEM), "master switch is off by default");
			config.functions.entityHighlight = true;
			assertTrue(config.shouldHighlightEntity(EntityTypes.ITEM));
			assertFalse(config.shouldHighlightEntity(EntityTypes.ZOMBIE), "unlisted entity should not match");

			config.replaceHighlightPresets(List.of(preset("items", false, "minecraft:item")));
			assertFalse(config.shouldHighlightEntity(EntityTypes.ITEM), "disabled preset must be skipped");
		}

		// 预设顺序即优先级；重排后缓存必须失效，并跳过已停用的预设。
		@Test
		void highlightUsesListOrderAndInvalidatesCacheOnReorder() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.functions.entityHighlight = true;
			assertFalse(config.shouldHighlightEntity(EntityTypes.ITEM), "empty preset list must not match");
			config.replaceHighlightPresets(List.of(
				preset("first", true, "minecraft:item"),
				preset("second", true, "minecraft:item", "minecraft:zombie"),
				preset("third", true, "*")));

			assertEquals(0, config.highlightPresetIndexOf(EntityTypes.ITEM),
				"the first matching preset wins");
			assertEquals(1, config.highlightPresetIndexOf(EntityTypes.ZOMBIE));
			assertEquals(2, config.highlightPresetIndexOf(EntityTypes.COW));

			// 重排后同一实体应落到新的下标：验证按实体类型的缓存已失效。
			config.replaceHighlightPresets(List.of(
				preset("zombie first", true, "minecraft:zombie"),
				preset("item second", true, "minecraft:item")));
			assertEquals(0, config.highlightPresetIndexOf(EntityTypes.ZOMBIE));
			assertEquals(1, config.highlightPresetIndexOf(EntityTypes.ITEM));

			config.replaceHighlightPresets(List.of(
				preset("disabled", false, "minecraft:item"),
				preset("enabled", true, "minecraft:item")));
			assertEquals(1, config.highlightPresetIndexOf(EntityTypes.ITEM),
				"disabled presets must not consume the priority slot");

			// 直接改总开关也要让缓存失效（编辑器之外的命令/测试路径）。
			config.functions.entityHighlight = false;
			assertEquals(-1, config.highlightPresetIndexOf(EntityTypes.ITEM));
			config.functions.entityHighlight = true;
			assertEquals(1, config.highlightPresetIndexOf(EntityTypes.ITEM));
		}

		// 选择器支持命名空间通配与全通配；标签项至少不能把判定弄崩。
		@Test
		void highlightSelectorsSupportWildcardsAndTags() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.functions.entityHighlight = true;

			config.replaceHighlightPresets(List.of(preset("vanilla", true, "minecraft:*")));
			assertTrue(config.shouldHighlightEntity(EntityTypes.ITEM));
			assertTrue(config.shouldHighlightEntity(EntityTypes.ZOMBIE));

			config.replaceHighlightPresets(List.of(preset("other", true, "othermod:*")));
			assertFalse(config.shouldHighlightEntity(EntityTypes.COW));

			config.replaceHighlightPresets(List.of(preset("all", true, "*")));
			assertTrue(config.shouldHighlightEntity(EntityTypes.COW));

			config.replaceHighlightPresets(List.of(preset("tagged", true, "#minecraft:zombies")));
			assertDoesNotThrow(() -> config.shouldHighlightEntity(EntityTypes.ZOMBIE));
		}

		@Test
		void highlightPresetsDefaultToEmptyAndInherit() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());

			assertTrue(config.getHighlightPresets().isEmpty());
			assertEquals(0, config.highlightPresetCount());
			assertNull(config.highlightPresetAt(0));
			assertEquals(TweakifyModConfig.DEFAULT_ENTITY_HIGHLIGHT_MAX_DISTANCE,
				config.functions.entityHighlightMaxDistance);
		}

		@Test
		void replaceHighlightPresetsSanitizesInput() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.replaceHighlightPresets(List.of(new HighlightPreset(" cow ", true,
				"not-a-style", "not-a-color",
				List.of("cow", "minecraft:cow", "not a valid id!", "minecraft:*", "#minecraft:zombies"))));

			HighlightPreset sanitized = config.highlightPresetAt(0);
			assertNotNull(sanitized);
			assertEquals("cow", sanitized.name());
			assertEquals(TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, sanitized.style());
			assertEquals(TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT, sanitized.color());
			assertEquals(List.of("minecraft:cow", "minecraft:*", "#minecraft:zombies"),
				sanitized.entities(),
				"精确 ID 补命名空间，通配符与标签原样保留，非法项丢弃");
		}


		@Test
		void portalTeleportBlacklistMatchesEntityIds() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());
			config.replaceNetherPortalTeleportBlacklist(List.of("zombie", "minecraft:zombie", "bad id!"));
			config.replaceEndPortalTeleportBlacklist(List.of("minecraft:item"));
			config.replaceEndGatewayTeleportBlacklist(List.of("minecraft:player"));

			assertEquals(List.of("minecraft:zombie"), config.getNetherPortalTeleportBlacklist(),
				"ids should be normalized, de-duplicated and invalid entries dropped");
			assertTrue(config.isNetherPortalTeleportBlacklisted(EntityTypes.ZOMBIE));
			assertFalse(config.isNetherPortalTeleportBlacklisted(EntityTypes.ITEM));
			assertTrue(config.isEndPortalTeleportBlacklisted(EntityTypes.ITEM));
			assertFalse(config.isEndPortalTeleportBlacklisted(EntityTypes.ZOMBIE));
			assertTrue(config.isEndGatewayTeleportBlacklisted(EntityTypes.PLAYER));
			assertFalse(config.isEndGatewayTeleportBlacklisted(EntityTypes.ITEM));
		}
	}

	@Nested
	class ValuesAndHelpers {

		@Test
		void setDoubleRoundsToConfiguredStep() {
			TweakifyModConfig config = new TweakifyModConfig(configPath());

			config.setDouble(TweakifyModConfig.BLOCK_OUTLINE_WIDTH_FIELD, 2.3);
			assertEquals(2.5, config.functions.blockOutlineWidth, 1.0e-6);

			config.setDouble(TweakifyModConfig.BLOCK_OUTLINE_WIDTH_FIELD, 2.2);
			assertEquals(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH, config.functions.blockOutlineWidth, 1.0e-6);

			config.setDouble(TweakifyModConfig.BLOCK_OUTLINE_WIDTH_FIELD, 99.0);
			assertEquals(TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH, config.functions.blockOutlineWidth, 1.0e-6);

			config.setDouble(TweakifyModConfig.BLOCK_OUTLINE_WIDTH_FIELD, -5.0);
			assertEquals(TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH, config.functions.blockOutlineWidth, 1.0e-6);

			config.setDouble(TweakifyModConfig.BLOCK_OUTLINE_WIDTH_FIELD, Double.NaN);
			assertEquals(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH, config.functions.blockOutlineWidth, 1.0e-6);

			config.setDouble(TweakifyModConfig.BLOCK_OUTLINE_WIDTH_FIELD, Double.POSITIVE_INFINITY);
			assertEquals(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH, config.functions.blockOutlineWidth, 1.0e-6);
		}


		@Test
		void outlineWidthHelpersRoundAndClamp() {
			assertEquals(2.5, TweakifyModConfig.roundBlockOutlineWidth(2.3), 1.0e-6);
			assertEquals(TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH,
				TweakifyModConfig.clampBlockOutlineWidth(-5.0), 1.0e-6);
			assertEquals(TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH,
				TweakifyModConfig.clampBlockOutlineWidth(99.0), 1.0e-6);
			assertEquals(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH,
				TweakifyModConfig.roundBlockOutlineWidth(Double.NaN), 1.0e-6);
			assertEquals(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH,
				TweakifyModConfig.clampBlockOutlineWidth(Double.POSITIVE_INFINITY), 1.0e-6);
		}


		@Test
		void outlineWidthConstantsAreSelfConsistent() {
			assertTrue(TweakifyModConfig.BLOCK_OUTLINE_WIDTH_STEP > 0.0, "step must be positive");
			assertTrue((TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH - TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH)
				/ TweakifyModConfig.BLOCK_OUTLINE_WIDTH_STEP >= 1.0, "range must contain at least one step");
			assertTrue(TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH < TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH);
			assertTrue(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH < TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH);
			assertEquals(TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH,
				TweakifyModConfig.clampBlockOutlineWidth(TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH), 1.0e-6);
			assertEquals(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH,
				TweakifyModConfig.clampBlockOutlineWidth(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH), 1.0e-6);
			assertEquals(TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH,
				TweakifyModConfig.clampBlockOutlineWidth(TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH), 1.0e-6);
			assertEquals(0.0, TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH / TweakifyModConfig.BLOCK_OUTLINE_WIDTH_STEP
				- Math.rint(TweakifyModConfig.MIN_BLOCK_OUTLINE_WIDTH / TweakifyModConfig.BLOCK_OUTLINE_WIDTH_STEP), 1.0e-9);
			assertEquals(0.0, TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH / TweakifyModConfig.BLOCK_OUTLINE_WIDTH_STEP
				- Math.rint(TweakifyModConfig.DEFAULT_BLOCK_OUTLINE_WIDTH / TweakifyModConfig.BLOCK_OUTLINE_WIDTH_STEP), 1.0e-9);
			assertEquals(0.0, TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH / TweakifyModConfig.BLOCK_OUTLINE_WIDTH_STEP
				- Math.rint(TweakifyModConfig.MAX_BLOCK_OUTLINE_WIDTH / TweakifyModConfig.BLOCK_OUTLINE_WIDTH_STEP), 1.0e-9);
		}


		// --- 功能子设置：步高 / 投掷速度 / 液体范围 / 屏障扫描 ---

		// 跨步高度代码 → 实际步高，未知值回退 1 格（与旧版固定值一致）。
		@Test
		void autoStepUpHeightMapsCodesToStepHeights() {
			assertEquals(1.0, TweakifyModConfig.autoStepUpHeight(
				TweakifyModConfig.AUTO_STEP_UP_HEIGHT_ONE_BLOCK), 1.0e-9);
			assertEquals(1.5, TweakifyModConfig.autoStepUpHeight(
				TweakifyModConfig.AUTO_STEP_UP_HEIGHT_ONE_AND_HALF), 1.0e-9);
			assertEquals(2.0, TweakifyModConfig.autoStepUpHeight(
				TweakifyModConfig.AUTO_STEP_UP_HEIGHT_TWO_BLOCKS), 1.0e-9);
			assertEquals(1.0, TweakifyModConfig.autoStepUpHeight("unknown"), 1.0e-9,
				"unknown codes must fall back to the 1-block step height");
			assertEquals(1.0, TweakifyModConfig.autoStepUpHeight(null), 1.0e-9);
		}


		// 投掷速度百分比先夹紧再换算：手工改坏配置也不能掷出离谱速度。
		@Test
		void spawnEggThrowVelocityClampsPercent() {
			assertEquals(TweakifyModConfig.SPAWN_EGG_BASE_VELOCITY,
				TweakifyModConfig.spawnEggThrowVelocity(100), 1.0e-6);
			assertEquals(TweakifyModConfig.SPAWN_EGG_BASE_VELOCITY * 2.0F,
				TweakifyModConfig.spawnEggThrowVelocity(999), 1.0e-6, "percent clamps to the max");
			assertEquals(TweakifyModConfig.SPAWN_EGG_BASE_VELOCITY * 0.5F,
				TweakifyModConfig.spawnEggThrowVelocity(-10), 1.0e-6, "percent clamps to the min");
		}


		// 液体范围真值表：只水时岩浆被拒、只岩浆时水被拒，未知取值两项都放行。
		@Test
		void fluidPickScopeCoversWaterAndLavaMatrix() {
			assertTrue(TweakifyModConfig.fluidPickAllows(
				TweakifyModConfig.FLUID_PICK_WATER_AND_LAVA, true, false));
			assertTrue(TweakifyModConfig.fluidPickAllows(
				TweakifyModConfig.FLUID_PICK_WATER_AND_LAVA, false, true));
			assertTrue(TweakifyModConfig.fluidPickAllows(
				TweakifyModConfig.FLUID_PICK_WATER_ONLY, true, false));
			assertFalse(TweakifyModConfig.fluidPickAllows(
				TweakifyModConfig.FLUID_PICK_WATER_ONLY, false, true));
			assertTrue(TweakifyModConfig.fluidPickAllows(
				TweakifyModConfig.FLUID_PICK_LAVA_ONLY, false, true));
			assertFalse(TweakifyModConfig.fluidPickAllows(
				TweakifyModConfig.FLUID_PICK_LAVA_ONLY, true, false));
			assertTrue(TweakifyModConfig.fluidPickAllows(null, true, false),
				"unknown scopes fall back to allowing both fluids");
		}


		// 透明度重写：百分比夹紧到 10 ~ 100，只改 alpha，RGB 保持不变。
		@Test
		void withOpacityClampsPercentAndKeepsRgb() {
			int minimum = TweakifyModConfig.withOpacity(0x123456, 0);
			assertEquals(Math.round(TweakifyModConfig.MIN_CHAT_SELECTION_OPACITY * 255.0F / 100.0F),
				minimum >>> 24, "低于下限时夹紧到 10%");
			assertEquals(0x123456, minimum & 0xFFFFFF, "RGB 必须保留");

			int maximum = TweakifyModConfig.withOpacity(0x123456, 999);
			assertEquals(255, maximum >>> 24, "高于上限时夹紧到 100%");
			assertEquals(0x123456, maximum & 0xFFFFFF);
		}
	}
}
