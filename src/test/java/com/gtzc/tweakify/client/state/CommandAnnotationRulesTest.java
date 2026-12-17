package com.gtzc.tweakify.client.state;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 指令注释的纯逻辑：语言文件词条、自定义词条覆盖、排列格式、参数候选与中文参数提示。
 */
class CommandAnnotationRulesTest {
	private static final Map<String, String> ZH = loadLanguage();
	// 模拟游戏语言里的原版资源译名键（测试环境不加载原版语言文件）。
	private static final Map<String, String> VANILLA = Map.of(
		"item.minecraft.diamond", "钻石",
		"block.minecraft.stone", "石头",
		"entity.minecraft.zombie", "僵尸",
		"effect.minecraft.speed", "速度",
		"enchantment.minecraft.sharpness", "锋利",
		"attribute.name.generic.max_health", "最大生命值",
		"biome.minecraft.plains", "平原",
		"subtitles.entity.zombie.ambient", "僵尸低吼");

	private static Map<String, String> loadLanguage() {
		String path = "/assets/tweakify-mod/lang/zh_cn.json";
		try (InputStream stream = CommandAnnotationRulesTest.class.getResourceAsStream(path)) {
			assertTrue(stream != null, "missing resource " + path);
			JsonObject json = JsonParser.parseReader(
				new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
			Map<String, String> values = new HashMap<>();
			for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
				if (entry.getValue().isJsonPrimitive()) {
					values.put(entry.getKey(), entry.getValue().getAsString());
				}
			}
			return Map.copyOf(values);
		} catch (Exception exception) {
			throw new AssertionError("cannot load " + path, exception);
		}
	}

	private static String lookup(String key) {
		String value = ZH.get(key);
		return value != null ? value : VANILLA.get(key);
	}

	private static String translation(String original, String input) {
		return CommandAnnotationLabels.translation(original, input.length(), input, Map.of(),
			CommandAnnotationRulesTest::lookup);
	}

	@Test
	void builtInAndProfileLabelsResolve() {
		assertEquals("切换游戏模式",
			CommandAnnotationLabels.translation("gamemode", 1, "/gamemode", Map.of(), CommandAnnotationRulesTest::lookup));
		assertEquals("创造模式", translation("creative", "/gamemode "));
		assertEquals("<目标>", CommandAnnotationUsageLabels.translate("<targets>", CommandAnnotationRulesTest::lookup));
		assertEquals("<目标> <坐标>",
			CommandAnnotationUsageLabels.translate("<targets> <location>", CommandAnnotationRulesTest::lookup));
		assertEquals("<unknown>",
			CommandAnnotationUsageLabels.translate("<unknown>", CommandAnnotationRulesTest::lookup));
		assertEquals("仅此进度", translation("only", "/advancement grant @s "));
		assertEquals("晴天", translation("clear", "/weather "));
		assertEquals("死亡保留物品栏", translation("keep_inventory", "/gamerule "));
		assertEquals("死亡保留物品栏", translation("minecraft:keep_inventory", "/gamerule "));
	}

	@Test
	void argumentCandidatesUseLanguageLabels() {
		assertEquals("钻石", translation("minecraft:diamond", "/give @s "));
		assertEquals("僵尸", translation("minecraft:zombie", "/summon "));
		assertEquals("僵尸低吼", translation("minecraft:entity.zombie.ambient", "/playsound "));
		assertEquals("粒子效果", translation("minecraft:smoke", "/particle "));
		assertEquals("距离范围", translation("distance=", "/give @a["));
		assertEquals("排除创造模式", translation("!creative", "/give @a[gamemode="));
		assertEquals("主手", translation("weapon.mainhand", "/item replace entity @s "));
		assertEquals("容器槽位 5", translation("container.5", "/item replace entity @s "));
		assertEquals("死亡次数", translation("deathCount", "/scoreboard objectives add foo "));
		assertEquals("挖掘统计", translation("minecraft.mined:minecraft.stone", "/scoreboard objectives add foo "));
		assertEquals("侧边栏", translation("sidebar", "/scoreboard objectives setdisplay "));
		assertEquals("X、Y 轴", translation("xy", "/execute align "));
		assertEquals("顺时针 90°", translation("clockwise_90", "/place template foo 0 0 0 "));
		assertEquals("不镜像", translation("none", "/place template foo 0 0 0 none "));
	}

