package com.gtzc.tweakify.client.state;

import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 指令注释的参数候选翻译：选择器、选择器选项、固定枚举、槽位、计分项准则、
 * 玩家关系与物品/方块/实体/效果/附魔/属性/生物群系等资源 ID。
 * 所有显示文本均来自语言文件（{@code tweakify-mod.command_annotation.*}），
 * 资源译名查询游戏语言里的原版键；逻辑改编自参考模组「指令汉语对照」
 * （MIT，Copyright (c) 2026 Meng-Xi-Ya）。
 */
final class CommandAnnotationArgumentLabels {
	private static final String ARG = CommandAnnotationLabels.ARGUMENT_PREFIX;
	private static final Pattern RESOURCE_ID = Pattern.compile("([a-z0-9_.*-]+):([a-z0-9_./*-]+)");
	private static final Pattern SIMPLE_ID = Pattern.compile("[a-z0-9_./-]+");
	private static final Pattern TAG_ID = Pattern.compile("[a-z0-9_./:*-]+");
	private static final Pattern SELECTOR_OPTION = Pattern.compile("(?:^|\\s)@[aenprs]\\[(?:[^\\]]*,)?\\s*$");
	private static final Pattern TYPE_OPTION = Pattern.compile("(?s).*@[aenprs]\\[[^\\]]*\\btype=\\s*!?$");
	private static final Pattern PREDICATE_OPTION = Pattern.compile("(?s).*@[aenprs]\\[[^\\]]*\\bpredicate=\\s*!?$");
	private static final Pattern ADVANCEMENT_OPTION =
		Pattern.compile("(?s).*@[aenprs]\\[[^\\]]*\\badvancements=\\s*!?$");
	private static final Pattern GAMEMODE_OPTION = Pattern.compile("(?s).*@[aenprs]\\[[^\\]]*\\bgamemode=\\s*!?$");
	private static final Pattern SORT_OPTION = Pattern.compile("(?s).*@[aenprs]\\[[^\\]]*\\bsort=\\s*$");
	private static final Pattern SWIZZLE_VALUE = Pattern.compile("[xyz]{1,3}");
	private static final String[] SLOT_PREFIX_ORDER = {
		"container.", "hotbar.", "inventory.", "enderchest.", "mob.inventory.", "player.crafting.", "horse."
	};

	private CommandAnnotationArgumentLabels() {
	}

