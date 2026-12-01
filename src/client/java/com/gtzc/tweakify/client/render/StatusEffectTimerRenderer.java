package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.config.StatusDurationColorMode;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToIntFunction;

/**
 * 药水效果时间显示：在 HUD 右侧效果图标的下方叠加剩余时间。
 *
 * <p>坐标与 {@code Hud.extractEffects} 保持一致：有益效果从右向左排一行，
 * 有害效果整体下移 26 像素；图标背景 24x24，图标本体 18x18 且偏移 3 像素。
 * 文字默认按 0.5 倍缩放贴在图标底边内侧，长时间效果改用小时/天单位；
 * 开启“固定按秒”后文本可能更长，超出图标宽度时按比例缩小。
 *
 * <p>排序、文本格式化与 {@link TextPlacement} 只在缓存重建时构建（tick 或布局签名失效后的渲染帧），
 * 常规渲染帧只遍历缓存绘制；玩家、字体、GUI 宽度、演示模式或效果显示字段变化时缓存失效并重建一次。
 * 整体缩放由 HUD 注入包裹原版效果渲染，时间文字与图标共用同一缩放矩阵。
 */
public final class StatusEffectTimerRenderer {
	// 原版效果图标的排列参数。
	private static final int EFFECT_SLOT_WIDTH = 25;
	private static final int EFFECT_ROW_OFFSET = 26;
	private static final int EFFECT_BASE_Y = 1;
	private static final int DEMO_OFFSET = 15;
	private static final int EFFECT_BOX_SIZE = 24;
	private static final int EFFECT_ICON_OFFSET = 3;
	private static final int EFFECT_ICON_SIZE = 18;

	// 文字固定 0.5 倍：字形高约 4.5 像素，能放进图标下沿。
	// 默认格式最多 5 个字符；改为“始终按秒”后可能更长，超出图标宽度时再按比例缩小。
	private static final float TEXT_SCALE = 0.5f;
	private static final float MIN_TEXT_SCALE = 0.3f;
	private static final int COLOR_WHITE = 0xFFFFFFFF;
	private static final int COLOR_YELLOW = 0xFFFFFF55;
	private static final int COLOR_RED = 0xFFFF5555;
	// auto 配色分档：剩余 10 秒内变红，30 秒内变黄，其余白色。
	private static final int AUTO_RED_SECONDS = 10;
	private static final int AUTO_YELLOW_SECONDS = 30;

	// 复用的排序缓冲：效果集合很小，每 tick 清空重填即可，
	// 避免复制集合与排序时新建列表（客户端 tick 与渲染同线程）。
	private static final List<MobEffectInstance> SORTED_EFFECTS = new ArrayList<>();
	private static final Comparator<MobEffectInstance> DESCENDING = Comparator.reverseOrder();
	// tick 构建、渲染帧只读的缓存；玩家/字体/GUI 宽度/演示模式变化时失效。
	private static final TimerCache CACHE = new TimerCache();
	// 布局签名按 tick 缓存：END_CLIENT_TICK 在效果 tick 与选项同步之后运行，两次 tick 之间效果不会变；
	// 阈值/配色/格式开关仍每帧比较，配置改动仍然当帧生效。
	private static Player signaturePlayer;
	private static int signatureTick = -1;
	private static int signatureThreshold;
	private static String signatureColorMode;
	private static boolean signatureAlwaysSeconds;
	private static int signatureValue;
	// 资源/语言/字体包重载会置换 Language 实例：布局用的字体度量随重载变化，强制重建一次。
	private static Object layoutEpoch;

	private StatusEffectTimerRenderer() {
	}

	// 供渲染与游戏内测试共用的文本位置：坐标均为 GUI 单位。
	public record TextPlacement(String text, float x, float y, float width, float height) {
		public float right() {
			return this.x + this.width;
		}

		public float bottom() {
			return this.y + this.height;
		}
	}

	// 布局所需的纯输入：把 MobEffectInstance 的判定结果提前采样，
	// 便于单测在不加载注册表与渲染上下文的情况下覆盖排列。
	record EffectSnapshot(boolean showIcon, int durationTicks, boolean beneficial, boolean infinite) {
	}

	// 缓存重建时构建的条目：文本、位置与颜色只在重建（tick 或签名失效后的渲染帧）时计算。
	record CachedTimer(TextPlacement placement, int color) {
	}

