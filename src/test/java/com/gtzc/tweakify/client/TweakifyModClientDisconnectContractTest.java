package com.gtzc.tweakify.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 客户端断线清理的源码接线契约。
 *
 * <p>Fabric 的 DISCONNECT 事件在断网时可能由 Netty 线程在 channelInactive 中触发，
 * 且客户端主动断开时 Minecraft.disconnect 的 dropAllTasks 会清空入队的清理任务。
 * 这里锁住：回调只通过调度器登记清理、清理调用顺序与旧实现一致且不重复、
 * 以及 tick / JOIN / CLIENT_STOPPING 都存在排空兜底。
 */
class TweakifyModClientDisconnectContractTest {
	private static final Path CLIENT_SOURCE = Path.of(
		"src/client/java/com/gtzc/tweakify/client/TweakifyModClient.java");
	private static final String[] CLEANUP_CALLS = {
		"BetterScreenshotManager.cancelHighResolution(client)",
		"ChatInputMemoryState.endSession()",
		"ScreenshotChatCards.clear()",
		"EnchantmentTooltipDescriptions.clearCache()",
		"ConsumableOptimization.reset()",
		"ChiseledBookshelfVisualizer.clear()",
		"ItemFavoriteService.reset()",
		"JadeTabListCompat.reset()"
	};
	private static final String[] CLEANUP_TYPES = {
		"BetterScreenshotManager",
		"ChatInputMemoryState",
		"ScreenshotChatCards",
		"EnchantmentTooltipDescriptions",
		"ConsumableOptimization",
		"ChiseledBookshelfVisualizer",
		"ItemFavoriteService",
		"JadeTabListCompat",
		"resetDisconnectedSession"
	};

	@Test
	void disconnectCallbackOnlyRegistersScheduledCleanup() throws IOException {
		String code = stripComments(Files.readString(CLIENT_SOURCE));
		String marker = "ClientPlayConnectionEvents.DISCONNECT.register(";
		assertEquals(1, countOccurrences(code, marker), "DISCONNECT 回调应当只有一个注册入口");
		String statement = registrationStatementAfter(code, marker);
		assertTrue(statement.contains("DISCONNECT_CLEANUP.request("),
			"DISCONNECT 回调必须通过调度器登记清理");
		assertTrue(statement.contains("client.isSameThread()"),
			"调度器必须判断当前是否客户端线程");
		assertTrue(statement.contains("client.execute(DISCONNECT_CLEANUP::runPending)"),
			"非客户端线程必须通过 client.execute 尽早排空待清理任务");
		for (String type : CLEANUP_TYPES) {
			assertFalse(statement.contains(type), "DISCONNECT 回调不能直接调用清理逻辑: " + type);
		}
	}

	@Test
	void cleanupMethodCallsAllStepsOnceInOriginalOrder() throws IOException {
		String code = stripComments(Files.readString(CLIENT_SOURCE));
		String cleanup = methodBody(code, "resetDisconnectedSession");
		int previous = -1;
		for (String call : CLEANUP_CALLS) {
			int index = cleanup.indexOf(call);
			assertTrue(index >= 0, "缺少断线清理调用: " + call);
			assertTrue(index > previous, "清理调用顺序改变: " + call);
			assertEquals(index, cleanup.lastIndexOf(call), "清理调用不应重复: " + call);
			previous = index;
		}
	}

	@Test
	void pendingCleanupIsDrainedBeforeOtherWorkOnJoinTickAndStopping() throws IOException {
		String code = stripComments(Files.readString(CLIENT_SOURCE));
		String join = blockAfter(code, "ClientPlayConnectionEvents.JOIN.register(");
		assertBefore(join, "DISCONNECT_CLEANUP.runPending();",
			"ChatInputMemoryState.beginSession()", "JOIN 必须先排空再开始新会话");

		String tick = blockAfter(code, "ClientTickEvents.END_CLIENT_TICK.register(");
		assertBefore(tick, "DISCONNECT_CLEANUP.runPending();",
			"BetterScreenshotManager.tick(client)", "END_CLIENT_TICK 必须先排空再驱动状态机");

		String stopping = blockAfter(code, "ClientLifecycleEvents.CLIENT_STOPPING.register(");
		assertBefore(stopping, "DISCONNECT_CLEANUP.runPending()",
			"resetDisconnectedSession(client)", "CLIENT_STOPPING 必须先排空再同步兜底");
		assertTrue(stopping.contains("resetDisconnectedSession(client)"),
			"CLIENT_STOPPING 必须在无遗留请求时同步补一次会话清理");
		assertBefore(stopping, "resetDisconnectedSession(client)",
			"ScrollMemory.flushOnShutdownAsync()", "会话清理必须先于写盘提交");
	}

