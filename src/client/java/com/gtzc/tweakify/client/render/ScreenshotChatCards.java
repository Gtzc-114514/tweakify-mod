package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.FormattedCharSequence;

import java.io.File;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 截图聊天卡片：登记缩略图、聊天文本与删除/打开文件夹操作。
 */
public final class ScreenshotChatCards {
	public static final int THUMB_WIDTH = 16;
	public static final int THUMB_HEIGHT = 9;
	private static final String MARKER_PREFIX = "tweakify:screenshot:";
	/** 卡片占位缩进：4 个空格 = 16px，与缩略图宽度一致。 */
	private static final String INDENT = "    ";
	private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static final int MAX_CARDS = 100;
	private static final AtomicInteger NEXT_ID = new AtomicInteger(1);
	private static final Map<Integer, Card> CARDS_BY_ID = new LinkedHashMap<>();
	// 每行扫描的复用状态：聊天行每帧都会回调，不能为每行分配数组与捕获 lambda。
	// 仅渲染线程访问，不需要同步。
	private static final LineScan SCAN = new LineScan();
	private static final FormattedCharSink LINE_SINK =
		(index, style, codepoint) -> SCAN.accept(style, codepoint);
	// 空格宽度（卡片占位用空格）：按字体实例缓存，避免逐字符测宽。
	private static Font cachedSpaceFont;
	private static int cachedSpaceWidth;

	private ScreenshotChatCards() {
	}

	private record Card(int id, String fileName, File file, Identifier texture) {
	}

	static void add(File file, int[] thumbnailPixels, int blockX, int blockY, int blockZ) {
		Minecraft client = Minecraft.getInstance();
		NativeImage thumbnail = new NativeImage(
			NativeImage.Format.RGBA, THUMB_WIDTH, THUMB_HEIGHT, false);
		for (int y = 0; y < THUMB_HEIGHT; y++) {
			for (int x = 0; x < THUMB_WIDTH; x++) {
				thumbnail.setPixel(x, y, thumbnailPixels[y * THUMB_WIDTH + x]);
			}
		}
		if (client.gui == null || client.gui.hud == null) {
			thumbnail.close();
			return;
		}
		int id = NEXT_ID.getAndIncrement();
		Identifier textureId = Identifier.fromNamespaceAndPath(
			TweakifyMod.MOD_ID, "screenshots/" + id);
		DynamicTexture texture = new DynamicTexture(
			() -> "tweakify screenshot " + id, thumbnail);
		client.getTextureManager().register(textureId, texture);
		texture.upload();
		Card card = new Card(id, file.getName(), file, textureId);
		CARDS_BY_ID.put(id, card);
		while (CARDS_BY_ID.size() > MAX_CARDS) {
			Card oldest = CARDS_BY_ID.values().iterator().next();
			CARDS_BY_ID.remove(oldest.id());
			client.getTextureManager().release(oldest.texture());
		}

		String coords = blockY == Integer.MIN_VALUE
			? "~ ~ ~" : "(" + blockX + ", " + blockY + ", " + blockZ + ")";
		ClickEvent.OpenFile openFolder = new ClickEvent.OpenFile(file.getParentFile());
		String marker = MARKER_PREFIX + id;
		// 布局：第一行是可点击的截图信息，第二行左边占位画缩略图，右侧是时间与坐标。
		// 第二行必须带实际文本：纯空格行会被 StringSplitter 裁掉，卡片就无处可画。
		MutableComponent info = Component.translatable("tweakify-mod.chat.screenshot.label")
			.withStyle(style -> style
				.withColor(ChatFormatting.GRAY)
				.withClickEvent(openFolder))
			.append(Component.literal(card.fileName())
				.withStyle(style -> style
					.withColor(ChatFormatting.WHITE)
					.withUnderlined(true)
					.withClickEvent(openFolder)))
			.append(Component.literal(" "))
			.append(Component.translatable("tweakify-mod.chat.screenshot.delete")
				.withStyle(style -> style
					.withColor(ChatFormatting.RED)
					.withClickEvent(new ClickEvent.RunCommand(
						"/tweakify_screenshot delete " + id))));
		MutableComponent text = info
			.append(Component.literal("\n"))
			.append(Component.literal(INDENT)
				.withStyle(style -> style
					.withInsertion(marker)
					.withClickEvent(openFolder)))
			.append(Component.literal(" " + LocalTime.now().format(TIME_FORMAT) + " " + coords)
				.withStyle(ChatFormatting.GRAY));
		client.gui.hud.getChat().addClientSystemMessage(text);
	}

