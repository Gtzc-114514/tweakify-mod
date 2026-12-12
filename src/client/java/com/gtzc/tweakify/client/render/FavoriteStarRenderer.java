package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.config.FavoriteStarPosition;
import com.gtzc.tweakify.client.config.FavoriteStarStyle;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;

/**
 * 收藏星的统一绘制与几何计算：配置行、存档行与进度固定按钮共用同一套外观。
 *
 * <p>文字星形（★/☆）支持尺寸与颜色子设置；下界之星继续使用原版纹理，
 * 尺寸按 16px 为基准同比缩放，颜色子设置对它不生效。悬停时统一叠加聚焦外框。
 */
public final class FavoriteStarRenderer {
	// 基准交互尺寸：默认星标 16x16，进度界面的固定按钮也按这个尺寸居中。
	public static final int SIZE = 16;

	// 存档行图标 32x32，星标贴在图标左侧并垂直居中。
	private static final int WORLD_ICON_SIZE = 32;
	private static final int WORLD_STAR_GAP = 2;

	// 配置行星标与右侧按钮（重置/打开）之间的固定间隙。
	private static final int ROW_STAR_GAP = 2;

	// 文字星形的基准字号高度（Minecraft 默认字体 8px）。
	private static final float GLYPH_HEIGHT = 8.0f;
	private static final String FAVORITE_GLYPH = "\u2605";
	private static final String EMPTY_GLYPH = "\u2606";

	private FavoriteStarRenderer() {
	}

	// 收藏系统总开关：配置尚未加载时按开启处理。
	public static boolean isEnabled() {
		TweakifyModConfig config = TweakifyMod.config();
		return config.general.favoriteSystem;
	}

	// 显示配置行收藏星标子开关：关闭后只隐藏配置行上的星标，存档列表由 favoriteWorlds 控制。
	public static boolean showStars() {
		TweakifyModConfig config = TweakifyMod.config();
		return config.general.favoriteShowStars;
	}

	// 配置行星标是否已隐藏（收藏标签仍保留星标作为取消收藏入口）。
	public static boolean starsHidden() {
		return !showStars();
	}

	// 收藏星是否放在配置行行首（否则贴在控件行右侧）。
	public static boolean isStarOnLeft() {
		TweakifyModConfig config = TweakifyMod.config();
		return FavoriteStarPosition.fromCode(config.general.favoriteStarPosition)
			== FavoriteStarPosition.LEFT;
	}

	// 当前星标尺寸：12 ~ 22 像素，配置异常时回退到默认 16。
	public static int starSize() {
		TweakifyModConfig config = TweakifyMod.config();
		return Math.max(TweakifyModConfig.MIN_FAVORITE_STAR_SIZE,
			Math.min(TweakifyModConfig.MAX_FAVORITE_STAR_SIZE, config.general.favoriteStarSize));
	}

	// 左侧星标占用的行首宽度：标签、展开按钮与配置键整体右移这个量。
	// 星标被隐藏时不再预留空白；收藏标签内星标始终保留，因此按 favoritesTab 区分。
	public static int leftStarShift(boolean favoritesTab) {
		if (!isStarOnLeft()
			|| !isEnabled()
			|| (starsHidden() && !favoritesTab)) {
			return 0;
		}
		return starSize() + ROW_STAR_GAP;
	}

	// 来源跳转子开关：收藏标签内点击名称跳回原标签。
	public static boolean sourceJumpEnabled() {
		return isEnabled() && TweakifyMod.config().general.favoriteSourceJump;
	}

	// 存档列表收藏子开关：关闭后不画存档星、不置顶、不阻止删除（收藏记录保留）。
	public static boolean worldFavoritesEnabled() {
		return isEnabled() && TweakifyMod.config().general.favoriteWorlds;
	}

	// 当前样式：配置尚未加载时按默认（文字星形）处理。
	public static FavoriteStarStyle selectedStyle() {
		TweakifyModConfig config = TweakifyMod.config();
		return FavoriteStarStyle.fromCode(config.general.favoriteStarStyle);
	}

	public static void draw(GuiGraphicsExtractor gui, int x, int y, boolean favorite, boolean hovered) {
		if (!isEnabled()) {
			return;
		}
		drawStar(gui, x, y, favorite, hovered, starSize());
	}

	// 只按当前收藏星样式与状态绘制，不检查收藏系统总开关。
	// 进度界面的固定按钮即使关闭收藏系统也应继续可用，但仍跟随所选外观。
	public static void drawStar(GuiGraphicsExtractor gui, int x, int y, boolean favorite, boolean hovered) {
		drawStar(gui, x, y, favorite, hovered, SIZE);
	}

	// 按指定尺寸绘制：背包槽位只有 16 像素，星标需要缩小到槽位左上角。
	// 样式（文字星形/纹理）与颜色仍跟随收藏星设置。
	public static void drawStarSized(GuiGraphicsExtractor gui, int x, int y, boolean favorite,
									 boolean hovered, int size) {
		drawStar(gui, x, y, favorite, hovered, Math.max(1, size));
	}