	@Test
	void formatFollowsOrder() {
		assertEquals("gamemode:切换游戏模式", CommandAnnotationLabels.format("gamemode", "切换游戏模式",
			TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_FIRST));
		assertEquals("切换游戏模式:gamemode", CommandAnnotationLabels.format("gamemode", "切换游戏模式",
			TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST));
		assertEquals("切换游戏模式", CommandAnnotationLabels.format("gamemode", "切换游戏模式",
			TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_ONLY));
		assertEquals("gamemode", CommandAnnotationLabels.format("gamemode", "切换游戏模式",
			TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_ONLY));
		assertEquals("gamemode", CommandAnnotationLabels.format("gamemode", null,
			TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_ONLY));
	}

	@Test
	void customLabelsOverrideBuiltIn() {
		Map<String, String> custom = CommandAnnotationLabels.parseCustomLabels(List.of(
			"/gamemode creative\t自定义创造",
			"/mycmd\t自定义指令",
			"invalid line"));
		assertEquals(2, custom.size());
		assertEquals("自定义创造", CommandAnnotationLabels.translation("creative", 10, "/gamemode ", custom,
			CommandAnnotationRulesTest::lookup));
		assertEquals("自定义指令", CommandAnnotationLabels.translation("mycmd", 1, "/mycmd", custom,
			CommandAnnotationRulesTest::lookup));
		assertEquals("切换游戏模式", CommandAnnotationLabels.translation("gamemode", 1, "/gamemode", custom,
			CommandAnnotationRulesTest::lookup));
		assertNull(CommandAnnotationLabels.translation("creative", 10, "gamemode ", custom,
			CommandAnnotationRulesTest::lookup), "非斜杠输入不翻译");
	}

	@Test
	void settingsReflectConfigAndRowCaps() {
		FunctionConfig functions = new TweakifyModConfig().functions;
		CommandAnnotationSettings defaults = CommandAnnotationSettings.from(functions);
		assertTrue(defaults.showEnglish());
		assertTrue(defaults.showChinese());
		assertFalse(defaults.chineseFirst());
		assertFalse(defaults.twoColumns());
		assertEquals(10, defaults.suggestionRows(300));
		assertEquals(5, defaults.suggestionRows(77));
		assertEquals(0x55FFFF, defaults.englishRgb(false));
		assertEquals(0xFFFF55, defaults.englishRgb(true));
		assertEquals(0x55FF55, defaults.chineseRgb(false));
		assertEquals(0xFFFF55, defaults.chineseRgb(true));

		functions.commandAnnotationLayout = TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS;
		functions.commandAnnotationOrder = TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST;
		functions.commandAnnotationRows = TweakifyModConfig.COMMAND_ANNOTATION_ROWS_AUTO;
		CommandAnnotationSettings columns = CommandAnnotationSettings.from(functions);
		assertTrue(columns.twoColumns());
		assertTrue(columns.chineseFirst());
		assertEquals(23, columns.suggestionRows(300));
	}

	private static CommandAnnotationSettings settings(String order, String layout) {
		FunctionConfig functions = new TweakifyModConfig().functions;
		functions.commandAnnotationOrder = order;
		functions.commandAnnotationLayout = layout;
		return CommandAnnotationSettings.from(functions);
	}

	private static void assertSlotInvariant(CommandAnnotationLayout layout, List<CommandAnnotationRenderer.ColumnSlot> slots) {
		int expectedEnd = 0;
		for (int i = 0; i < slots.size(); i++) {
			CommandAnnotationRenderer.ColumnSlot slot = slots.get(i);
			assertEquals(expectedEnd, slot.x(), "slot " + i + " x");
			assertTrue(slot.width() > 0, "slot width must be positive");
			expectedEnd = slot.x() + slot.width() + CommandAnnotationLayout.GAP;
		}
		if (!slots.isEmpty()) {
			expectedEnd -= CommandAnnotationLayout.GAP;
		}
		assertEquals(layout.totalWidth(), expectedEnd, "slots must end at totalWidth");
	}

