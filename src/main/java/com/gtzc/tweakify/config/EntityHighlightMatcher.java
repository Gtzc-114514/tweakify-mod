package com.gtzc.tweakify.config;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 实体高亮选择器：把预设列表编译成可重复查询的匹配器。
 *
 * <p>列表项支持三种写法：
 * <ul>
 *   <li>{@code minecraft:zombie}：精确实体 ID，省略命名空间时补 {@code minecraft:}；</li>
 *   <li>{@code modid:*}：命名空间通配，{@code *} 单独使用时匹配全部实体；</li>
 *   <li>{@code #minecraft:skeletons}：实体类型标签，跟随数据包更新。</li>
 * </ul>
 *
 * <p>匹配器在配置写入后整体重建（写时复制），渲染线程只读不可变集合，
 * 因此热路径不再逐帧解析字符串或分配临时集合。
 */
public final class EntityHighlightMatcher {
	public static final EntityHighlightMatcher EMPTY =
		new EntityHighlightMatcher(false, Set.of(), Set.of(), List.of());

	private static final String TAG_PREFIX = "#";
	private static final String WILDCARD_SUFFIX = ":*";
	private static final String MATCH_ALL = "*";

	private final boolean matchAll;
	private final Set<String> entityIds;
	private final Set<String> namespaces;
	private final List<TagKey<EntityType<?>>> tags;

	private EntityHighlightMatcher(boolean matchAll, Set<String> entityIds,
								   Set<String> namespaces, List<TagKey<EntityType<?>>> tags) {
		this.matchAll = matchAll;
		this.entityIds = entityIds;
		this.namespaces = namespaces;
		this.tags = tags;
	}

	// 由已清洗的列表构建：非法项与空项在这里再丢弃一次，手工改字段也不会让匹配器崩溃。
	public static EntityHighlightMatcher of(List<String> selectors) {
		if (selectors == null || selectors.isEmpty()) {
			return EMPTY;
		}
		boolean matchAll = false;
		Set<String> ids = new LinkedHashSet<>();
		Set<String> namespaces = new LinkedHashSet<>();
		Set<TagKey<EntityType<?>>> tags = new LinkedHashSet<>();
		for (String raw : selectors) {
			String selector = normalizeSelector(raw);
			if (selector == null) {
				continue;
			}
			if (MATCH_ALL.equals(selector)) {
				matchAll = true;
			} else if (selector.startsWith(TAG_PREFIX)) {
				Identifier tagId = Identifier.tryParse(selector.substring(TAG_PREFIX.length()));
				if (tagId != null) {
					tags.add(TagKey.create(Registries.ENTITY_TYPE, tagId));
				}
			} else if (selector.endsWith(WILDCARD_SUFFIX)) {
				namespaces.add(selector.substring(0, selector.length() - WILDCARD_SUFFIX.length()));
			} else {
				ids.add(selector);
			}
		}
		if (matchAll) {
			return new EntityHighlightMatcher(true, Set.of(), Set.of(), List.of());
		}
		if (ids.isEmpty() && namespaces.isEmpty() && tags.isEmpty()) {
			return EMPTY;
		}
		return new EntityHighlightMatcher(false, Set.copyOf(ids), Set.copyOf(namespaces), List.copyOf(tags));
	}

	// 清洗整个选择器列表：补全命名空间、去重、丢弃非法项，保持用户输入顺序。
	public static List<String> sanitizeSelectors(List<String> selectors) {
		if (selectors == null) {
			return new ArrayList<>();
		}
		Set<String> unique = new LinkedHashSet<>();
		for (String raw : selectors) {
			String normalized = normalizeSelector(raw);
			if (normalized == null) {
				continue;
			}
			unique.add(normalized);
		}
		return new ArrayList<>(unique);
	}

	// 单个选择器规范化；非法返回 null。标签与通配符保留写法，精确 ID 补默认命名空间。
	public static String normalizeSelector(String raw) {
		if (raw == null) {
			return null;
		}
		String value = raw.trim();
		if (value.isEmpty()) {
			return null;
		}
		if (MATCH_ALL.equals(value)) {
			return MATCH_ALL;
		}
		if (value.startsWith(TAG_PREFIX)) {
			Identifier tagId = parseIdentifier(value.substring(TAG_PREFIX.length()));
			return tagId == null ? null : TAG_PREFIX + tagId;
		}
		if (value.endsWith(WILDCARD_SUFFIX)) {
			String namespace = value.substring(0, value.length() - WILDCARD_SUFFIX.length());
			Identifier probe = parseIdentifier(namespace + ":probe");
			return probe == null ? null : probe.getNamespace() + WILDCARD_SUFFIX;
		}
		Identifier id = parseIdentifier(value);
		return id == null ? null : id.toString();
	}

	private static Identifier parseIdentifier(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		Identifier id = Identifier.tryParse(value.contains(":") ? value : "minecraft:" + value);
		// 26.3 的 tryParse 接受空路径（如 modid:），这里显式拒绝，避免生成永远匹配不到的选择器。
		return id == null || id.getPath().isEmpty() ? null : id;
	}

	public boolean isEmpty() {
		return !this.matchAll && this.entityIds.isEmpty() && this.namespaces.isEmpty() && this.tags.isEmpty();
	}

	// 是否包含实体标签：标签会随数据包重载变化，调用方不能长期缓存这类匹配结果。
	public boolean usesTags() {
		return !this.tags.isEmpty();
	}

	public boolean matches(EntityType<?> type) {
		if (type == null || isEmpty()) {
			return false;
		}
		if (this.matchAll) {
			return true;
		}
		Identifier id = entityTypeId(type);
		if (id == null) {
			return false;
		}
		if (this.entityIds.contains(id.toString())) {
			return true;
		}
		if (this.namespaces.contains(id.getNamespace())) {
			return true;
		}
		for (TagKey<EntityType<?>> tag : this.tags) {
			try {
				// 统一通过注册表取 Holder：EntityType.builtInRegistryHolder() 在 26.3 已标记废弃。
				if (BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).is(tag)) {
					return true;
				}
			} catch (Exception | LinkageError ignored) {
				// 标签数据尚未加载（如单测环境）时按未命中处理，不能把异常带进渲染循环。
			}
		}
		return false;
	}

	private static Identifier entityTypeId(EntityType<?> type) {
		try {
			return BuiltInRegistries.ENTITY_TYPE.getKey(type);
		} catch (Exception | LinkageError e) {
			return null;
		}
	}
}