	private static void drawStar(GuiGraphicsExtractor gui, int x, int y, boolean favorite,
								 boolean hovered, int cellSize) {
		FavoriteStarStyle style = selectedStyle();
		if (style.usesGlyph()) {
			drawGlyph(gui, x, y, cellSize, favorite);
		} else {
			FavoriteStarStyle.State state;
			if (favorite) {
				state = hovered ? FavoriteStarStyle.State.HOVERED_FAVORITE : FavoriteStarStyle.State.FAVORITE;
			} else {
				state = hovered ? FavoriteStarStyle.State.HOVERED_EMPTY : FavoriteStarStyle.State.EMPTY;
			}
			blitScaled(gui, style, style.texture(state), x, y, cellSize);
		}
		if (hovered) {
			blitScaled(gui, style, style.texture(FavoriteStarStyle.State.FOCUSED_OUTLINE),
				x, y, cellSize);
		}
	}

	// 文字星形：按星标尺寸缩放 ★/☆，颜色来自已收藏/未收藏颜色子设置。
	private static void drawGlyph(GuiGraphicsExtractor gui, int x, int y, int cellSize, boolean favorite) {
		Font font = Minecraft.getInstance().font;
		String glyph = favorite ? FAVORITE_GLYPH : EMPTY_GLYPH;
		int color = favorite ? favoriteColor() : emptyColor();
		float scale = cellSize / (float) SIZE;
		float drawX = x + (cellSize - font.width(glyph) * scale) / 2.0f;
		float drawY = y + (cellSize - GLYPH_HEIGHT * scale) / 2.0f;
		Matrix3x2fStack pose = gui.pose();
		pose.pushMatrix();
		pose.translate(drawX, drawY);
		pose.scale(scale, scale);
		try {
			gui.text(font, glyph, 0, 0, color, true);
		} finally {
			pose.popMatrix();
		}
	}

	private static int favoriteColor() {
		return colorOrDefault(TweakifyMod.config().general.favoriteStarColor,
			TweakifyModConfig.DEFAULT_FAVORITE_STAR_COLOR);
	}

	private static int emptyColor() {
		return colorOrDefault(TweakifyMod.config().general.favoriteEmptyStarColor,
			TweakifyModConfig.DEFAULT_FAVORITE_EMPTY_STAR_COLOR);
	}

	private static int colorOrDefault(String value, String fallback) {
		Integer parsed = TweakifyModConfig.parseArgbColor(value);
		if (parsed == null) {
			parsed = TweakifyModConfig.parseArgbColor(fallback);
		}
		return parsed == null ? 0xFFFFFFFF : parsed;
	}

	// 纹理按 16px 为基准等比缩放并居中；默认尺寸下保持原像素 1:1。
	private static void blitScaled(GuiGraphicsExtractor gui, FavoriteStarStyle style,
								   Identifier texture, int x, int y, int cellSize) {
		int sourceWidth = style.textureWidth();
		int sourceHeight = style.textureHeight();
		float scale = cellSize / (float) SIZE;
		int width = Math.max(1, Math.round(sourceWidth * scale));
		int height = Math.max(1, Math.round(sourceHeight * scale));
		int drawX = x + (cellSize - width) / 2;
		int drawY = y + (cellSize - height) / 2;
		gui.blit(RenderPipelines.GUI_TEXTURED, texture, drawX, drawY, 0.0f, 0.0f,
			width, height, sourceWidth, sourceHeight, sourceWidth, sourceHeight);
	}

	// 存档行星标：贴在世界图标（contentX 起 32 宽）左侧，右边界不越过 contentX。
	public static int worldStarX(int rowLeft) {
		return rowLeft - starSize() - WORLD_STAR_GAP;
	}

	public static int worldStarY(int contentY) {
		return contentY + (WORLD_ICON_SIZE - starSize()) / 2;
	}

	// 配置行星标：贴在控件行最右侧按钮（重置/打开）右边，而不是行尾。
	static int rowStarX(int controlsRight) {
		return controlsRight + ROW_STAR_GAP;
	}

	// 左侧模式：星标固定在行首，标签与展开按钮由控件布局整体右移。
	public static int rowLeftStarX(int rowX) {
		return rowX + ROW_STAR_GAP;
	}

	// 星标右侧留白内放不下时返回 -1（不显示）：
	// 不再“夹到重置按钮上方”，避免视觉重叠并防止星标点击被重置按钮优先抢走。
	public static int starXIfFits(int controlsRight, int rowX, int rowWidth) {
		int size = starSize();
		int starX = rowStarX(controlsRight);
		int max = rowX + rowWidth - size - ROW_STAR_GAP;
		return starX <= max ? starX : -1;
	}

	public static int rowStarY(int rowY, int rowHeight) {
		return rowY + (rowHeight - starSize()) / 2;
	}

	public static boolean isOver(int mouseX, int mouseY, int x, int y) {
		int size = starSize();
		return mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size;
	}
}
