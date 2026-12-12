package com.gtzc.tweakify.client.mixin.jade;

import com.gtzc.tweakify.client.mixin.PlayerTabOverlayAccessor;
import com.gtzc.tweakify.client.state.JadeTabListCompat;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Jade 与 TAB 列表兼容（条件 Mixin：仅在安装 Jade 时加载）。
 *
 * <p>Jade 默认在 TAB 列表可见时整块隐藏信息框；开启兼容后：
 * <ol>
 *   <li>把 Jade 读取的 {@code PlayerTabOverlay.visible} 改为 false，让两者同时显示；</li>
 *   <li>渲染时把信息框纵向平移到 TAB 列表下方，避免盖住玩家列表。</li>
 * </ol>
 *
 * <p>两处都使用核心 Mixin 的 {@code @Redirect}，不依赖 MixinExtras：
 * 可选模组配置里漏掉 {@code mixinextras} 声明时，{@code @ModifyExpressionValue}
 * 会在不报错的情况下失效（这正是之前“开关开了却没效果”的原因）。
 * 注入失败时（Jade 改版）功能静默失效，不影响游戏启动；探针报表可确认是否生效。
 */
@Mixin(targets = "snownee.jade.overlay.OverlayRenderer")
public class JadeOverlayTabListMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$JADE_VISIBILITY_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$JADE_SHIFT_PROBE = new AtomicBoolean();

	// 只改写“TAB 列表是否可见”这一次字段读取：其余隐藏条件（GUI、BOSS 栏等）保持 Jade 原逻辑。
	@Redirect(
		method = "shouldShowImmediately",
		at = @At(value = "FIELD",
			target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;visible:Z"),
		require = 0)
	private static boolean tweakify$keepVisibleWithTabList(PlayerTabOverlay tabList) {
		HookProbe.markOnce(TWEAKIFY$JADE_VISIBILITY_PROBE, "jadeTabListVisibility");
		if (JadeTabListCompat.keepVisibleWhenTabListShown()) {
			return false;
		}
		return ((PlayerTabOverlayAccessor) tabList).tweakify$visible();
	}

	// 信息框渲染前改写纵向平移量：只有被 TAB 列表遮住时才下移，原本就在下方时保持原位。
	@Redirect(
		method = "renderOverlay",
		at = @At(value = "INVOKE",
			target = "Lorg/joml/Matrix3x2fStack;translate(FF)Lorg/joml/Matrix3x2f;"),
		require = 0)
	private static Matrix3x2f tweakify$shiftDownWhenTabList(Matrix3x2fStack stack,
																 float x, float y) {
		HookProbe.markOnce(TWEAKIFY$JADE_SHIFT_PROBE, "jadeTabListShift");
		return stack.translate(x, JadeTabListCompat.shiftOverlayY(y));
	}
}