	@Test
	void twoColumnLayoutsPlaceColumnsInOrderAndFitScreen() {
		CommandAnnotationSettings chineseFirst = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS);
		CommandAnnotationSettings englishFirst = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_FIRST,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS);
		CommandAnnotationLayout layout = new CommandAnnotationLayout(40, 60, 0, true, false, false, 108);

		CommandAnnotationRenderer.TwoColumnSlots zhFirstSlots =
			CommandAnnotationRenderer.twoColumnSlots(chineseFirst, layout);
		assertEquals(68, zhFirstSlots.englishX(), "中文在前时英文列位于中文列右侧");
		assertEquals(0, zhFirstSlots.chineseX());
		CommandAnnotationRenderer.TwoColumnSlots enFirstSlots =
			CommandAnnotationRenderer.twoColumnSlots(englishFirst, layout);
		assertEquals(0, enFirstSlots.englishX());
		assertEquals(48, enFirstSlots.chineseX(), "英文在前时中文列位于英文列右侧");

		int[] normal = CommandAnnotationRenderer.fitTwoColumns(100, 100, 300);
		assertEquals(100, normal[0]);
		assertEquals(100, normal[1]);
		int[] narrow = CommandAnnotationRenderer.fitTwoColumns(100, 100, 108);
		assertEquals(108, narrow[0] + CommandAnnotationLayout.GAP + narrow[1]);
		assertTrue(narrow[0] > 0 && narrow[1] > 0);
		assertNull(CommandAnnotationRenderer.fitTwoColumns(100, 100, 24), "空间不足时回退紧凑单行");
		assertNull(CommandAnnotationRenderer.fitTwoColumns(100, 100, 4));
	}

	@Test
	void combinedCompactOrderMatchesEachMode() {
		CommandAnnotationSettings englishFirst = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_FIRST,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COMPACT);
		CommandAnnotationSettings chineseFirst = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COMPACT);
		CommandAnnotationSettings chineseOnly = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_ONLY,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COMPACT);
		CommandAnnotationSettings englishOnly = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_ONLY,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COMPACT);

		assertEquals(List.of('E', 'U', 'Z'), CommandAnnotationRenderer.combinedCompactOrder(englishFirst, true, true));
		assertEquals(List.of('E', 'U'), CommandAnnotationRenderer.combinedCompactOrder(englishFirst, true, false));
		assertEquals(List.of('U', 'Z', 'E'), CommandAnnotationRenderer.combinedCompactOrder(chineseFirst, true, true));
		assertEquals(List.of('U', 'E'), CommandAnnotationRenderer.combinedCompactOrder(chineseFirst, true, false));
		assertEquals(List.of('U', 'Z'), CommandAnnotationRenderer.combinedCompactOrder(chineseOnly, true, true));
		assertEquals(List.of('U', 'Z'), CommandAnnotationRenderer.combinedCompactOrder(chineseOnly, true, false),
			"只显示中文时缺翻译的候选仍占据注释列，不改变用途在左的位置");
		assertEquals(List.of('Z'), CommandAnnotationRenderer.combinedCompactOrder(chineseOnly, false, false));
		assertEquals(List.of('E', 'U'), CommandAnnotationRenderer.combinedCompactOrder(englishOnly, true, true));
		assertEquals(List.of('E'), CommandAnnotationRenderer.combinedCompactOrder(englishOnly, false, false));
	}

	@Test
	void combinedColumnSlotsStayAlignedInEveryMode() {
		CommandAnnotationSettings englishFirst = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_FIRST,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS);
		CommandAnnotationSettings chineseFirst = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_FIRST,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS);
		CommandAnnotationSettings chineseOnly = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_CHINESE_ONLY,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS);
		CommandAnnotationSettings englishOnly = settings(TweakifyModConfig.COMMAND_ANNOTATION_ORDER_ENGLISH_ONLY,
			TweakifyModConfig.COMMAND_ANNOTATION_LAYOUT_COLUMNS);

		CommandAnnotationLayout englishFirstLayout =
			new CommandAnnotationLayout(100, 120, 80, false, true, false, 316);
		List<CommandAnnotationRenderer.ColumnSlot> enSlots =
			CommandAnnotationRenderer.combinedColumnSlots(englishFirst, englishFirstLayout);
		assertEquals(List.of('E', 'U', 'Z'), enSlots.stream().map(CommandAnnotationRenderer.ColumnSlot::kind).toList());
		assertSlotInvariant(englishFirstLayout, enSlots);

		CommandAnnotationLayout chineseFirstLayout =
			new CommandAnnotationLayout(100, 120, 80, false, true, false, 316);
		List<CommandAnnotationRenderer.ColumnSlot> zhSlots =
			CommandAnnotationRenderer.combinedColumnSlots(chineseFirst, chineseFirstLayout);
		assertEquals(List.of('U', 'Z', 'E'), zhSlots.stream().map(CommandAnnotationRenderer.ColumnSlot::kind).toList());
		assertEquals(0, zhSlots.get(0).x());
		assertEquals(88, zhSlots.get(1).x());
		assertEquals(216, zhSlots.get(2).x());
		assertSlotInvariant(chineseFirstLayout, zhSlots);

		CommandAnnotationLayout chineseOnlyLayout =
			new CommandAnnotationLayout(0, 150, 80, false, true, false, 238);
		List<CommandAnnotationRenderer.ColumnSlot> zhOnlySlots =
			CommandAnnotationRenderer.combinedColumnSlots(chineseOnly, chineseOnlyLayout);
		assertEquals(List.of('U', 'Z'), zhOnlySlots.stream().map(CommandAnnotationRenderer.ColumnSlot::kind).toList());
		assertEquals(0, zhOnlySlots.get(0).x());
		assertEquals(88, zhOnlySlots.get(1).x());
		assertSlotInvariant(chineseOnlyLayout, zhOnlySlots);

		CommandAnnotationLayout englishOnlyLayout =
			new CommandAnnotationLayout(120, 0, 80, false, true, false, 208);
		List<CommandAnnotationRenderer.ColumnSlot> enOnlySlots =
			CommandAnnotationRenderer.combinedColumnSlots(englishOnly, englishOnlyLayout);
		assertEquals(List.of('E', 'U'), enOnlySlots.stream().map(CommandAnnotationRenderer.ColumnSlot::kind).toList());
		assertEquals(0, enOnlySlots.get(0).x());
		assertEquals(128, enOnlySlots.get(1).x());
		assertSlotInvariant(englishOnlyLayout, enOnlySlots);

		CommandAnnotationLayout noChineseLayout =
			new CommandAnnotationLayout(100, 0, 80, false, true, false, 188);
		List<CommandAnnotationRenderer.ColumnSlot> noChineseSlots =
			CommandAnnotationRenderer.combinedColumnSlots(chineseFirst, noChineseLayout);
		assertEquals(List.of('U', 'E'), noChineseSlots.stream().map(CommandAnnotationRenderer.ColumnSlot::kind).toList());
		assertSlotInvariant(noChineseLayout, noChineseSlots);
	}

	@Test
	void combinedColumnsNeverExceedAvailableWidth() {
		int[] unchanged = CommandAnnotationRenderer.fitCombinedColumns(100, 80, 120, 400);
		assertEquals(100, unchanged[0]);
		assertEquals(80, unchanged[1]);
		assertEquals(120, unchanged[2]);

		int[] trimmed = CommandAnnotationRenderer.fitCombinedColumns(200, 150, 250, 100);
		int columns = 0;
		for (int width : trimmed) {
			assertTrue(width >= 0);
			if (width > 0) {
				columns++;
			}
		}
		int total = trimmed[0] + trimmed[1] + trimmed[2] + Math.max(0, columns - 1) * CommandAnnotationLayout.GAP;
		assertTrue(total <= 100, "trimmed columns must fit available width: " + total);

		int[] chineseOnlyTrimmed = CommandAnnotationRenderer.fitCombinedColumns(0, 80, 150, 100);
		assertTrue(chineseOnlyTrimmed[0] + chineseOnlyTrimmed[1] + chineseOnlyTrimmed[2]
			+ CommandAnnotationLayout.GAP <= 100);
		assertTrue(chineseOnlyTrimmed[2] > 0, "中文注释列优先保留");

		assertNull(CommandAnnotationRenderer.fitCombinedColumns(100, 80, 120, 30),
			"窄窗口退回紧凑单行，避免双列超出屏幕");
		assertNull(CommandAnnotationRenderer.fitCombinedColumns(100, 80, 120, 24));
		assertNull(CommandAnnotationRenderer.fitCombinedColumns(200, 150, 250, 40),
			"裁剪后列宽过小时应回退紧凑单行，避免出现 1 像素不可见列");
		int[] boundary = CommandAnnotationRenderer.fitCombinedColumns(200, 150, 250, 50);
		assertTrue(boundary[0] >= 8 && boundary[1] >= 8 && boundary[2] >= 8);
	}
}
