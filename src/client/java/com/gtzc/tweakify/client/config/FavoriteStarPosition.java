package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 收藏星位置：配置行右侧（贴在重置/打开按钮右边）或行首左侧。
 *
 * <p>左侧模式下整行标签、展开按钮与英文配置键一起右移一个星标的宽度，
 * 避免星标压住名称；存档列表的星标固定在图标左侧，不受这个选项影响。
 */
public enum FavoriteStarPosition implements CodeOptionEntry {
	RIGHT(TweakifyModConfig.FAVORITE_STAR_POSITION_RIGHT,
		"tweakify-mod.config.general.option.favoriteStarPosition.right"),
	LEFT(TweakifyModConfig.FAVORITE_STAR_POSITION_LEFT,
		"tweakify-mod.config.general.option.favoriteStarPosition.left");

	private final String code;
	private final String translationKey;

	FavoriteStarPosition(String code, String translationKey) {
		this.code = code;
		this.translationKey = translationKey;
	}

	@Override
	public String code() {
		return this.code;
	}

	@Override
	public String translationKey() {
		return this.translationKey;
	}

	public static FavoriteStarPosition fromCode(String code) {
		for (FavoriteStarPosition position : values()) {
			if (position.code.equals(code)) {
				return position;
			}
		}
		return RIGHT;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
