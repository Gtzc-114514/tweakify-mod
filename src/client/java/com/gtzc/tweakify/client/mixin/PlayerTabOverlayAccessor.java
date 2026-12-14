package com.gtzc.tweakify.client.mixin;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读取原版 TAB 列表的可见状态与页眉/页脚：{@code visible}、{@code header}、{@code footer}
 * 都没有公开的读取入口，只能通过访问器获取。
 */
@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccessor {
	@Accessor("visible")
	boolean tweakify$visible();

	// 页眉/页脚为空时返回 null；空字符串仍是非 null（原版仍计入 1 像素分隔高度）。
	@Accessor("header")
	Component tweakify$header();

	@Accessor("footer")
	Component tweakify$footer();
}
