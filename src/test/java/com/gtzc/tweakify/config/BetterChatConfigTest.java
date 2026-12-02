package com.gtzc.tweakify.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 更好的聊天框的配置接线：根开关归入功能标签并注册命令，
 * 时间戳/格式/头像/压缩/历史数量作为子设置挂在根开关下，默认开启。
 */
class BetterChatConfigTest {
	private static final List<String> SUB_OPTIONS = List.of(
		"chatTimestamp", "chatTimestampFormat", "chatHeads", "chatCompact", "chatHistoryLimit",
		"chatRaise", "chatInputMemory", "chatFadeProgressBar", "chatTextSelection");

	@Test
	void chatIsFunctionRoot() {
		ConfigCatalog.Entry entry = ConfigCatalog.entryOf("betterChat");
		assertNotNull(entry, "更好的聊天框未登记到配置目录");
		assertTrue(entry.isRoot(), "更好的聊天框必须是根开关");
		assertTrue(entry.command(), "更好的聊天框应注册 /tweakify 命令");
		assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf("betterChat"),
			"更好的聊天框必须归入功能标签");
	}

	@Test
	void everySubOptionHangsUnderChat() {
		for (String name : SUB_OPTIONS) {
			ConfigCatalog.Entry entry = ConfigCatalog.entryOf(name);
			assertNotNull(entry, "未登记更好的聊天框子项: " + name);
			assertEquals("betterChat", entry.parent(), "子项必须挂在更好的聊天框下: " + name);
			assertFalse(entry.isRoot(), "子项不能是根开关: " + name);
			assertEquals(ConfigCatalog.Tab.FUNCTION, ConfigCatalog.tabOf(name),
				"子项必须归入功能标签: " + name);
		}
	}

	@Test
	void migratedChatGroupsKeepTheirChildren() {
		assertEquals("chatInputMemory", ConfigCatalog.entryOf("chatInputMemoryIgnoreCommands").parent(),
			"命令草稿放行应随内容记忆一起迁移");
		assertEquals("chatInputMemory", ConfigCatalog.entryOf("chatInputMemoryMaxLength").parent(),
			"记忆长度上限应随内容记忆一起迁移");
		assertEquals("chatTextSelection", ConfigCatalog.entryOf("chatSelectionColor").parent(),
			"框选颜色应随框选一起迁移");
		assertEquals("chatTextSelection", ConfigCatalog.entryOf("chatSelectionOpacity").parent(),
			"框选透明度应随框选一起迁移");
		assertEquals("chatTextSelection", ConfigCatalog.entryOf("chatSelectionAutoCopy").parent(),
			"松开自动复制应随框选一起迁移");
	}

	@Test
	void migratedChatGroupsKeepTheirCommands() {
		for (String name : List.of("chatInputMemory", "chatFadeProgressBar", "chatTextSelection")) {
			assertTrue(ConfigCatalog.entryOf(name).command(), "迁移后仍应保留 /tweakify 命令: " + name);
		}
	}

	@Test
	void defaultsMatchChatBehavior() {
		TweakifyModConfig config = new TweakifyModConfig();
		assertTrue(config.getBoolean("betterChat"), "更好的聊天框默认应开启");
		assertTrue(config.getBoolean("chatTimestamp"), "时间戳默认应开启");
		assertTrue(config.getBoolean("chatHeads"), "头像默认应开启");
		assertTrue(config.getBoolean("chatCompact"), "重复消息压缩默认应开启");
		assertEquals(TweakifyModConfig.CHAT_TIMESTAMP_FORMAT_FULL,
			config.getString("chatTimestampFormat"), "时间戳默认使用完整格式");
		assertEquals(TweakifyModConfig.DEFAULT_CHAT_HISTORY_LIMIT,
			config.getInteger("chatHistoryLimit"), "历史数量默认与原版一致");
		assertEquals(TweakifyModConfig.DEFAULT_CHAT_RAISE,
			config.getInteger("chatRaise"), "聊天上移默认启用，避开底部生命/盔甲 HUD");
		assertTrue(TweakifyModConfig.MIN_CHAT_RAISE >= 0 && TweakifyModConfig.MAX_CHAT_RAISE > 0,
			"上移距离允许范围必须包含 0 与原版位置以上的正值");
	}
}
