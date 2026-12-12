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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 客户端注册表索引：按注册表类型惰性构建并缓存 ID、译名与图标，
 * 配置界面渲染时只查缓存，不在列表构建或渲染时遍历注册表。
 *
 * <p>物品/实体列表行只需要对应类型的索引：打开配置界面不会顺带构建方块与流体索引，
 * 只有选择器需要跨类展示时才调用 {@link #entries()} 合并全部类型。
 * 切换语言包后译名会变化，所有索引按 {@link Language} 实例自动失效重建。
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
	private static final Map<Kind, List<Entry>> KIND_ENTRIES = new EnumMap<>(Kind.class);
	private static final Map<Kind, Map<String, List<Entry>>> KIND_BY_ID = new EnumMap<>(Kind.class);
	private static List<Entry> allEntries;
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
		KIND_ENTRIES.clear();
		KIND_BY_ID.clear();
		allEntries = null;
		PREVIEWS.clear();
	}

	// 语言实例变化时整体失效；单次调用只做一次引用比较。
	private static void ensureLanguage() {
		if (language != Language.getInstance()) {
			invalidate();
			language = Language.getInstance();
		}
	}

	private static List<Entry> entriesOf(Kind kind) {
		ensureLanguage();
		List<Entry> cached = KIND_ENTRIES.get(kind);
		if (cached != null) {
			return cached;
		}
		List<Entry> built = build(kind);
		Map<String, List<Entry>> byId = new HashMap<>();
		for (Entry entry : built) {
			byId.computeIfAbsent(entry.id(), key -> new ArrayList<>()).add(entry);
		}
		KIND_ENTRIES.put(kind, built);
		KIND_BY_ID.put(kind, byId);
		return built;
	}

	private static List<Entry> build(Kind kind) {
		List<Entry> result = new ArrayList<>();
		switch (kind) {
			case ITEM -> {
				for (Item item : BuiltInRegistries.ITEM) {
					Identifier id = BuiltInRegistries.ITEM.getKey(item);
					if (id == null || item == Items.AIR) {
						continue;
					}
					result.add(entry(Kind.ITEM, id, translatedName(item.getDescriptionId(), id), item));
				}
			}
			case BLOCK -> {
				for (var block : BuiltInRegistries.BLOCK) {
					Identifier id = BuiltInRegistries.BLOCK.getKey(block);
					if (id == null) {
						continue;
					}
					Item icon = block.asItem() == Items.AIR ? Items.BARRIER : block.asItem();
					result.add(entry(Kind.BLOCK, id, block.getName().getString(), icon));
				}
			}
			case ENTITY -> {
				for (var type : BuiltInRegistries.ENTITY_TYPE) {
					Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
					if (id == null) {
						continue;
					}
					result.add(entry(Kind.ENTITY, id, translated("entity", id), entityIcon(id)));
				}
			}
			case FLUID -> {
				for (var fluid : BuiltInRegistries.FLUID) {
					Identifier id = BuiltInRegistries.FLUID.getKey(fluid);
					if (id == null) {
						continue;
					}
					Item bucket = iconFor(id.withPath(id.getPath().replaceFirst("^flowing_", "") + "_bucket"));
					result.add(entry(Kind.FLUID, id, translated("fluid", id),
						bucket == null ? Items.BUCKET : bucket));
				}
			}
		}
		result.sort(Comparator.comparing(Entry::id));
		return List.copyOf(result);
	}

	// 全部条目（四类合并）：只供选择器跨类展示使用。
	public static List<Entry> entries() {
		ensureLanguage();
		if (allEntries != null) {
			return allEntries;
		}
		List<Entry> merged = new ArrayList<>();
		for (Kind kind : Kind.values()) {
			merged.addAll(entriesOf(kind));
		}
		merged.sort(Comparator.comparing(Entry::kind).thenComparing(Entry::id));
		allEntries = List.copyOf(merged);
		return allEntries;
	}

	private static Map<String, List<Entry>> byIdOf(Kind kind) {
		entriesOf(kind);
		return KIND_BY_ID.getOrDefault(kind, Map.of());
	}

	// 按完整 ID 在指定类型中查找（用于行内图标）。
	// 类型按枚举顺序遍历，保持与全量索引相同的优先级（物品 > 方块 > 实体 > 流体）。
	public static Entry first(String id, Set<Kind> kinds) {
		Identifier parsed = Identifier.tryParse(id == null ? "" : id.trim());
		if (parsed == null) {
			return null;
		}
		String key = parsed.toString();
		for (Kind kind : Kind.values()) {
			if (!kinds.contains(kind)) {
				continue;
			}
			List<Entry> candidates = byIdOf(kind).get(key);
			if (candidates != null && !candidates.isEmpty()) {
				return candidates.get(0);
			}
		}
		return null;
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
		// 没有刷怪蛋的生物（鱼、美西螈等）优先用生物桶，避免退化成名称标签。
		Item bucket = iconFor(id.withPath(id.getPath() + "_bucket"));
		if (bucket != null) {
			return bucket;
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

	// 搜索：@命名空间 只匹配命名空间前缀；否则按 ID/路径/译名精确、前缀、包含、拼音分级排序。
	public static List<Entry> search(Set<Kind> kinds, String text, Predicate<Entry> allowed) {
		String query = lower(text == null ? "" : text.trim());
		record Ranked(Entry entry, int rank) {
		}
		List<Ranked> matches = new ArrayList<>();
		for (Kind kind : kinds) {
			for (Entry entry : entriesOf(kind)) {
				if (!allowed.test(entry)) {
					continue;
				}
				int rank = rank(entry, query);
				if (rank >= 0) {
					matches.add(new Ranked(entry, rank));
				}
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
