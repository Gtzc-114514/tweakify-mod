package com.gtzc.tweakify.config;

import java.util.List;

import static com.gtzc.tweakify.config.ConfigCatalog.*;

/**
 * 「兼容」标签的配置目录条目。
 *
 * <p>条目顺序即界面顺序：调用方 {@link ConfigCatalog#buildEntries()} 按原表顺序
 * 逐段调用 addPartN。新增条目请追加到对应标签的最后一段，不要跨段搬动。
 */
final class CompatibilityCatalogEntries {
	private CompatibilityCatalogEntries() {
	}

	// Jade 与 TAB 列表兼容：TAB 列表出现时信息框下移，而不是被隐藏。
	static void addPart1(List<Entry> entries) {
		entries.add(compat("jadeTabListCompat", true));
		entries.add(child("jadeTabListCompat", "jadeTabListGap"));
	}
}
