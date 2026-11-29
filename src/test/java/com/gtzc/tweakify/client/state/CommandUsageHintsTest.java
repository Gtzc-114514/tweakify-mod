package com.gtzc.tweakify.client.state;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 指令用法提示解析：输入是“建议套用到输入框后的完整命令”，只匹配字面量指令/子指令节点；
 * 参数建议不显示，纯字面量分支（右侧会与建议重复）也不显示。
 */
class CommandUsageHintsTest {

	private static CommandDispatcher<Object> giveDispatcher() {
		CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
		dispatcher.register(LiteralArgumentBuilder.<Object>literal("give")
			.then(RequiredArgumentBuilder.<Object, String>argument("target", StringArgumentType.word())
				.then(RequiredArgumentBuilder.<Object, String>argument("item", StringArgumentType.word()))));
		dispatcher.register(LiteralArgumentBuilder.<Object>literal("list"));
		return dispatcher;
	}

	private static CommandDispatcher<Object> subcommandDispatcher() {
		CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
		dispatcher.register(LiteralArgumentBuilder.<Object>literal("gamemode")
			.then(LiteralArgumentBuilder.<Object>literal("survival")
				.then(RequiredArgumentBuilder.<Object, String>argument("value", StringArgumentType.word()))));
		return dispatcher;
	}

	private static CommandDispatcher<Object> literalBranchDispatcher() {
		CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
		dispatcher.register(LiteralArgumentBuilder.<Object>literal("weather")
			.then(LiteralArgumentBuilder.<Object>literal("clear").executes(context -> 1))
			.then(LiteralArgumentBuilder.<Object>literal("rain").executes(context -> 1)));
		return dispatcher;
	}

	@Test
	void rootCommandShowsSmartUsage() {
		String usage = CommandUsageHints.resolve(giveDispatcher(), new Object(), "/give", true);
		assertNotNull(usage, "一级指令应显示用法");
		assertTrue(usage.contains("<target>"), "用法应包含参数: " + usage);
		assertTrue(usage.contains("<item>"), "用法应包含后续参数: " + usage);
	}

	@Test
	void fullCommandFromSuggestionApplyIsParsed() {
		// 补全建议只包含当前词，渲染前用 Suggestion.apply 还原完整命令。
		Suggestion suggestion = new Suggestion(StringRange.between(10, 10), "survival");
		String fullCommand = suggestion.apply("/gamemode ");
		assertEquals("/gamemode survival", fullCommand);
		String usage = CommandUsageHints.resolve(subcommandDispatcher(), new Object(), fullCommand, true);
		assertNotNull(usage, "子指令应显示剩余参数用法");
		assertTrue(usage.contains("<value>"), "子指令用法应包含参数: " + usage);
	}

	@Test
	void subcommandSwitchLimitsHints() {
		assertNull(CommandUsageHints.resolve(subcommandDispatcher(), new Object(), "/gamemode survival", false),
			"关闭子指令用法后不显示子指令");
		assertNotNull(CommandUsageHints.resolve(subcommandDispatcher(), new Object(), "/gamemode survival", true),
			"开启后子指令应显示用法");
	}

	@Test
	void literalOnlyBranchesAreSkipped() {
		assertNull(CommandUsageHints.resolve(literalBranchDispatcher(), new Object(), "/weather", true),
			"纯字面量分支右侧会与建议重复，不应显示");
	}

	@Test
	void terminalCommandWithoutArgumentsHasNoHint() {
		assertNull(CommandUsageHints.resolve(giveDispatcher(), new Object(), "/list", true),
			"无参数指令没有可显示的用法");
	}

	@Test
	void parameterSuggestionIsIgnored() {
		assertNull(CommandUsageHints.resolve(giveDispatcher(), new Object(), "/give @p minecraft:diamond", true),
			"参数建议（物品 ID 等）不应显示用法");
	}

	@Test
	void unknownCommandIsIgnored() {
		assertNull(CommandUsageHints.resolve(giveDispatcher(), new Object(), "/unknown", true));
	}

	@Test
	void firstLineTrimsAndDropsFollowingLines() {
		assertEquals("a b", CommandUsageHints.firstLine("a b\nc d"));
		assertEquals("a b", CommandUsageHints.firstLine("  a b  "));
		assertEquals("", CommandUsageHints.firstLine(null));
	}
}