	static String translate(String value, String input, int start, Function<String, String> localizer) {
		if (value == null || value.isEmpty() || input == null || !input.startsWith("/")
			|| start < 1 || start > input.length()) {
			return null;
		}
		String prefix = input.substring(1, start);
		String stripped = prefix.strip().toLowerCase(Locale.ROOT);
		String[] words = stripped.isEmpty() ? new String[0] : stripped.split("\\s+");
		String command = words.length == 0 ? "" : stripNamespace(words[0]);
		String lower = value.toLowerCase(Locale.ROOT);
		String last = words.length == 0 ? "" : words[words.length - 1];
		boolean negated = value.startsWith("!") || prefix.endsWith("!");
		String unsigned = value.startsWith("!") ? value.substring(1) : value;

		if (value.endsWith("=") && SELECTOR_OPTION.matcher(prefix).find()) {
			String option = value.substring(0, value.length() - 1).toLowerCase(Locale.ROOT);
			return lookup(localizer, ARG + "selector_option." + option);
		}
		if (lower.length() == 2 && lower.charAt(0) == '@') {
			String selector = lookup(localizer, ARG + "selector." + lower.charAt(1));
			if (selector != null) {
				return selector;
			}
		}
		if ("gamerule".equals(command) && words.length == 1) {
			String rule = stripNamespace(lower);
			String label = lookup(localizer, CommandAnnotationLabels.GAMERULE_PREFIX + rule);
			if (label == null) {
				label = lookup(localizer, ARG + "category.gamerule");
			}
			return label;
		}
		if ("gamemode".equals(command) || "defaultgamemode".equals(command)
			|| GAMEMODE_OPTION.matcher(prefix).matches()) {
			String mode = lookup(localizer, ARG + "gamemode." + unsigned.toLowerCase(Locale.ROOT));
			if (mode != null) {
				return withNegation(mode, negated, localizer);
			}
		}
		if (SORT_OPTION.matcher(prefix).matches()) {
			String sort = lookup(localizer, ARG + "sort." + lower);
			if (sort != null) {
				return sort;
			}
		}
		String anchor = lookup(localizer, ARG + "anchor." + lower);
		if (anchor != null) {
			return anchor;
		}
		if (contains(words, "positioned") && contains(words, "over")) {
			String heightmap = lookup(localizer, ARG + "heightmap." + lower);
			if (heightmap != null) {
				return heightmap;
			}
		}
		if (contains(words, "swing")) {
			String swing = lookup(localizer, ARG + "swing." + lower);
			if (swing != null) {
				return swing;
			}
		}
		if ("place".equals(command) && contains(words, "template")) {
			String family = isRotationValue(last) ? "mirror." : "rotation.";
			String rotation = lookup(localizer, ARG + family + lower);
			if (rotation != null) {
				return rotation;
			}
		}
		if (contains(words, "setdisplay")) {
			String displaySlot = lookup(localizer, ARG + "display_slot." + lower);
			if (displaySlot != null) {
				return displaySlot;
			}
		}
		if ("scoreboard".equals(command) && words.length >= 3 && words[1].equals("objectives")
			&& words[2].equals("add")) {
			String criteria = criteriaLabel(lower, localizer);
			if (criteria != null) {
				return criteria;
			}
		}
		String slot = slotLabel(lower, localizer);
		if (slot != null) {
			return slot;
		}
		if (contains(words, "align") && SWIZZLE_VALUE.matcher(lower).matches()) {
			String swizzle = lookup(localizer, ARG + "swizzle." + lower);
			if (swizzle != null) {
				return swizzle;
			}
		}
		if (contains(words, "hex") || value.startsWith("#")) {
			String hex = lookup(localizer, ARG + "hex_color");
			if (hex != null) {
				return hex;
			}
		}
		if (contains(words, "color")) {
			String color = lookup(localizer, ARG + "team_color." + lower);
			if (color != null) {
				return color;
			}
		}
		if (lower.equals("true") || lower.equals("false")) {
			String bool = lookup(localizer, CommandAnnotationLabels.TOKEN_PREFIX + lower);
			if (bool != null) {
				return bool;
			}
		}

		String category = inferCategory(command, words, prefix);
		boolean tag = unsigned.startsWith("#");
		String rawId = tag ? unsigned.substring(1) : unsigned;
		int bracket = rawId.indexOf('[');
		if (bracket > 0) {
			rawId = rawId.substring(0, bracket);
		}
		if (rawId.isEmpty()) {
			return null;
		}
		if (tag) {
			if (!TAG_ID.matcher(rawId).matches()) {
				return null;
			}
			String label = lookup(localizer, ARG + "tag." + category);
			if (label == null) {
				label = lookup(localizer, ARG + "tag.generic");
			}
			return withNegation(label, negated, localizer);
		}
		Matcher matcher = RESOURCE_ID.matcher(rawId);
		if (matcher.matches()) {
			String label = resourceName(category, matcher.group(1), matcher.group(2), localizer);
			if (label == null) {
				label = lookup(localizer, ARG + "category." + category);
			}
			if (label == null) {
				label = lookup(localizer, ARG + "category.generic");
			}
			return withNegation(label, negated, localizer);
		}
		if (category != null && !category.equals("generic") && SIMPLE_ID.matcher(rawId).matches()) {
			String label = resourceName(category, "minecraft", rawId, localizer);
			if (label != null) {
				return withNegation(label, negated, localizer);
			}
		}
		return null;
	}