	// tick 级更新：布局签名未变时直接复用缓存，
	// 避免每 tick 重建快照/字符串（显示文本与位置只随“秒数”变化）。
	public static void tick(Minecraft client) {
		TweakifyModConfig config = TweakifyMod.config();
		if (!config.functions.statusEffectDurationDisplay || client.player == null) {
			CACHE.reset();
			// 不保留世界对象：退出世界后静态字段不能继续引用 LocalPlayer/ClientLevel。
			signaturePlayer = null;
			signatureTick = -1;
			return;
		}
		ensureLayoutEpoch();
		int guiWidth = guiWidth(client);
		boolean demo = client.isDemo();
		int signature = signatureFor(client.player, config);
		if (CACHE.upToDate(client.player, client.font, guiWidth, demo, signature)) {
			return;
		}
		CACHE.update(rebuildTimers(client, guiWidth, demo, config), client.player, client.font, guiWidth, demo,
			signature);
	}

	// 由 Hud.extractEffects 末尾调用：缓存命中时只遍历预构建条目并绘制。
	public static void render(GuiGraphicsExtractor gui, Minecraft client) {
		TweakifyModConfig config = TweakifyMod.config();
		if (!config.functions.statusEffectDurationDisplay || client.player == null) {
			return;
		}
		ensureLayoutEpoch();
		int guiWidth = guiWidth(client);
		boolean demo = client.isDemo();
		int signature = signatureFor(client.player, config);
		if (!CACHE.upToDate(client.player, client.font, guiWidth, demo, signature)) {
			// 窗口缩放、资源重载或首次启用：就地重建一次，避免等下一 tick 期间位置错误。
			// 常规更新仍由 tick 驱动，缓存命中时渲染帧只读。
			CACHE.update(rebuildTimers(client, guiWidth, demo, config), client.player, client.font, guiWidth, demo,
				signature);
		}
		for (CachedTimer timer : CACHE.timers()) {
			drawTimer(gui, client.font, timer);
		}
	}

	// tick 与 render 共用窗口 GUI 缩放宽：避免 gui.guiWidth() 与窗口口径不一致时每帧 miss。
	private static int guiWidth(Minecraft client) {
		return client.getWindow().getGuiScaledWidth();
	}

	// 整体缩放系数：功能关闭或配置未初始化时为 1；百分比在允许范围内夹紧。
	public static float effectScale(TweakifyModConfig config) {
		if (config == null || !config.functions.statusEffectDurationDisplay) {
			return 1.0f;
		}
		int percent = Math.max(TweakifyModConfig.MIN_STATUS_EFFECT_SCALE,
			Math.min(TweakifyModConfig.MAX_STATUS_EFFECT_SCALE, config.functions.statusEffectDurationScale));
		return percent / 100.0f;
	}

	// 以右上角 (right, 0) 为锚点压入缩放矩阵；与 EffectScaleScope.close 成对。
	// 单独抽成作用域便于单测验证锚点与矩阵栈平衡。
	public static EffectScaleScope pushAnchoredScale(Matrix3x2fStack pose, int right, float scale) {
		pose.pushMatrix();
		pose.translate(right, 0.0f);
		pose.scale(scale, scale);
		pose.translate(-right, 0.0f);
		return new EffectScaleScope(pose);
	}

	public static final class EffectScaleScope implements AutoCloseable {
		private final Matrix3x2fStack pose;
		private boolean closed;

		private EffectScaleScope(Matrix3x2fStack pose) {
			this.pose = pose;
		}

		// 幂等：重复 close 不能多弹一层，避免破坏调用方的矩阵栈。
		@Override
		public void close() {
			if (this.closed) {
				return;
			}
			this.closed = true;
			this.pose.popMatrix();
		}
	}

	// 资源/语言/字体包重载后字体度量可能变化：强制清空一次布局缓存，让位置/缩放在当帧重新测量。
	private static void ensureLayoutEpoch() {
		Language language = Language.getInstance();
		if (language != layoutEpoch) {
			layoutEpoch = language;
			CACHE.reset();
		}
	}

