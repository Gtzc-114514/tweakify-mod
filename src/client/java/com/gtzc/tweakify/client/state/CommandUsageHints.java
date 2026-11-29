package com.gtzc.tweakify.client.state;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 命令补全用法提示：把补全建议解析到客户端命令树的字面量节点，
 * 再用 Brigadier 的 smart usage 给出该指令剩余参数的用法（不含指令名）。
 *
 * <p>只对指令/子指令名建议生效；参数建议（物品 ID、玩家名等）不显示。
 * 结果按命令树实例缓存，重连或命令树更新（实例替换）后自动失效。
 */
public final class CommandUsageHints {
	// 命令树实例 → (补全文本 → 用法)；命令树更新时实例替换，旧缓存随之释放。
	private static final Map<CommandDispatcher<ClientSuggestionProvider>, Map<String, String>> CACHE =
		new WeakHashMap<>();

	private CommandUsageHints() {
	}

	// 当前补全建议的用法；没有可用提示时返回 null。
	// fullCommand 是建议套用到输入框后的完整命令（含前导 /）。
	public static String hintFor(String fullCommand, boolean includeSubcommands) {
		if (fullCommand == null) {
			return null;
		}
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) {
			return null;
		}
		CommandDispatcher<ClientSuggestionProvider> dispatcher = connection.getCommands();
		if (dispatcher == null) {
			return null;
		}
		String key = (includeSubcommands ? "1|" : "0|") + fullCommand;
		Map<String, String> perTree = CACHE.computeIfAbsent(dispatcher, ignored -> new HashMap<>());
		if (perTree.containsKey(key)) {
			return perTree.get(key);
		}
		String usage = resolve(dispatcher, connection.getSuggestionsProvider(), fullCommand, includeSubcommands);
		// 未命中（参数建议、未知命令）不落表：这类文本随输入无限变化，只缓存命中项。
		if (usage != null) {
			perTree.put(key, usage);
		}
		return usage;
	}

	// 纯解析：完整命令去掉前导 / 后，从根节点按空格找到字面量节点，再取该节点的 smart usage。
	// 泛型保持开放，便于单元测试用普通对象作为命令源。
	static <S> String resolve(CommandDispatcher<S> dispatcher, S source, String fullCommand,
			boolean includeSubcommands) {
		String text = fullCommand == null ? "" : fullCommand.trim();
		if (text.startsWith("/")) {
			text = text.substring(1);
		}
		if (text.isEmpty()) {
			return null;
		}
		CommandNode<S> node = dispatcher.getRoot();
		for (String part : text.split(" ")) {
			if (part.isEmpty()) {
				return null;
			}
			CommandNode<S> child = node.getChild(part);
			// 只有字面量节点算“指令/子指令名”；参数节点的建议（物品 ID 等）不显示用法。
			if (!(child instanceof LiteralCommandNode)) {
				return null;
			}
			node = child;
		}
		// 子指令提示可以关闭：只保留一级指令。
		if (!includeSubcommands && dispatcher.getPath(node).size() > 1) {
			return null;
		}
		try {
			for (Map.Entry<CommandNode<S>, String> entry : dispatcher.getSmartUsage(node, source).entrySet()) {
				String line = firstLine(entry.getValue());
				// 纯字面量分支（如 weather 的 clear）：右侧会和左侧建议重复，不显示。
				if (line.isEmpty() || line.equals(entry.getKey().getName())) {
					continue;
				}
				return line;
			}
		} catch (RuntimeException exception) {
			// 第三方命令树的 requirement 可能抛异常：当作没有提示。
			return null;
		}
		return null;
	}

	// smart usage 可能用换行分隔多条路径，取第一条非空行。
	static String firstLine(String usage) {
		if (usage == null) {
			return "";
		}
		int newline = usage.indexOf('\n');
		return (newline >= 0 ? usage.substring(0, newline) : usage).trim();
	}
}