	private static String lookup(Function<String, String> localizer, String key) {
		return CommandAnnotationLabels.lookup(localizer, key);
	}

	private static String first(Function<String, String> localizer, String... keys) {
		for (String key : keys) {
			String value = lookup(localizer, key);
			if (value != null) {
				return value;
			}
		}
		return null;
	}

	private static String withNegation(String label, boolean negated, Function<String, String> localizer) {
		if (label == null || !negated) {
			return label;
		}
		String prefix = lookup(localizer, ARG + "exclude");
		return prefix == null ? label : prefix + label;
	}

	private static boolean contains(String[] words, String target) {
		for (String word : words) {
			if (word.equals(target)) {
				return true;
			}
		}
		return false;
	}

	private static String stripNamespace(String value) {
		return value.startsWith("minecraft:") ? value.substring("minecraft:".length()) : value;
	}

	private static boolean isRotationValue(String value) {
		return value.equals("none") || value.equals("clockwise_90") || value.equals("180")
			|| value.equals("counterclockwise_90");
	}

	private static String criteriaLabel(String lower, Function<String, String> localizer) {
		String direct = lookup(localizer, ARG + "criteria." + lower);
		if (direct != null) {
			return direct;
		}
		int colon = lower.indexOf(':');
		if (colon > 0) {
			String left = lower.substring(0, colon);
			int dot = left.lastIndexOf('.');
			String type = dot >= 0 ? left.substring(dot + 1) : left;
			String stat = lookup(localizer, ARG + "criteria.stat." + type);
			if (stat == null) {
				stat = lookup(localizer, ARG + "criteria.stat");
			}
			if (stat != null) {
				return stat;
			}
		}
		return lookup(localizer, ARG + "criteria.custom");
	}

	private static String slotLabel(String lower, Function<String, String> localizer) {
		if (lower.startsWith("minecraft:")) {
			String stripped = lower.substring("minecraft:".length());
			String source = lookup(localizer, ARG + "slot_source." + stripped);
			if (source != null) {
				return source;
			}
			lower = stripped;
		}
		String direct = lookup(localizer, ARG + "slot." + lower);
		if (direct != null) {
			return direct;
		}
		for (String prefix : SLOT_PREFIX_ORDER) {
			if (!lower.startsWith(prefix)) {
				continue;
			}
			String keyName = prefix.substring(0, prefix.length() - 1);
			String template = lookup(localizer, ARG + "slot." + keyName);
			if (template == null) {
				continue;
			}
			String suffix = lower.substring(prefix.length());
			return template.contains("%s") ? String.format(Locale.ROOT, template, suffix) : template;
		}
		return null;
	}

