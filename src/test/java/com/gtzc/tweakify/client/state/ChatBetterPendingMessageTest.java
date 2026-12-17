package com.gtzc.tweakify.client.state;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 待入列聊天元数据队列：聊天延迟导致多条消息排队时按顺序/原文匹配，不会互相覆盖。
 */
class ChatBetterPendingMessageTest {
	private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@AfterEach
	void clearQueue() {
		ChatBetterState.clear();
	}

	@Test
	void delayedMessagesKeepTheirOwnSenderAndRawContent() {
		ChatBetterState.queuePendingMessage(FIRST, "[CTP] share Steve 1 2 3 minecraft:overworld", null);
		ChatBetterState.queuePendingMessage(SECOND, "normal chat", null);
		Component firstContent = Component.literal("<Steve> [CTP] share Steve 1 2 3 minecraft:overworld");
		ChatBetterState.PendingMessage selected = ChatBetterState.selectPendingMessage(firstContent, null);
		assertEquals(FIRST, selected.sender());
		assertEquals("[CTP] share Steve 1 2 3 minecraft:overworld", selected.rawContent());
		assertEquals(FIRST, ChatBetterState.consumePendingSenderForMessage(firstContent, null));

		Component secondContent = Component.literal("<Alex> normal chat");
		ChatBetterState.PendingMessage second = ChatBetterState.selectPendingMessage(secondContent, null);
		assertEquals(SECOND, second.sender());
		assertEquals(SECOND, ChatBetterState.consumePendingSenderForMessage(secondContent, null));
		assertNull(ChatBetterState.peekPendingMessage());
	}

	@Test
	void staleEntriesBeforeMatchAreDiscardedAndSyntheticSenderWorks() {
		ChatBetterState.queuePendingMessage(FIRST, "blocked message", null);
		ChatBetterState.queuePendingMessage(SECOND, "visible message", null);
		Component visible = Component.literal("<Alex> visible message");
		ChatBetterState.PendingMessage selected = ChatBetterState.selectPendingMessage(visible, null);
		assertEquals(SECOND, selected.sender());
		assertEquals(SECOND, ChatBetterState.consumePendingSenderForMessage(visible, null));

		ChatBetterState.pushPendingSenderFront(FIRST);
		ChatBetterState.PendingMessage synthetic = ChatBetterState.peekPendingMessage();
		assertNull(synthetic.rawContent(), "synthetic entry must not be parsed as protocol");
		assertEquals(FIRST, ChatBetterState.consumePendingSenderForMessage(Component.literal("replaced"), null));
		assertTrue(ChatBetterState.consumePendingSenderIfFront(FIRST) == false);
	}

	@Test
	void shortRawContentDoesNotShadowLaterMessageAndUnmatchedKeepsQueue() {
		ChatBetterState.queuePendingMessage(FIRST, "你好", null);
		ChatBetterState.queuePendingMessage(SECOND, "你好，我在[CTP] share B 1 2 3 minecraft:overworld [/CTP]", null);
		Component content = Component.literal("<B> 你好，我在[CTP] share B 1 2 3 minecraft:overworld [/CTP]");
		assertEquals(SECOND, ChatBetterState.selectPendingMessage(content, null).sender(),
			"shorter earlier raw content must not match inside a later longer message");
		assertEquals(SECOND, ChatBetterState.consumePendingSenderForMessage(content, null));
		assertNull(ChatBetterState.peekPendingMessage());

		ChatBetterState.queuePendingMessage(FIRST, "blocked", null);
		Component unrelated = Component.literal("<Alex> unrelated");
		assertNull(ChatBetterState.selectPendingMessage(unrelated, null));
		assertNull(ChatBetterState.consumePendingSenderForMessage(unrelated, null), "unmatched message must not consume entries");
		assertEquals(FIRST, ChatBetterState.peekPendingMessage().sender());
		assertTrue(ChatBetterState.matchesUnsignedContent("<Alex> hello", "hello"));
		assertTrue(ChatBetterState.matchesUnsignedContent("hello", "hello"));
		assertFalse(ChatBetterState.matchesUnsignedContent("<Alex> sayhello", "hello"));
	}