	private static void assertBefore(String block, String first, String second, String message) {
		int firstIndex = block.indexOf(first);
		int secondIndex = block.indexOf(second);
		assertTrue(firstIndex >= 0, message + "（未找到 " + first + "）");
		assertTrue(secondIndex >= 0, message + "（未找到 " + second + "）");
		assertTrue(firstIndex < secondIndex, message);
	}

	private static int countOccurrences(String source, String needle) {
		int count = 0;
		int from = 0;
		while ((from = source.indexOf(needle, from)) >= 0) {
			count++;
			from += needle.length();
		}
		return count;
	}

	// 取整个注册调用（括号配对到分号），兼容表达式 lambda 与块 lambda。
	private static String registrationStatementAfter(String code, String marker) {
		int start = code.indexOf(marker);
		assertTrue(start >= 0, "未找到注册入口: " + marker);
		int open = start + marker.length() - 1;
		assertEquals('(', code.charAt(open), "注册标记应以左括号结尾: " + marker);
		int close = matchingDelimiter(code, open, '(', ')');
		int end = code.indexOf(';', close);
		assertTrue(end > close, "注册语句缺少分号: " + marker);
		return code.substring(start, end + 1);
	}

	// 取 marker 所在块 lambda（-> 之后的花括号配对）的完整内容。
	private static String blockAfter(String code, String marker) {
		int start = code.indexOf(marker);
		assertTrue(start >= 0, "未找到注册入口: " + marker);
		int arrow = code.indexOf("->", start);
		assertTrue(arrow > start, "未找到块 lambda: " + marker);
		int open = code.indexOf('{', arrow);
		assertTrue(open > arrow, "未找到回调块: " + marker);
		return balancedBlock(code, open);
	}

	private static String methodBody(String code, String methodName) {
		int signature = code.indexOf("void " + methodName + "(");
		assertTrue(signature >= 0, "未找到方法 " + methodName);
		int open = code.indexOf('{', signature);
		assertTrue(open > signature, "未找到方法体 " + methodName);
		return balancedBlock(code, open);
	}

	private static String balancedBlock(String code, int open) {
		int close = matchingDelimiter(code, open, '{', '}');
		return code.substring(open + 1, close);
	}

	private static int matchingDelimiter(String code, int open, char opening, char closing) {
		int depth = 0;
		char quote = 0;
		for (int i = open; i < code.length(); i++) {
			char c = code.charAt(i);
			if (quote != 0) {
				if (c == '\\') {
					i++;
				} else if (c == quote) {
					quote = 0;
				}
				continue;
			}
			if (c == '"' || c == '\'') {
				quote = c;
			} else if (c == opening) {
				depth++;
			} else if (c == closing) {
				depth--;
				if (depth == 0) {
					return i;
				}
			}
		}
		throw new AssertionError("定界符未闭合: " + opening);
	}

	// 剥离注释，同时保留字符串/字符字面量，避免注释关键字假通过或字面量被误删。
	private static String stripComments(String source) {
		StringBuilder out = new StringBuilder(source.length());
		boolean lineComment = false;
		boolean blockComment = false;
		char quote = 0;
		for (int i = 0; i < source.length(); i++) {
			char c = source.charAt(i);
			if (lineComment) {
				if (c == '\n') {
					lineComment = false;
					out.append(c);
				}
				continue;
			}
			if (blockComment) {
				if (c == '*' && i + 1 < source.length() && source.charAt(i + 1) == '/') {
					blockComment = false;
					i++;
				}
				continue;
			}
			if (quote != 0) {
				out.append(c);
				if (c == '\\' && i + 1 < source.length()) {
					out.append(source.charAt(++i));
				} else if (c == quote) {
					quote = 0;
				}
				continue;
			}
			if (c == '/' && i + 1 < source.length()) {
				char next = source.charAt(i + 1);
				if (next == '/') {
					lineComment = true;
					i++;
					continue;
				}
				if (next == '*') {
					blockComment = true;
					i++;
					continue;
				}
			}
			if (c == '"' || c == '\'') {
				quote = c;
			}
			out.append(c);
		}
		return out.toString();
	}
}
