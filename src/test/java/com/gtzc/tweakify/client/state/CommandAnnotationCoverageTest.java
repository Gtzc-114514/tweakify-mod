package com.gtzc.tweakify.client.state;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.flag.FeatureFlags;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 全量覆盖回归：遍历原版 26.3 指令树的全部字面量补全候选（含所有子指令、gamerule 与
 * 参数后的后续字面量），要求每个候选都能从中文语言文件解析出注释。
 */
class CommandAnnotationCoverageTest {

	@Test
	void everyVanillaLiteralSuggestionHasAnnotation() {
		Map<String, String> zh = loadChineseLanguage();
		assertTrue(zh.containsKey("tweakify-mod.command_annotation.path.@/gamemode"),
			"chinese language file must contain command annotation labels");

		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		HolderLookup.Provider lookup = VanillaRegistries.createWorldLookup();
		CommandBuildContext context = CommandBuildContext.simple(lookup, FeatureFlags.VANILLA_SET);
		Commands commands = new Commands(Commands.CommandSelection.ALL, context);
		CommandDispatcher<CommandSourceStack> dispatcher = commands.getDispatcher();

		List<String[]> literals = new ArrayList<>();
		collect(dispatcher.getRoot(), "", literals);
		assertTrue(literals.size() > 1000, "expected the full vanilla command tree, got " + literals.size());

		List<String> missing = new ArrayList<>();
		for (String[] entry : literals) {
			String input = "/" + entry[0];
			String token = entry[1];
			int start = Math.max(1, input.lastIndexOf(' ') + 1);
			String label = CommandAnnotationLabels.translation(token, start, input, Map.of(), zh::get);
			if (label == null || label.isBlank()) {
				missing.add(entry[0]);
			}
		}
		assertTrue(missing.isEmpty(), "missing annotations for " + missing.size() + " literal suggestions: "
			+ missing.subList(0, Math.min(15, missing.size())));
	}

	private static Map<String, String> loadChineseLanguage() {
		String path = "/assets/tweakify-mod/lang/zh_cn.json";
		try (InputStream stream = CommandAnnotationCoverageTest.class.getResourceAsStream(path)) {
			assertTrue(stream != null, "missing resource " + path);
			JsonObject json = JsonParser.parseReader(
				new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
			Map<String, String> values = new HashMap<>();
			for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
				if (entry.getValue().isJsonPrimitive()) {
					values.put(entry.getKey(), entry.getValue().getAsString());
				}
			}
			return values;
		} catch (Exception exception) {
			throw new AssertionError("cannot load " + path, exception);
		}
	}

	private static void collect(CommandNode<CommandSourceStack> node, String inputPrefix, List<String[]> literals) {
		for (CommandNode<CommandSourceStack> child : node.getChildren()) {
			String token = child.getName();
			if (child instanceof LiteralCommandNode<CommandSourceStack>) {
				String input = inputPrefix + token;
				literals.add(new String[] {input, token});
				collect(child, input + " ", literals);
			} else if (child instanceof ArgumentCommandNode<CommandSourceStack, ?> argument) {
				collect(child, inputPrefix + placeholderFor(argument) + " ", literals);
			}
		}
	}

	private static String placeholderFor(ArgumentCommandNode<CommandSourceStack, ?> argument) {
		String name = argument.getName().toLowerCase();
		if (name.equals("target") || name.equals("targets") || name.equals("player") || name.equals("players")) {
			return "@s";
		}
		if (name.equals("slot")) {
			return "weapon.mainhand";
		}
		if (name.equals("block") || name.equals("item") || name.equals("entity")) {
			return "minecraft:stone";
		}
		if (name.equals("pos") || name.equals("position") || name.equals("location")) {
			return "0 0 0";
		}
		return "x";
	}
}