	@Test
	void protocolConsumptionRemovesMatchedAndStaleEntries() {
		ChatBetterState.queuePendingMessage(FIRST, "blocked message", null);
		ChatBetterState.queuePendingMessage(SECOND, "[CTP] share Steve 1 2 3 minecraft:overworld [/CTP]", null);
		Component content = Component.literal("<Steve> [CTP] share Steve 1 2 3 minecraft:overworld [/CTP]");
		ChatBetterState.PendingMessage selected = ChatBetterState.selectPendingMessage(content, null);
		assertEquals(SECOND, selected.sender());
		assertTrue(ChatBetterState.consumePendingMessage(selected));
		assertFalse(ChatBetterState.consumePendingMessage(selected));
		assertNull(ChatBetterState.peekPendingMessage());
	}

	@Test
	void expectedLineDisambiguatesSameRawTextFromDifferentSenders() {
		ChatBetterState.queuePendingMessage(FIRST, "hello", null, "<A> hello", true);
		ChatBetterState.queuePendingMessage(SECOND, "hello", null, "<B> hello", true);
		Component content = Component.literal("<B> hello");
		ChatBetterState.PendingMessage selected = ChatBetterState.selectPendingMessage(content, null);
		assertEquals(SECOND, selected.sender(), "must match the exact decorated line instead of an older same-text entry");
		assertTrue(selected.verified());
		assertEquals(SECOND, ChatBetterState.consumePendingSenderForMessage(content, null));
		assertNull(ChatBetterState.peekPendingMessage());
	}

	@Test
	void sameSenderIdenticalExpectedLineMessagesConsumeInFifoOrder() {
		ChatBetterState.queuePendingMessage(FIRST, "dup", null, "<A> dup", true);
		ChatBetterState.queuePendingMessage(FIRST, "dup", null, "<A> dup", true);
		Component content = Component.literal("<A> dup");
		assertEquals(FIRST, ChatBetterState.consumePendingSenderForMessage(content, null));
		ChatBetterState.PendingMessage remaining = ChatBetterState.selectPendingMessage(content, null);
		assertNotNull(remaining, "second identical message must still have pending metadata");
		assertEquals(FIRST, remaining.sender());
		assertEquals(FIRST, ChatBetterState.consumePendingSenderForMessage(content, null));
		assertNull(ChatBetterState.peekPendingMessage());
	}

	@Test
	void unsignedMatchingSkipsSignedEntriesAndKeepsVerifiedFlag() {
		MessageSignature signature = new MessageSignature(new byte[MessageSignature.BYTES]);
		ChatBetterState.queuePendingMessage(FIRST, "same", signature, "<A> same", true);
		ChatBetterState.queuePendingMessage(SECOND, "same", null, "<B> same", false);
		assertNull(ChatBetterState.selectPendingMessage(Component.literal("<A> same"), null),
			"unsigned matching must not consume signed entries");
		ChatBetterState.PendingMessage selected =
			ChatBetterState.selectPendingMessage(Component.literal("<B> same"), null);
		assertEquals(SECOND, selected.sender());
		assertFalse(selected.verified());
		ChatBetterState.clear();
	}

	@Test
	void disguisedSenderResolutionUsesExactOrBoundarySuffixOnly() {
		List<String> names = List.of("Steve", "a", "Shop");
		assertEquals("Steve", ChatBetterState.resolveDisguisedPlayerName("Steve", names));
		assertEquals("Steve", ChatBetterState.resolveDisguisedPlayerName("[Admin] Steve", names));
		assertEquals("Steve", ChatBetterState.resolveDisguisedPlayerName("[Admin] steve", names));
		assertNull(ChatBetterState.resolveDisguisedPlayerName("Steve_Shop", names));
		assertNull(ChatBetterState.resolveDisguisedPlayerName("SteveShop", names));
		assertNull(ChatBetterState.resolveDisguisedPlayerName("Shopkeeper", names));
		assertNull(ChatBetterState.resolveDisguisedPlayerName("NPC", names));
	}
}
