package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.options.ConfigBooleanHotkeyed;
import fi.dy.masa.malilib.config.options.ConfigInteger;

/**
 * 「兼容」标签的配置项声明。
 *
 * <p>字段通过 {@link TweakifyModConfigOptions} 反射按名字收集，界面顺序由
 * {@code ConfigCatalog} 决定。新增配置项时在这里加字段，并在 {@code ConfigCatalog} 登记分类。
 */
@SuppressWarnings("unused")
public final class CompatibilityConfigOptions {
	private CompatibilityConfigOptions() {
	}

	// Jade 与 TAB 列表兼容：TAB 列表出现时信息框下移而不是被隐藏，可绑定快捷键开关。
	public static final ConfigBooleanHotkeyed JADE_TAB_LIST_COMPAT = new ConfigBooleanHotkeyed(
		"jadeTabListCompat", true, "", ConfigOptionKeys.TOGGLE_HOTKEY_SETTINGS)
		.apply(ConfigOptionKeys.GENERAL_KEY);

	// 信息框与 TAB 列表之间保留的间距（0 ~ 40 像素）。
	public static final ConfigInteger JADE_TAB_LIST_GAP = new ConfigInteger(
		"jadeTabListGap", TweakifyModConfig.DEFAULT_JADE_TAB_LIST_GAP,
		TweakifyModConfig.MIN_JADE_TAB_LIST_GAP,
		TweakifyModConfig.MAX_JADE_TAB_LIST_GAP, true).apply(ConfigOptionKeys.GENERAL_KEY);
}
