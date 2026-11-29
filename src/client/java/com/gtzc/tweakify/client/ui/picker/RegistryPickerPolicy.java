package com.gtzc.tweakify.client.ui.picker;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.config.IdConfigStringList;
import fi.dy.masa.malilib.config.IConfigStringList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.Set;

/**
 * 选择器策略：决定哪些字符串列表使用图形选择器，以及对应哪类注册表。
 *
 * <p>只对登记过注册表语义的列表启用；普通文本列表保持原生编辑界面。
 * 主开关关闭时所有行都恢复原生界面。
 */
public final class RegistryPickerPolicy {
	private RegistryPickerPolicy() {
	}

	public static boolean enabled() {
		return TweakifyMod.config().general.betterRegistryPicker;
	}

	// 列表对应的注册表种类：未声明的列表返回空集合（不启用选择器）。
	public static Set<RegistryIndex.Kind> kindsOf(IConfigStringList config) {
		if (!(config instanceof IdConfigStringList list)) {
			return Set.of();
		}
		Registry<?> registry = list.registry();
		if (registry == BuiltInRegistries.ITEM) {
			return Set.of(RegistryIndex.Kind.ITEM);
		}
		if (registry == BuiltInRegistries.BLOCK) {
			return Set.of(RegistryIndex.Kind.BLOCK);
		}
		if (registry == BuiltInRegistries.ENTITY_TYPE) {
			return Set.of(RegistryIndex.Kind.ENTITY);
		}
		if (registry == BuiltInRegistries.FLUID) {
			return Set.of(RegistryIndex.Kind.FLUID);
		}
		return Set.of();
	}
}