	// 在 marker 覆盖的占位区（卡片行的行首缩进后）绘制缩略图。
	public static void render(GuiGraphicsExtractor graphics, int y, float alpha,
							FormattedCharSequence content) {
		// 没有登记过卡片时直接返回：这是绝大多数会话的常态，避免逐行扫描字形。
		if (CARDS_BY_ID.isEmpty() || alpha < 0.05f) {
			return;
		}
		LineScan scan = SCAN;
		scan.reset();
		content.accept(LINE_SINK);
		Card card = CARDS_BY_ID.get(scan.cardId);
		if (card == null || scan.endX <= scan.startX) {
			return;
		}
		int width = scan.endX - scan.startX;
		int height = Math.max(1, Math.round(THUMB_HEIGHT * width / (float) THUMB_WIDTH));
		// 卡片行与 9px 行高居中对齐（卡片宽度等于占位宽度时正好占满一行）。
		int top = y + Math.max(0, (9 - height) / 2);
		graphics.blit(card.texture(), scan.startX, top, scan.endX, top + height,
			0.0f, 1.0f, 0.0f, 1.0f);
	}

	// 单行扫描状态：只记录首个 marker 占位区与卡片 ID；行首只允许空格缩进。
	private static final class LineScan {
		private int cardId;
		private int startX;
		private int endX;
		private int cursor;
		private boolean found;

		private void reset() {
			this.cardId = -1;
			this.startX = 0;
			this.endX = 0;
			this.cursor = 0;
			this.found = false;
		}

		private boolean accept(Style style, int codepoint) {
			String insertion = style.getInsertion();
			if (insertion != null && insertion.startsWith(MARKER_PREFIX)) {
				if (!this.found) {
					this.found = true;
					this.startX = this.cursor;
					this.cardId = parseCardId(insertion);
				}
				this.cursor += characterWidth(codepoint);
				this.endX = this.cursor;
				return true;
			}
			if (this.found) {
				return false;
			}
			// marker 前只允许行首缩进（续行的 1 格空格），不是卡片行就提前退出。
			if (codepoint != ' ') {
				return false;
			}
			this.cursor += characterWidth(codepoint);
			return true;
		}
	}

	// 单个字形宽度：占位区只有空格，按字体缓存；其它字形走原版测量（仅真实卡片行命中）。
	private static int characterWidth(int codepoint) {
		Font font = Minecraft.getInstance().font;
		if (font == null) {
			return 0;
		}
		if (codepoint == ' ') {
			if (font != cachedSpaceFont) {
				cachedSpaceFont = font;
				cachedSpaceWidth = font.width(" ");
			}
			return cachedSpaceWidth;
		}
		return font.width(Character.toString(codepoint));
	}

	public static boolean delete(int id) {
		Card card = CARDS_BY_ID.get(id);
		if (card == null) {
			return false;
		}
		Minecraft client = Minecraft.getInstance();
		if (card.file().exists() && !card.file().delete()) {
			client.gui.hud.getChat().addClientSystemMessage(Component.translatable(
				"tweakify-mod.chat.screenshot.deleteFailed", card.fileName()));
			return false;
		}
		CARDS_BY_ID.remove(id);
		client.getTextureManager().release(card.texture());
		client.gui.hud.getChat().addClientSystemMessage(Component.translatable(
			"tweakify-mod.chat.screenshot.deleted", card.fileName()));
		return true;
	}

	public static void clear() {
		for (Card card : CARDS_BY_ID.values()) {
			Minecraft.getInstance().getTextureManager().release(card.texture());
		}
		CARDS_BY_ID.clear();
	}

	// 用不可见的 insertion 标记定位卡片，避免解析本地化文案。
	private static int parseCardId(String insertion) {
		try {
			return Integer.parseInt(insertion.substring(MARKER_PREFIX.length()));
		} catch (NumberFormatException ignored) {
			return -1;
		}
	}
}
