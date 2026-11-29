package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 右键收割的饥饿消耗等级：无消耗 / 半倍 / 标准 / 双倍。
 * 显示名走语言文件，切换语言后无需重启。
 */
public enum HarvestHungerLevel implements CodeOptionEntry {
	NONE(TweakifyModConfig.HARVEST_HUNGER_NONE,
		"tweakify-mod.config.general.option.rightClickHarvestHungerLevel.none"),
	LOW(TweakifyModConfig.HARVEST_HUNGER_LOW,
		"tweakify-mod.config.general.option.rightClickHarvestHungerLevel.low"),
	NORMAL(TweakifyModConfig.HARVEST_HUNGER_NORMAL,
		"tweakify-mod.config.general.option.rightClickHarvestHungerLevel.normal"),
	HIGH(TweakifyModConfig.HARVEST_HUNGER_HIGH,
		"tweakify-mod.config.general.option.rightClickHarvestHungerLevel.high");

	private final String code;
	private final String translationKey;

	HarvestHungerLevel(String code, String translationKey) {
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

	public static HarvestHungerLevel fromCode(String code) {
		for (HarvestHungerLevel level : values()) {
			if (level.code.equals(code)) {
				return level;
			}
		}
		return NONE;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
