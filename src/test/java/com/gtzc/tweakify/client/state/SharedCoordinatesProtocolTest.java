package com.gtzc.tweakify.client.state;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 共享坐标协议：编解码往返、前缀解析与非法输入拒绝。
 */
class SharedCoordinatesProtocolTest {

	@Test
	void shareRoundTrip() {
		String encoded = SharedCoordinatesProtocol.encodeShare("Steve",
			123.456, 64.0, -20.5, "minecraft:overworld");
		Optional<SharedCoordinatesProtocol.Message> parsed = SharedCoordinatesProtocol.parse(encoded);
		assertTrue(parsed.isPresent());
		SharedCoordinatesProtocol.Message message = parsed.get();
		assertEquals(SharedCoordinatesProtocol.Kind.SHARE, message.kind());
		assertEquals("Steve", message.name());
		assertEquals(123.46, message.x(), 1.0e-9);
		assertEquals(64.0, message.y(), 1.0e-9);
		assertEquals(-20.5, message.z(), 1.0e-9);
		assertEquals("minecraft:overworld", message.dimension());
	}

	@Test
	void requestAndInviteRoundTrip() {
		String request = SharedCoordinatesProtocol.encodeRequest("Alex", "Steve", 1, 2, 3, "minecraft:the_nether");
		SharedCoordinatesProtocol.Message parsedRequest = SharedCoordinatesProtocol.parse(request).orElseThrow();
		assertEquals(SharedCoordinatesProtocol.Kind.REQUEST, parsedRequest.kind());
		assertEquals("Alex", parsedRequest.name());
		assertEquals("Steve", parsedRequest.other());
		assertEquals("minecraft:the_nether", parsedRequest.dimension());

		String invite = SharedCoordinatesProtocol.encodeInvite("Steve", "Alex", 10, 20, 30, "minecraft:overworld");
		SharedCoordinatesProtocol.Message parsedInvite = SharedCoordinatesProtocol.parse(invite).orElseThrow();
		assertEquals(SharedCoordinatesProtocol.Kind.INVITE, parsedInvite.kind());
		assertEquals("Steve", parsedInvite.name());
		assertEquals("Alex", parsedInvite.other());

		String accept = SharedCoordinatesProtocol.encodeInviteAccept("Alex", "Steve", 10, 20, 30,
			"minecraft:overworld");
		assertEquals(SharedCoordinatesProtocol.Kind.INVITE_ACCEPT,
			SharedCoordinatesProtocol.parse(accept).orElseThrow().kind());
		assertEquals(SharedCoordinatesProtocol.Kind.ACCEPT,
			SharedCoordinatesProtocol.parse(SharedCoordinatesProtocol.encodeAccept("Steve", "Alex"))
				.orElseThrow().kind());
		assertEquals(SharedCoordinatesProtocol.Kind.DENY,
			SharedCoordinatesProtocol.parse(SharedCoordinatesProtocol.encodeDeny("Steve", "Alex"))
				.orElseThrow().kind());
		assertEquals(SharedCoordinatesProtocol.Kind.INVITE_DENY,
			SharedCoordinatesProtocol.parse(SharedCoordinatesProtocol.encodeInviteDeny("Alex", "Steve"))
				.orElseThrow().kind());
	}

	@Test
	void onlyParsesMessagesStartingWithMarker() {
		String encoded = SharedCoordinatesProtocol.encodeShare("Steve", 1, 2, 3, "minecraft:overworld");
		assertTrue(SharedCoordinatesProtocol.parse("<Alex> " + encoded).isEmpty(),
			"decorated prefix must not be parsed");
		assertTrue(SharedCoordinatesProtocol.parse("hello " + encoded).isEmpty(),
			"ordinary chat quoting [CTP] must not be consumed");
		assertTrue(SharedCoordinatesProtocol.parse("prefix[CTP] share Steve 1 2 3 minecraft:overworld").isEmpty());
		assertTrue(SharedCoordinatesProtocol.parse(encoded).isPresent());
	}

