package com.gtzc.tweakify.client.mixin.jade;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;

/**
 * Jade 是可选依赖：未安装时整份 Jade 兼容 Mixin 配置都不应用，
 * 避免目标类不存在导致启动报错。
 */
public class JadeMixinPlugin implements IMixinConfigPlugin {
	private static final String JADE_ID = "jade";
	private static final Logger LOGGER = LoggerFactory.getLogger("tweakify-mod-jade");

	// 记录兼容配置确实已加载和 Jade 版本，便于排查“开关开了但没生效”。
	@Override
	public void onLoad(String mixinPackage) {
		if (!FabricLoader.getInstance().isModLoaded(JADE_ID)) {
			return;
		}
		String version = FabricLoader.getInstance().getModContainer(JADE_ID)
			.map(container -> container.getMetadata().getVersion().getFriendlyString())
			.orElse("unknown");
		LOGGER.info("Jade compatibility mixin config loaded for Jade {}", version);
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return FabricLoader.getInstance().isModLoaded(JADE_ID);
	}
}
