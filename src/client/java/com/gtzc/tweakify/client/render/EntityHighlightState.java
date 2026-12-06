package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.config.EntityHighlightPresetColor;
import com.gtzc.tweakify.client.config.EntityHighlightPresetStyle;
import com.gtzc.tweakify.client.config.EntityHighlightStyle;
import com.gtzc.tweakify.config.HighlightPreset;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * 实体高亮状态：把配置解析成每个实体的描边颜色与样式。
 *
 * <p>预设列表顺序即优先级：靠前的启用预设先匹配。预设的样式/颜色为 inherit 时
 * 使用全局设置。匹配结果按实体类型缓存（见 {@link TweakifyModConfig#highlightPresetIndexOf}），
 * 这里只负责纯计算：闪烁相位、彩虹色相、亮度呼吸与距离判定。
 */
public final class EntityHighlightState {
	// 彩虹/呼吸的固定动画周期（tick）：闪烁周期仍由配置控制，两个动画不额外增加配置项。
	private static final float RAINBOW_PERIOD_TICKS = 60.0F;
	private static final float PULSE_PERIOD_TICKS = 40.0F;
	private static final float PULSE_MIN_BRIGHTNESS = 0.45F;

	private EntityHighlightState() {
	}

	public static boolean shouldGlow(Entity entity) {
		TweakifyModConfig config = TweakifyMod.config();
		int presetIndex = resolveHighlightPreset(config, entity);
		if (presetIndex < 0) {
			return false;
		}
		if (styleOf(config, presetIndex) == EntityHighlightStyle.BLINK) {
			return isBlinkOn(entity.level().getGameTime(), config.functions.entityHighlightBlinkPeriod);
		}
		return true;
	}

	// 描边颜色：原版只在发光实体上调用；partialTick 让彩虹/呼吸在 60fps 下平滑过渡。
	public static int outlineColor(Entity entity, int original, float partialTick) {
		TweakifyModConfig config = TweakifyMod.config();
		int presetIndex = resolveHighlightPreset(config, entity);
		if (presetIndex < 0) {
			return original;
		}
		int base = colorOf(config, presetIndex, original);
		EntityHighlightStyle style = styleOf(config, presetIndex);
		float timeTicks = entity.level().getGameTime() + partialTick;
		return switch (style) {
			case RAINBOW -> rainbowColor(timeTicks);
			case PULSE -> pulseColor(base, timeTicks);
			default -> base;
		};
	}

	// 命中预设下标；非客户端世界、空实体或超出高亮距离时返回 -1。
	private static int resolveHighlightPreset(TweakifyModConfig config, Entity entity) {
		if (entity == null) {
			return -1;
		}
		Level level = entity.level();
		if (level == null || !level.isClientSide()) {
			return -1;
		}
		int maxDistance = config.functions.entityHighlightMaxDistance;
		if (maxDistance > 0 && !withinRange(distanceToPlayerSq(entity), maxDistance)) {
			return -1;
		}
		return config.highlightPresetIndexOf(entity.getType());
	}

	private static double distanceToPlayerSq(Entity entity) {
		Player player = Minecraft.getInstance().player;
		if (player == null || player == entity) {
			return 0.0;
		}
		return entity.distanceToSqr(player);
	}

	// 距离上限：0 表示不限制；超出后按未命中处理，远处实体回落到原版渲染。
	public static boolean withinRange(double distanceSq, int maxDistance) {
		if (maxDistance <= 0) {
			return true;
		}
		double limit = (double) maxDistance * maxDistance;
		return distanceSq <= limit;
	}

	private static EntityHighlightStyle styleOf(TweakifyModConfig config, int presetIndex) {
		HighlightPreset preset = config.highlightPresetAt(presetIndex);
		return EntityHighlightPresetStyle.resolve(
			preset == null ? TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT : preset.style(),
			config.functions.entityHighlightStyle);
	}

	// 配置颜色为 0 表示保留原版队伍色（vanilla），其余使用预设/全局调色板。
	private static int colorOf(TweakifyModConfig config, int presetIndex, int original) {
		HighlightPreset preset = config.highlightPresetAt(presetIndex);
		int configured = EntityHighlightPresetColor.argb(
			preset == null ? TweakifyModConfig.ENTITY_HIGHLIGHT_PRESET_INHERIT : preset.color(),
			config.functions.entityHighlightColor);
		return configured != 0 ? configured : original;
	}

	// 闪烁相位：周期夹紧到允许范围，前一半时间为显示状态。
	public static boolean isBlinkOn(long gameTime, int periodTicks) {
		int period = Math.max(TweakifyModConfig.MIN_ENTITY_HIGHLIGHT_BLINK_PERIOD,
			Math.min(TweakifyModConfig.MAX_ENTITY_HIGHLIGHT_BLINK_PERIOD, periodTicks));
		return Math.floorMod(gameTime, period) < period / 2;
	}

	// 彩虹：色相在固定周期内完整循环一圈，保持完全不透明。
	public static int rainbowColor(float timeTicks) {
		float phase = phase(timeTicks, RAINBOW_PERIOD_TICKS);
		return Mth.hsvToArgb(phase, 1.0F, 1.0F, 255);
	}

	// 呼吸：保留色相与不透明度，只把亮度在 45% ~ 100% 之间周期变化。
	public static int pulseColor(int baseArgb, float timeTicks) {
		float wave = (float) Math.sin(phase(timeTicks, PULSE_PERIOD_TICKS) * Math.PI * 2.0);
		float brightness = PULSE_MIN_BRIGHTNESS + (1.0F - PULSE_MIN_BRIGHTNESS) * (0.5F + 0.5F * wave);
		int red = Math.round(((baseArgb >>> 16) & 0xFF) * brightness);
		int green = Math.round(((baseArgb >>> 8) & 0xFF) * brightness);
		int blue = Math.round((baseArgb & 0xFF) * brightness);
		return 0xFF000000 | (red << 16) | (green << 8) | blue;
	}

	private static float phase(float timeTicks, float periodTicks) {
		float phase = timeTicks / periodTicks;
		phase -= (float) Math.floor(phase);
		return phase;
	}
}
