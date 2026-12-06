package com.gtzc.tweakify.client.config;

import com.google.common.collect.ImmutableList;

/**
 * 带实体选择器语义的临时列表：用于高亮预设编辑器的实体列表对话框。
 *
 * <p>与普通实体 ID 列表的区别：有效性校验接受 {@code modid:*}、{@code #minecraft:skeletons}
 * 与 {@code *}，TAB 补全仍使用实体注册表。
 */
public class EntitySelectorConfigStringList extends EntityIdConfigStringList {
	public EntitySelectorConfigStringList(String name, ImmutableList<String> defaultValue) {
		super(name, defaultValue);
	}

	@Override
	public boolean selectorSyntax() {
		return true;
	}
}