	// 布局签名缓存：同一玩家同一 tick 内直接复用；玩家切换、tick 前进或三个格式开关变化时重算。
	private static int signatureFor(Player player, TweakifyModConfig config) {
		int threshold = config.functions.statusEffectDurationLowThreshold;
		String colorMode = config.functions.statusEffectDurationColorMode;
		boolean alwaysSeconds = config.functions.statusEffectDurationAlwaysSeconds;
		if (player == signaturePlayer && player.tickCount == signatureTick
			&& threshold == signatureThreshold && alwaysSeconds == signatureAlwaysSeconds
			&& Objects.equals(colorMode, signatureColorMode)) {
			return signatureValue;
		}
		int value = layoutSignature(player.getActiveEffects(), threshold, colorMode, alwaysSeconds);
		signaturePlayer = player;
		signatureTick = player.tickCount;
		signatureThreshold = threshold;
		signatureColorMode = colorMode;
		signatureAlwaysSeconds = alwaysSeconds;
		signatureValue = value;
		return value;
	}

	// 布局签名：按集合迭代顺序把每个效果的“显示相关”字段压成 31 哈希链，不排序、也不做跨效果求和：
	// 任何显示字段变化都必然改变哈希（只保留与旧实现同类的 31 哈希碰撞），不存在多项互相抵消的碰撞模式。
	// getActiveEffects() 是 Map 视图，内容不变时迭代顺序稳定；顺序变化只在内容变化时发生，最多带来一次无害重建。
	// 采样字段覆盖 buildTimers 的全部输入：顺序、显示秒、图标/有无益/无尽、
	// 阈值命中结果，以及阈值/配色/格式开关。
	private static int layoutSignature(Collection<MobEffectInstance> effects, int thresholdSeconds,
			String colorMode, boolean alwaysSeconds) {
		if (effects.isEmpty()) {
			int empty = 1;
			empty = 31 * empty + thresholdSeconds;
			empty = 31 * empty + (colorMode == null ? 0 : colorMode.hashCode());
			return 31 * empty + (alwaysSeconds ? 1 : 0);
		}
		StatusDurationColorMode colorModeValue = StatusDurationColorMode.fromCode(colorMode);
		int hash = effects.size();
		hash = 31 * hash + thresholdSeconds;
		hash = 31 * hash + (colorMode == null ? 0 : colorMode.hashCode());
		hash = 31 * hash + (alwaysSeconds ? 1 : 0);
		for (MobEffectInstance effect : effects) {
			hash = 31 * hash + System.identityHashCode(effect.getEffect());
			hash = 31 * hash + (effect.isInfiniteDuration() ? -1
				: EffectDurationFormatter.totalSeconds(effect.getDuration()));
			// 文字用向上取整的秒数，自动配色用向下取整的秒数：两者粒度不同，
			// 直接把最终颜色也纳入签名，避免颜色切换被推迟一个秒数窗口。
			hash = 31 * hash + timerColorArgb(colorModeValue, effect.getDuration());
			hash = 31 * hash + (effect.showIcon() ? 1 : 0);
			hash = 31 * hash + (effect.getEffect().value().isBeneficial() ? 1 : 0);
			// isAmbient 是 MobEffectInstance.compareTo 的首个比较键（双双 ambient/双双超长分支里
			// 甚至不比较时长）：纳入签名才能覆盖“ambient 变化导致整体重排”的重建。
			hash = 31 * hash + (effect.isAmbient() ? 1 : 0);
			hash = 31 * hash + (shouldShowForThreshold(effect.getDuration(), thresholdSeconds) ? 1 : 0);
		}
		return hash;
	}

	private static List<CachedTimer> rebuildTimers(Minecraft client, int guiWidth, boolean demo,
			TweakifyModConfig config) {
		Collection<MobEffectInstance> activeEffects = client.player.getActiveEffects();
		if (activeEffects.isEmpty()) {
			// 没有效果时不做排序/采样：空缓存同样是有效结果。
			return List.of();
		}
		List<EffectSnapshot> snapshots = snapshotEffects(activeEffects);
		return buildTimers(snapshots, client.font::width, client.font.lineHeight, guiWidth, demo,
			config.functions.statusEffectDurationLowThreshold,
			config.functions.statusEffectDurationColorMode,
			config.functions.statusEffectDurationAlwaysSeconds);
	}

	// 与原版相同的顺序：按效果自身排序后再采样；排序只在 tick/失效重建时发生。
	private static List<EffectSnapshot> snapshotEffects(Collection<MobEffectInstance> effects) {
		SORTED_EFFECTS.clear();
		SORTED_EFFECTS.addAll(effects);
		SORTED_EFFECTS.sort(DESCENDING);
		List<EffectSnapshot> snapshots = new ArrayList<>(SORTED_EFFECTS.size());
		for (MobEffectInstance effect : SORTED_EFFECTS) {
			snapshots.add(new EffectSnapshot(effect.showIcon(), effect.getDuration(),
				effect.getEffect().value().isBeneficial(), effect.isInfiniteDuration()));
		}
		return snapshots;
	}

