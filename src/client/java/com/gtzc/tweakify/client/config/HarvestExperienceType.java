package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 右键收割的经验结算方式：无 / 消耗 / 奖励。
 * 显示名走语言文件，切换语言后无需重启。
 */
public enum HarvestExperienceType implements CodeOptionEntry {
	NONE(TweakifyModConfig.HARVEST_EXPERIENCE_NONE,
		"tweakify-mod.config.general.option.rightClickHarvestExperienceType.none"),
	COST(TweakifyModConfig.HARVEST_EXPERIENCE_COST,
		"tweakify-mod.config.general.option.rightClickHarvestExperienceType.cost"),
	REWARD(TweakifyModConfig.HARVEST_EXPERIENCE_REWARD,
		"tweakify-mod.config.general.option.rightClickHarvestExperienceType.reward");

	private final String code;
	private final String translationKey;

	HarvestExperienceType(String code, String translationKey) {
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

	public static HarvestExperienceType fromCode(String code) {
		for (HarvestExperienceType type : values()) {
			if (type.code.equals(code)) {
				return type;
			}
		}
		return NONE;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}