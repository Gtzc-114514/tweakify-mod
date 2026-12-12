package com.gtzc.tweakify.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 兼容分区：与第三方模组联动的开关（当前为 Jade）。
 *
 * <p>这些开关不改变原版行为，只在检测到对应模组时决定是否介入其渲染/布局；
 * 未安装目标模组时开关保留在界面上，但对应的 Mixin 配置整体不加载。
 */
public final class CompatConfig extends ConfigSection {
	private static final Logger LOGGER = LoggerFactory.getLogger("tweakify-mod-config");

	// 已登记字段级校验器的字段名：间距需要夹紧到合法范围。
	private static final List<String> SANITIZED_FIELDS = List.of("jadeTabListGap");

	// Jade 与 TAB 列表兼容：TAB 列表出现时不再隐藏 Jade 信息框，而是把它下移到 TAB 列表下方。
	public volatile boolean jadeTabListCompat = true;

	// 下移到 TAB 列表下方时保留的间距（0 ~ 40 像素）。
	public volatile int jadeTabListGap = TweakifyModConfig.DEFAULT_JADE_TAB_LIST_GAP;

	// Jade 兼容开关的切换快捷键（未绑定为空字符串）。
	public volatile String hotkeyJadeTabListCompat = "";

	CompatConfig() {
		// 启动期校验：新增数值字段忘记登记校验器时直接失败。
		assertSanitizerCoverage(SANITIZED_FIELDS);
	}

	@Override
	boolean sanitize() {
		return sanitizeJadeTabListGap();
	}

	@Override
	List<String> sanitizedFieldNames() {
		return SANITIZED_FIELDS;
	}

	// 间距夹到 0 ~ 40 像素：手工编辑或迁移写坏时回退到合法范围。
	private boolean sanitizeJadeTabListGap() {
		int clamped = Math.max(TweakifyModConfig.MIN_JADE_TAB_LIST_GAP,
			Math.min(TweakifyModConfig.MAX_JADE_TAB_LIST_GAP, jadeTabListGap));
		if (clamped == jadeTabListGap) {
			return false;
		}
		LOGGER.warn("Clamping jadeTabListGap from {} to {}", jadeTabListGap, clamped);
		jadeTabListGap = clamped;
		return true;
	}
}
