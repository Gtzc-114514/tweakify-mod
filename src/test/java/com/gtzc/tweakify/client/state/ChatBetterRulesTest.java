package com.gtzc.tweakify.client.state;

import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 更好的聊天框纯逻辑：时间戳格式、装饰列宽度与重复消息后缀。
 */
class ChatBetterRulesTest {

	@AfterEach
	void clearState() {
		ChatBetterState.clear();
	}

	@Test
	void fullTimestampHasSeconds() {
		assertTrue(ChatBetterState.formatTimestamp(0L, true).matches("\\[\\d{2}:\\d{2}:\\d{2}]"));
	}

	@Test
	void shortTimestampHasNoSeconds() {
		assertTrue(ChatBetterState.formatTimestamp(0L, false).matches("\\[\\d{2}:\\d{2}]"));
	}

	@Test
	void timestampSamplesMatchFormats() {
		assertEquals("[00:00:00]", ChatBetterState.sampleTimestamp(true));
		assertEquals("[00:00]", ChatBetterState.sampleTimestamp(false));
	}

	@Test
	void decorWidthAddsEnabledColumns() {
		assertEquals(0, ChatBetterState.decorWidth(false, 0, false));
		assertEquals(50, ChatBetterState.decorWidth(true, 48, false));
		assertEquals(10, ChatBetterState.decorWidth(false, 0, true));
		assertEquals(60, ChatBetterState.decorWidth(true, 48, true));
	}

	@Test
	void fullFormatDependsOnlyOnShortCode() {
		assertTrue(ChatBetterState.isFullFormat("full"));
		assertFalse(ChatBetterState.isFullFormat("short"));
		assertTrue(ChatBetterState.isFullFormat(null));
	}

	@Test
	void compactedContentKeepsBaseAndAppendsCount() {
		GuiMessage message = new GuiMessage(0, Component.literal("hello"), null,
			GuiMessageSource.SYSTEM_SERVER, null);
		Component compacted = ChatBetterState.compactedContent(message, 3);
		assertEquals("hello (3x)", compacted.getString());
	}

	@Test
	void repeatedCompactionUsesBaseContent() {
		GuiMessage first = new GuiMessage(0, Component.literal("hi"), null,
			GuiMessageSource.SYSTEM_SERVER, null);
		ChatBetterState.recordReceived(first);
		assertEquals("hi", ChatBetterState.baseContentOf(first).getString());

		// 第一次合并后消息内容带后缀，但比较与重建都必须回到原始文本。
		GuiMessage merged = new GuiMessage(0, ChatBetterState.compactedContent(first, 2), null,
			GuiMessageSource.SYSTEM_SERVER, null);
		ChatBetterState.migrate(first, merged, 2);
		assertEquals("hi", ChatBetterState.baseContentOf(merged).getString());
		assertEquals("hi (3x)", ChatBetterState.compactedContent(merged, 3).getString());
	}

	@Test
	void senderSurvivesStateMergeAndMigration() {
		GuiMessage first = new GuiMessage(0, Component.literal("hi"), null,
			GuiMessageSource.PLAYER, null);
		UUID sender = UUID.fromString("00000000-0000-0000-0000-000000000001");
		// 发送者先于接收时间记录也必须保留（合并状态表后不再依赖调用顺序）。
		ChatBetterState.recordSender(first, sender);
		ChatBetterState.recordReceived(first);
		assertEquals(sender, ChatBetterState.senderOf(first));

		GuiMessage merged = new GuiMessage(0, ChatBetterState.compactedContent(first, 2), null,
			GuiMessageSource.PLAYER, null);
		ChatBetterState.migrate(first, merged, 2);
		assertEquals(sender, ChatBetterState.senderOf(merged), "压缩迁移后发送者应保留");
		assertEquals("hi", ChatBetterState.baseContentOf(merged).getString());
		assertEquals(2, ChatBetterState.repeats(merged));
	}

	@Test
	void recordingSameMessageTwiceKeepsBaseAndRepeats() {
		GuiMessage message = new GuiMessage(0, Component.literal("hi"), null,
			GuiMessageSource.SYSTEM_SERVER, null);
		ChatBetterState.recordReceived(message);
		ChatBetterState.migrate(message, message, 2);
		ChatBetterState.recordReceived(message);
		assertEquals(2, ChatBetterState.repeats(message), "重复记录不应重置次数");
		assertEquals("hi", ChatBetterState.baseContentOf(message).getString(),
			"重复记录应保留原始内容");
	}

	@Test
	void baseTextTracksOriginalContent() {
		GuiMessage message = new GuiMessage(0, Component.literal("hi"), null,
			GuiMessageSource.SYSTEM_SERVER, null);
		assertEquals("hi", ChatBetterState.baseTextOf(message), "未记录时应回退到当前内容");
		ChatBetterState.recordReceived(message);
		assertEquals("hi", ChatBetterState.baseTextOf(message));

		GuiMessage merged = new GuiMessage(0, ChatBetterState.compactedContent(message, 2), null,
			GuiMessageSource.SYSTEM_SERVER, null);
		ChatBetterState.migrate(message, merged, 2);
		assertEquals("hi", ChatBetterState.baseTextOf(merged), "压缩迁移后原始文本应保留");
	}

	@Test
	void refreshRequestIsConsumedOnce() {
		assertFalse(ChatBetterState.consumeRefreshRequest());
		ChatBetterState.requestRefresh();
		assertTrue(ChatBetterState.consumeRefreshRequest());
		assertFalse(ChatBetterState.consumeRefreshRequest(), "一次请求只重建一次");

		ChatBetterState.requestRefresh();
		ChatBetterState.clear();
		assertFalse(ChatBetterState.consumeRefreshRequest(), "清空聊天应丢弃待刷新标记");
	}

	@Test
	void chatRaiseFollowsConfigAndStaysInRange() {
		FunctionConfig functions = new TweakifyModConfig().functions;
		functions.betterChat = true;
		functions.chatRaise = 40;
		assertEquals(40, ChatBetterState.chatRaise(functions), "合法值原样生效");

		functions.chatRaise = TweakifyModConfig.MAX_CHAT_RAISE + 100;
		assertEquals(TweakifyModConfig.MAX_CHAT_RAISE, ChatBetterState.chatRaise(functions),
			"手工改大的值必须夹回上限");
		functions.chatRaise = TweakifyModConfig.MIN_CHAT_RAISE - 5;
		assertEquals(TweakifyModConfig.MIN_CHAT_RAISE, ChatBetterState.chatRaise(functions),
			"负值必须夹回下限");

		functions.betterChat = false;
		functions.chatRaise = 40;
		assertEquals(0, ChatBetterState.chatRaise(functions),
			"更好的聊天框关闭时回到原版位置");
	}

	@Test
	void chatBottomSubtractsRaiseBeforeChatScaling() {
		assertEquals(440, ChatBetterState.chatBottom(480, 1.0, 0), "上移 0 时与原版底边一致");
		assertEquals(420, ChatBetterState.chatBottom(480, 1.0, 20), "上移量按屏幕像素扣除");
		assertEquals(220, ChatBetterState.chatBottom(480, 2.0, 0), "先除缩放再取整");
		assertEquals(210, ChatBetterState.chatBottom(480, 2.0, 20), "缩放不影响上移距离本身");
	}
}