	private static String inferCategory(String command, String[] words, String prefix) {
		if (TYPE_OPTION.matcher(prefix).matches()) {
			return "entity";
		}
		if (PREDICATE_OPTION.matcher(prefix).matches()) {
			return "predicate";
		}
		if (ADVANCEMENT_OPTION.matcher(prefix).matches()) {
			return "advancement";
		}
		if (contains(words, "compute")) {
			if (contains(words, "float")) {
				return "float_provider";
			}
			if (contains(words, "integer")) {
				return "int_provider";
			}
		}
		String last = words.length == 0 ? "" : words[words.length - 1];
		return switch (command) {
			case "summon" -> "entity";
			case "effect" -> "effect";
			case "enchant" -> "enchantment";
			case "attribute" -> "attribute";
			case "particle" -> "particle";
			case "playsound", "stopsound" -> "sound";
			case "damage" -> "damage_type";
			case "give", "clear" -> "item";
			case "fill", "setblock" -> "block";
			case "fillbiome" -> "biome";
			case "locate" -> contains(words, "biome") ? "biome" : contains(words, "poi") ? "poi" : "structure";
			case "place" -> {
				if (contains(words, "feature")) {
					yield "feature";
				}
				if (contains(words, "template")) {
					yield "template";
				}
				if (contains(words, "jigsaw")) {
					yield "pool";
				}
				yield "structure";
			}
			case "recipe" -> "recipe";
			case "advancement" -> "advancement";
			case "dialog" -> "dialog";
			case "function", "schedule" -> "function";
			case "time" -> contains(words, "of") && !contains(words, "query") ? "clock" : "timeline";
			case "loot" -> {
				if (last.equals("fish") || last.equals("loot")) {
					yield "loot_table";
				}
				if (contains(words, "fish") || contains(words, "mine")) {
					yield "item";
				}
				yield "loot_table";
			}
			case "item" -> {
				if (contains(words, "with")) {
					yield "item";
				}
				if (contains(words, "modify") || contains(words, "from")) {
					yield "item_modifier";
				}
				yield "item";
			}
			case "test" -> "test";
			case "clone" -> {
				if (contains(words, "filtered")) {
					yield "block";
				}
				if (last.equals("from") || last.equals("to")) {
					yield "dimension";
				}
				yield "generic";
			}
			case "execute" -> {
				if (last.equals("in")) {
					yield "dimension";
				}
				if (contains(words, "predicate")) {
					yield "predicate";
				}
				if (contains(words, "items")) {
					yield "item";
				}
				if (contains(words, "biome")) {
					yield "biome";
				}
				if (contains(words, "dimension")) {
					yield "dimension";
				}
				if (contains(words, "block") || contains(words, "blocks")) {
					yield "block";
				}
				if (contains(words, "summon")) {
					yield "entity";
				}
				if (contains(words, "function")) {
					yield "function";
				}
				if (contains(words, "storage")) {
					yield "storage";
				}
				if (contains(words, "stopwatch")) {
					yield "stopwatch";
				}
				yield "generic";
			}
			case "data" -> contains(words, "storage") ? "storage" : "generic";
			default -> "generic";
		};
	}

	private static String resourceName(String category, String namespace, String path,
			Function<String, String> localizer) {
		String dotted = path.replace('/', '.');
		String effective = category == null ? "generic" : category;
		return switch (effective) {
			case "item" -> first(localizer,
				"item." + namespace + "." + dotted,
				"block." + namespace + "." + dotted);
			case "block" -> first(localizer,
				"block." + namespace + "." + dotted,
				"item." + namespace + "." + dotted);
			case "entity" -> lookup(localizer, "entity." + namespace + "." + dotted);
			case "effect" -> lookup(localizer, "effect." + namespace + "." + dotted);
			case "enchantment" -> lookup(localizer, "enchantment." + namespace + "." + dotted);
			case "attribute" -> first(localizer,
				"attribute.name." + namespace + "." + dotted,
				"attribute.name." + dotted,
				"attribute.name." + namespace + ".generic." + dotted,
				"attribute.name.generic." + dotted);
			case "biome" -> lookup(localizer, "biome." + namespace + "." + dotted);
			case "particle" -> lookup(localizer, "particle." + namespace + "." + dotted);
			case "sound" -> first(localizer,
				"subtitles." + dotted,
				"subtitles." + namespace + "." + dotted,
				"sound." + namespace + "." + dotted);
			case "advancement" -> first(localizer,
				"advancements." + dotted + ".title",
				"advancements." + namespace + "." + dotted + ".title");
			case "dimension" -> first(localizer,
				ARG + "dimension." + dotted,
				ARG + "dimension." + namespace + "." + dotted);
			case "generic" -> first(localizer,
				"item." + namespace + "." + dotted,
				"block." + namespace + "." + dotted,
				"entity." + namespace + "." + dotted,
				"effect." + namespace + "." + dotted);
			default -> first(localizer,
				effective + "." + namespace + "." + dotted,
				ARG + "resource." + effective + "." + path);
		};
	}
}