	// 纯构建：输入已按原版顺序排好；渲染帧不再做过滤、格式化或位置计算。
	static List<CachedTimer> buildTimers(List<EffectSnapshot> effects, ToIntFunction<String> measure,
			int lineHeight, int guiWidth, boolean demo, int thresholdSeconds, String colorMode,
			boolean alwaysSeconds) {
		List<CachedTimer> timers = new ArrayList<>(effects.size());
		StatusDurationColorMode colorModeValue = StatusDurationColorMode.fromCode(colorMode);
		int beneficialCount = 0;
		int harmfulCount = 0;
		for (EffectSnapshot effect : effects) {
			if (!effect.showIcon()) {
				continue;
			}
			// 低时长过滤：阈值 0 时全部显示；只留下即将结束的效果。
			if (!shouldShowForThreshold(effect.durationTicks(), thresholdSeconds)) {
				continue;
			}
			int x = guiWidth;
			int y = EFFECT_BASE_Y;
			if (demo) {
				y += DEMO_OFFSET;
			}
			if (effect.beneficial()) {
				beneficialCount++;
				x -= EFFECT_SLOT_WIDTH * beneficialCount;
			} else {
				harmfulCount++;
				x -= EFFECT_SLOT_WIDTH * harmfulCount;
				y += EFFECT_ROW_OFFSET;
			}
			TextPlacement placement = placementFor(measure, lineHeight, effect.durationTicks(),
				effect.infinite(), x, y, alwaysSeconds);
			if (placement == null) {
				continue;
			}
			timers.add(new CachedTimer(placement, timerColorArgb(colorModeValue, effect.durationTicks())));
		}
		return timers;
	}

	// 计算文字位置：固定 0.5 倍，底边贴住图标下沿；坐标取整避免字体像素落在半像素上。
	public static TextPlacement placementFor(Font font, MobEffectInstance effect, int x, int y) {
		TweakifyModConfig config = TweakifyMod.config();
		boolean alwaysSeconds = config.functions.statusEffectDurationAlwaysSeconds;
		return placementFor(font, effect, x, y, alwaysSeconds);
	}

	// 重载：缓存/测试可直接指定格式，不必依赖全局配置。
	public static TextPlacement placementFor(Font font, MobEffectInstance effect, int x, int y,
			boolean alwaysSeconds) {
		// 无尽效果没有剩余时间，保持图标干净。
		if (effect.isInfiniteDuration()) {
			return null;
		}
		return placementFor(font::width, font.lineHeight, effect.getDuration(), false, x, y, alwaysSeconds);
	}

	// 纯布局：不依赖 Font/注册表，测试用测量函数与行高替换字体。
	static TextPlacement placementFor(ToIntFunction<String> measure, int lineHeight, int durationTicks,
			boolean infinite, int x, int y, boolean alwaysSeconds) {
		if (infinite) {
			return null;
		}
		String text = EffectDurationFormatter.format(durationTicks, alwaysSeconds);
		int textWidth = measure.applyAsInt(text);
		float scale = TEXT_SCALE;
		// 秒模式可能超过 5 个字符：超出图标宽度时按比例缩小，避免溢出到相邻图标。
		if (textWidth * scale > EFFECT_ICON_SIZE) {
			scale = Math.max(MIN_TEXT_SCALE, EFFECT_ICON_SIZE / (float) textWidth);
		}
		float scaledWidth = textWidth * scale;
		float scaledHeight = lineHeight * scale;
		float drawX = Math.round(x + (EFFECT_BOX_SIZE - scaledWidth) / 2.0f);
		// 文字底边贴住图标下沿（背景 y + 3 + 18）；向下取整保证不越过图标。
		float drawY = (float) Math.floor(y + EFFECT_ICON_OFFSET + EFFECT_ICON_SIZE - scaledHeight);
		return new TextPlacement(text, drawX, drawY, scaledWidth, scaledHeight);
	}

	// 计时文本取值有限（例如 1:03 / 10）：缓存字形序列，渲染帧不再做字符串转换。
	private static final Map<String, FormattedCharSequence> TEXT_CACHE = new HashMap<>();
	private static final int MAX_TEXT_CACHE_ENTRIES = 128;
	// 字形序列按 Language 实例（资源/语言重载必换）失效，与项目内其它文本缓存一致。
	private static Language cachedTextLanguage;

