package com.gtzc.tweakify.client.ui.picker;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 客户端注册表索引：把物品、方块、实体、流体的 ID、译名与图标缓存在客户端线程，
 * 配置界面渲染时只查缓存，不在列表构建或渲染时遍历注册表。
 *
 * <p>切换语言包后译名会变化，索引按 {@link Language} 实例自动失效重建。
 */
public final class RegistryIndex {
	// 选择器支持的四类注册表条目。
	public enum Kind {
		ITEM,
		BLOCK,
		ENTITY,
		FLUID
	}

	public record Entry(Kind kind, String id, String name, String searchName, Item iconItem) {
		public ItemStack icon() {
			return previewStack(this.iconItem);
		}
	}

	// 图标栈缓存：26.3 可能在服务端绑定内置物品组件前就打开配置界面，
	// 此时必须用直连 Holder 补上物品模型与名称，否则图标不渲染。
	private record Preview(ItemStack stack, boolean componentsBound) {
	}

	private static final Map<Item, Preview> PREVIEWS = new IdentityHashMap<>();
	private static List<Entry> entries;
	private static Map<String, List<Entry>> byId;
	private static Language language;

	private RegistryIndex() {
	}

	private static String lower(String value) {
		return value.toLowerCase(Locale.ROOT);
	}

	private static Entry entry(Kind kind, Identifier id, String name, Item icon) {
		return new Entry(kind, id.toString(), name, lower(name), icon);
	}

	// 资源包/语言切换后重建：译名与预览图标都依赖当前语言状态。
	public static void invalidate() {
		entries = null;
		byId = null;
		PREVIEWS.clear();
	}

	public static List<Entry> entries() {
		if (entries != null && language == Language.getInstance()) {
			return entries;
		}
		language = Language.getInstance();
		List<Entry> result = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (id == null || item == Items.AIR) {
				continue;
			}
			result.add(entry(Kind.ITEM, id, translatedName(item.getDescriptionId(), id), item));
		}
		for (var block : BuiltInRegistries.BLOCK) {
			Identifier id = BuiltInRegistries.BLOCK.getKey(block);
			if (id == null) {
				continue;
			}
			Item icon = block.asItem() == Items.AIR ? Items.BARRIER : block.asItem();
			result.add(entry(Kind.BLOCK, id, block.getName().getString(), icon));
		}
		for (var type : BuiltInRegistries.ENTITY_TYPE) {
			Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
			if (id == null) {
				continue;
			}
			result.add(entry(Kind.ENTITY, id, translated("entity", id), entityIcon(id)));
		}
		for (var fluid : BuiltInRegistries.FLUID) {
			Identifier id = BuiltInRegistries.FLUID.getKey(fluid);
			if (id == null) {
				continue;
			}
			Item bucket = iconFor(id.withPath(id.getPath().replaceFirst("^flowing_", "") + "_bucket"));
			result.add(entry(Kind.FLUID, id, translated("fluid", id), bucket == null ? Items.BUCKET : bucket));
		}
		result.sort(Comparator.comparing(Entry::kind).thenComparing(Entry::id));
		Map<String, List<Entry>> map = new HashMap<>();
		for (Entry entry : result) {
			map.computeIfAbsent(entry.id(), key -> new ArrayList<>()).add(entry);
		}
		byId = map;
		entries = List.copyOf(result);
		return entries;
	}

	private static String translated(String prefix, Identifier id) {
		return translatedName(prefix + "." + id.getNamespace() + "." + id.getPath().replace('/', '.'), id);
	}

	private static String translatedName(String key, Identifier id) {
		return Language.getInstance().getOrDefault(key, id.getPath());
	}

	private static Item iconFor(Identifier id) {
		return BuiltInRegistries.ITEM.getOptional(id).orElse(null);
	}

	private static Item entityIcon(Identifier id) {
		Item egg = iconFor(id.withPath(id.getPath() + "_spawn_egg"));
		if (egg != null) {
			return egg;
		}
		Item same = iconFor(id);
		if (same != null) {
			return same;
		}
		return switch (id.toString()) {
			case "minecraft:player" -> Items.PLAYER_HEAD;
			case "minecraft:item" -> Items.DIAMOND;
			case "minecraft:experience_orb" -> Items.EXPERIENCE_BOTTLE;
			default -> Items.NAME_TAG;
		};
	}

	private static ItemStack previewStack(Item item) {
		Holder<Item> holder = BuiltInRegistries.ITEM.wrapAsHolder(item);
		boolean bound = holder.areComponentsBound();
		Preview previous = PREVIEWS.get(item);
		if (previous != null && previous.componentsBound() == bound) {
			return previous.stack();
		}
		Holder<Item> iconHolder = bound ? holder : Holder.direct(item, DataComponentMap.builder()
			.set(DataComponents.ITEM_MODEL, BuiltInRegistries.ITEM.getKey(item))
			.set(DataComponents.ITEM_NAME, Component.translatable(item.getDescriptionId()))
			.build());
		ItemStack stack = new ItemStack(iconHolder);
		PREVIEWS.put(item, new Preview(stack, bound));
		return stack;
	}

	// 按完整 ID 精确查找（用于行走行内图标与选择结果回填）。
	public static List<Entry> lookup(String text) {
		entries();
		Identifier id = Identifier.tryParse(text == null ? "" : text.trim());
		return id == null ? List.of() : byId.getOrDefault(id.toString(), List.of());
	}

	public static Entry first(String id, Set<Kind> kinds) {
		return lookup(id).stream().filter(entry -> kinds.contains(entry.kind())).findFirst().orElse(null);
	}

	// 搜索：@命名空间 只匹配命名空间前缀；否则按 ID/路径/译名精确、前缀、包含、拼音分级排序。
	public static List<Entry> search(Set<Kind> kinds, String text, Predicate<Entry> allowed) {
		String query = lower(text == null ? "" : text.trim());
		record Ranked(Entry entry, int rank) {
		}
		List<Ranked> matches = new ArrayList<>();
		for (Entry entry : entries()) {
			if (!kinds.contains(entry.kind()) || !allowed.test(entry)) {
				continue;
			}
			int rank = rank(entry, query);
			if (rank >= 0) {
				matches.add(new Ranked(entry, rank));
			}
		}
		matches.sort(Comparator.comparing((Ranked ranked) -> ranked.entry().kind())
			.thenComparingInt(Ranked::rank)
			.thenComparing(ranked -> ranked.entry().id()));
		return matches.stream().map(Ranked::entry).toList();
	}

	static int rank(Entry entry, String query) {
		if (query.isEmpty()) {
			return 0;
		}
		if (query.startsWith("@")) {
			String namespace = query.substring(1);
			return entry.id().substring(0, entry.id().indexOf(':')).startsWith(namespace) ? 0 : -1;
		}
		String path = entry.id().substring(entry.id().indexOf(':') + 1);
		if (entry.id().equals(query) || path.equals(query) || entry.searchName().equals(query)) {
			return 0;
		}
		if (entry.id().startsWith(query) || path.startsWith(query) || entry.searchName().startsWith(query)) {
			return 1;
		}
		if (entry.id().contains(query) || entry.searchName().contains(query)) {
			return 2;
		}
		if (PinyinCompat.contains(entry.name(), query)) {
			return 3;
		}
		return -1;
	}
}