	@Test
	void rejectsMalformedOrUnsafeMessages() {
		assertTrue(SharedCoordinatesProtocol.parse("hello world").isEmpty());
		assertTrue(SharedCoordinatesProtocol.parse("[CTP] share Steve 1 2 3").isEmpty(), "missing dimension");
		assertTrue(SharedCoordinatesProtocol.parse("[CTP] share 1 Steve 1 2 3 minecraft:overworld").isEmpty(),
			"legacy self-reported admin flag is rejected");
		assertTrue(SharedCoordinatesProtocol.parse("[CTP] share Steve 1 2 3 minecraft:overworld").isPresent());
		assertTrue(SharedCoordinatesProtocol.parse("[CTP] share Ste ve 1 2 3 minecraft:overworld").isEmpty(),
			"name must not contain spaces");
		assertTrue(SharedCoordinatesProtocol.parse("[CTP] share Steve 1 2 NaN minecraft:overworld").isEmpty(),
			"NaN coordinate");
		assertTrue(SharedCoordinatesProtocol.parse("[CTP] share Steve 1 2 3 minecraft:overworld;kill").isEmpty(),
			"unsafe dimension");
		assertTrue(SharedCoordinatesProtocol.parse("[CTP] request Alex Steve 1 2 3 bad").isEmpty());
		assertFalse(SharedCoordinatesProtocol.isValidName("Ste ve"));
		assertFalse(SharedCoordinatesProtocol.isValidName("Steve;"));
	}

	@Test
	void formatsCoordinatesAndNormalizesDimensions() {
		assertEquals("0", SharedCoordinatesProtocol.formatCoordinate(-0.0));
		assertEquals("123.46", SharedCoordinatesProtocol.formatCoordinate(123.456));
		assertEquals("(1, 2.5, -3.25)",
			SharedCoordinatesProtocol.formatCoordinates(1, 2.5, -3.25));
		assertEquals("minecraft:the_nether",
			SharedCoordinatesProtocol.normalizeDimensionArgument("the_nether"));
		assertEquals("minecraft:overworld",
			SharedCoordinatesProtocol.normalizeDimensionArgument("overworld"));
	}

	@Test
	void inlineShareTriggerKeepsSurroundingText() {
		String encoded = SharedCoordinatesProtocol.encodeShare("Steve", 1, 2, 3, "minecraft:overworld");
		String expanded = SharedCoordinatesService.expandShareTriggers("我在{ctp}等你", encoded);
		assertEquals("我在" + encoded + "等你", expanded);
		String twice = SharedCoordinatesService.expandShareTriggers("{ctp} 和 {ctp}", encoded);
		assertEquals(encoded + " 和 " + encoded, twice);
		assertEquals("没有触发器", SharedCoordinatesService.expandShareTriggers("没有触发器", encoded));
		assertEquals("我在{ctp}", SharedCoordinatesService.expandShareTriggers("我在{ctp}", null));
		String tooLong = "x".repeat(230) + "{ctp}";
		assertNull(SharedCoordinatesService.expandShareTriggers(tooLong, encoded),
			"expanded message over 256 chars is rejected");
		assertNotNull(SharedCoordinatesService.expandShareTriggers("x".repeat(10) + "{ctp}", encoded));

		List<SharedCoordinatesProtocol.Token> tokens = SharedCoordinatesProtocol.findTokens(expanded);
		assertEquals(1, tokens.size());
		SharedCoordinatesProtocol.Token token = tokens.get(0);
		assertEquals(2, token.start());
		assertEquals(expanded.length() - 2, token.end());
		assertEquals("我在", expanded.substring(0, token.start()));
		assertEquals("等你", expanded.substring(token.end()));
		assertEquals(SharedCoordinatesProtocol.Kind.SHARE, token.message().kind());
		assertEquals("Steve", token.message().name());
		assertTrue(SharedCoordinatesProtocol.parse(expanded).isEmpty(), "inline chat is not a whole protocol message");
	}

	@Test
	void inlineScanningIgnoresMalformedSegmentsAndSupportsMultiple() {
		String encoded = SharedCoordinatesProtocol.encodeShare("Steve", 1, 2, 3, "minecraft:overworld");
		String two = "A" + encoded + "B" + encoded + "C";
		List<SharedCoordinatesProtocol.Token> tokens = SharedCoordinatesProtocol.findTokens(two);
		assertEquals(2, tokens.size());
		assertEquals(1, tokens.get(0).start());
		assertEquals(two.length() - 1, tokens.get(1).end());
		assertTrue(SharedCoordinatesProtocol.findTokens("我在[CTP] share Steve 1 2 3 [/CTP]").isEmpty(),
			"incomplete share segment must be ignored");
		assertTrue(SharedCoordinatesProtocol.findTokens("hello [CTP] share Steve 1 2 3 minecraft:overworld").isEmpty(),
			"marker without end tag must not be consumed");
		assertTrue(SharedCoordinatesProtocol.findTokens("我在[CTP] 乱写 [/CTP]结束").isEmpty());
	}