	// 渲染帧只做矩阵变换与文字提交，不再计算文本/位置。
	private static void drawTimer(GuiGraphicsExtractor gui, Font font, CachedTimer timer) {
		TextPlacement placement = timer.placement();
		float scale = placement.height() / font.lineHeight;
		Matrix3x2fStack pose = gui.pose();
		pose.pushMatrix();
		pose.translate(placement.x(), placement.y());
		pose.scale(scale, scale);
		gui.text(font, textOf(placement.text()), 0, 0, timer.color(), true);
		pose.popMatrix();
	}

	private static FormattedCharSequence textOf(String text) {
		Language language = Language.getInstance();
		if (language != cachedTextLanguage) {
			cachedTextLanguage = language;
			TEXT_CACHE.clear();
		}
		FormattedCharSequence cached = TEXT_CACHE.get(text);
		if (cached != null) {
			return cached;
		}
		FormattedCharSequence built = language.getVisualOrder(FormattedText.of(text));
		if (TEXT_CACHE.size() >= MAX_TEXT_CACHE_ENTRIES) {
			TEXT_CACHE.clear();
		}
		TEXT_CACHE.put(text, built);
		return built;
	}

	// 低时长过滤：阈值 0 表示不过滤；无尽效果（duration ≤ 0）由 placementFor 处理，这里放行。
	public static boolean shouldShowForThreshold(int durationTicks, int thresholdSeconds) {
		return thresholdSeconds <= 0 || durationTicks <= 0 || durationTicks <= thresholdSeconds * 20;
	}

	// 剩余时间文字颜色：auto 在 10 秒内变红、30 秒内变黄，其余白色。
	// 重载：调用方在循环外解析一次模式，避免每个效果重复 4 次字符串比较。
	static int timerColorArgb(StatusDurationColorMode mode, int durationTicks) {
		return switch (mode) {
			case WHITE -> COLOR_WHITE;
			case YELLOW -> COLOR_YELLOW;
			case RED -> COLOR_RED;
			case AUTO -> {
				int seconds = Math.max(0, durationTicks / 20);
				yield seconds <= AUTO_RED_SECONDS ? COLOR_RED
					: seconds <= AUTO_YELLOW_SECONDS ? COLOR_YELLOW : COLOR_WHITE;
			}
		};
	}

	public static int timerColorArgb(String colorMode, int durationTicks) {
		return timerColorArgb(StatusDurationColorMode.fromCode(colorMode), durationTicks);
	}

	// 缓存有效性：玩家、字体、GUI 宽度与演示模式任一变化即失效；
	// 失效时由 tick 或渲染侧重建一次，避免缩放窗口期间沿用旧坐标。
	// 仅客户端渲染线程访问（客户端 tick 与 HUD extract 同线程）：不做同步。
	static final class TimerCache {
		private List<CachedTimer> timers = List.of();
		private Object player;
		private Object font;
		private int guiWidth = -1;
		private boolean demo;
		private boolean valid;
		// 布局签名：与 matches 的布局键一起决定缓存是否仍然精确。
		private int signature;

		boolean matches(Object player, Object font, int guiWidth, boolean demo) {
			return this.valid && this.player == player && this.font == font
				&& this.guiWidth == guiWidth && this.demo == demo;
		}

		// tick/render 共用：布局键与签名都未变时不必重建。
		boolean upToDate(Object player, Object font, int guiWidth, boolean demo, int signature) {
			return matches(player, font, guiWidth, demo) && this.signature == signature;
		}

		// 测试专用：写入实际不可达的签名（31 哈希理论上可回绕到任意 int，故只是“几乎不可能”），
		// 避免与真实签名混淆。
		void update(List<CachedTimer> timers, Object player, Object font, int guiWidth, boolean demo) {
			update(timers, player, font, guiWidth, demo, Integer.MIN_VALUE);
		}

		void update(List<CachedTimer> timers, Object player, Object font, int guiWidth, boolean demo,
				int signature) {
			this.timers = List.copyOf(timers);
			this.player = player;
			this.font = font;
			this.guiWidth = guiWidth;
			this.demo = demo;
			this.signature = signature;
			this.valid = true;
		}

		List<CachedTimer> timers() {
			return this.timers;
		}

		void reset() {
			this.timers = List.of();
			this.player = null;
			this.font = null;
			this.guiWidth = -1;
			this.demo = false;
			this.signature = 0;
			this.valid = false;
		}
	}
}
