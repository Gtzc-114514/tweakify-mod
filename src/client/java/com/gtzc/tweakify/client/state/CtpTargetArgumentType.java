package com.gtzc.tweakify.client.state;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import java.util.Collection;
import java.util.List;

/**
 * {@code /ctp} 的目标参数：在 Brigadier 单词参数基础上允许前导 {@code @}，
 * 使 {@code /ctp @a}、{@code /ctp @s}、{@code /ctp @玩家名} 与无 {@code @} 的玩家名都能被命令解析器接受。
 */
final class CtpTargetArgumentType implements ArgumentType<String> {
	static final CtpTargetArgumentType INSTANCE = new CtpTargetArgumentType();

	private CtpTargetArgumentType() {
	}

	@Override
	public String parse(StringReader reader) throws CommandSyntaxException {
		int start = reader.getCursor();
		while (reader.canRead() && isAllowed(reader.peek())) {
			reader.skip();
		}
		return reader.getString().substring(start, reader.getCursor());
	}

	private static boolean isAllowed(char value) {
		return value == '@'
			|| value >= '0' && value <= '9'
			|| value >= 'A' && value <= 'Z'
			|| value >= 'a' && value <= 'z'
			|| value == '_' || value == '-' || value == '.';
	}

	@Override
	public Collection<String> getExamples() {
		return List.of("@a", "@s", "Steve");
	}
}