	@Test
	void ctpTargetSuggestionsIncludeSelectorsAndOnlinePlayers() {
		List<String> all = SharedCoordinatesService.targetSuggestions("", List.of("Steve", "Alex"));
		assertEquals(List.of("@a", "@s", "Alex", "Steve"), all);
		assertEquals(List.of("Alex"), SharedCoordinatesService.targetSuggestions("a", List.of("Steve", "Alex")));
		assertEquals(List.of("@a"), SharedCoordinatesService.targetSuggestions("@A", List.of("Steve")));
		assertEquals(List.of("@a", "@s", "@Steve"),
			SharedCoordinatesService.targetSuggestions("@", List.of("Steve")));
		assertEquals(List.of("@Steve"), SharedCoordinatesService.targetSuggestions("@st", List.of("Steve")));
		assertTrue(SharedCoordinatesService.targetSuggestions("zzz", List.of("Steve")).isEmpty());
	}

	@Test
	void ctpTargetArgumentAcceptsAtPrefixAndSelectors() throws Exception {
		assertEquals("@a", parseTarget("@a"));
		assertEquals("@s", parseTarget("@s"));
		assertEquals("@Steve", parseTarget("@Steve"));
		assertEquals("Steve", parseTarget("Steve"));
		StringReader reader = new StringReader("@Alex extra");
		assertEquals("@Alex", CtpTargetArgumentType.INSTANCE.parse(reader));
		assertTrue(reader.canRead(), "custom argument stops at whitespace so dispatcher can continue");

		CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
		dispatcher.register(LiteralArgumentBuilder.literal("ctp")
			.then(RequiredArgumentBuilder.argument("target", CtpTargetArgumentType.INSTANCE)));
		assertEquals("@a", dispatcher.parse("ctp @a", new Object())
			.getContext().build("ctp @a").getArgument("target", String.class));
		assertEquals("@Steve", dispatcher.parse("ctp @Steve", new Object())
			.getContext().build("ctp @Steve").getArgument("target", String.class));
	}

	private static String parseTarget(String input) throws Exception {
		StringReader reader = new StringReader(input);
		String parsed = CtpTargetArgumentType.INSTANCE.parse(reader);
		assertTrue(!reader.canRead(), "target argument must consume the whole token");
		return parsed;
	}

	@Test
	void inviteSelectionSupportsSelectorsAndOnlinePlayers() {
		List<String> online = List.of("Alex", "Steve", "Bob");
		SharedCoordinatesService.InviteTargetSelection all =
			SharedCoordinatesService.selectInviteTargets("@a", "Alex", online);
		assertEquals(SharedCoordinatesService.InviteTargetStatus.OK, all.status());
		assertEquals(List.of("Bob", "Steve"), all.targets());

		SharedCoordinatesService.InviteTargetSelection self =
			SharedCoordinatesService.selectInviteTargets("@s", "Alex", online);
		assertEquals(SharedCoordinatesService.InviteTargetStatus.SELF, self.status());
		assertEquals(SharedCoordinatesService.InviteTargetStatus.SELF,
			SharedCoordinatesService.selectInviteTargets("Alex", "Alex", online).status());

		SharedCoordinatesService.InviteTargetSelection atName =
			SharedCoordinatesService.selectInviteTargets("@steve", "Alex", online);
		assertEquals(SharedCoordinatesService.InviteTargetStatus.OK, atName.status());
		assertEquals(List.of("Steve"), atName.targets());
		assertEquals(List.of("Steve"),
			SharedCoordinatesService.selectInviteTargets("STEVE", "Alex", online).targets());

		assertEquals(SharedCoordinatesService.InviteTargetStatus.INVALID,
			SharedCoordinatesService.selectInviteTargets("Nobody", "Alex", online).status());
		assertEquals(SharedCoordinatesService.InviteTargetStatus.INVALID,
			SharedCoordinatesService.selectInviteTargets("@", "Alex", online).status());
		assertEquals(SharedCoordinatesService.InviteTargetStatus.INVALID,
			SharedCoordinatesService.selectInviteTargets("", "Alex", online).status());
		assertEquals(SharedCoordinatesService.InviteTargetStatus.INVALID,
			SharedCoordinatesService.selectInviteTargets("@a", "Alex", List.of("Alex")).status());
	}
}
