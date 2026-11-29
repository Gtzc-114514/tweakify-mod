package com.gtzc.tweakify.client.state;

import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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
}
