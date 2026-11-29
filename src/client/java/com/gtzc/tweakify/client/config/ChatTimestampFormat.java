package com.gtzc.tweakify.client.config;

import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;

/**
 * 聊天时间戳格式：完整（[HH:mm:ss]）/ 简短（[HH:mm]）。
 * 显示名走语言文件，切换语言后无需重启。
 */
public enum ChatTimestampFormat implements CodeOptionEntry {
	FULL(TweakifyModConfig.CHAT_TIMESTAMP_FORMAT_FULL,
		"tweakify-mod.config.general.option.chatTimestampFormat.full"),
	SHORT(TweakifyModConfig.CHAT_TIMESTAMP_FORMAT_SHORT,
		"tweakify-mod.config.general.option.chatTimestampFormat.short");

	private final String code;
	private final String translationKey;

	ChatTimestampFormat(String code, String translationKey) {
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

	public static ChatTimestampFormat fromCode(String code) {
		for (ChatTimestampFormat format : values()) {
			if (format.code.equals(code)) {
				return format;
			}
		}
		return FULL;
	}

	@Override
	public IConfigOptionListEntry fromString(String value) {
		return fromCode(value);
	}
}
