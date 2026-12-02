package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 更好的聊天框装饰渲染：在每条可见消息左侧绘制接收时间与玩家头像。
 *
 * <p>坐标与原版聊天渲染一致（聊天缩放 + 左移 4 像素的坐标系），
 * 文本本身由 {@code ChatGraphicsAccess} 的注入点右移同样的装饰宽度；
 * 透明度沿用原版消息淡出曲线，完全淡出的行不再绘制。
 */
public final class ChatDecorRenderer {
	// 时间戳颜色：比消息文字稍暗，避免与正文混淆。
	private static final int TIMESTAMP_RGB = 0x9A9A9A;
	// 同一帧内同一发送者只查一次玩家列表与皮肤：渲染线程专用，每帧清空复用。
	// 用原始对象哈希表：clear() 只清内容不释放桶数组，重填时不再每帧分配节点/表。
	private static final Map<UUID, PlayerSkin> FRAME_SKINS = new Object2ObjectOpenHashMap<>();

	private ChatDecorRenderer() {
	}

	public static void render(GuiGraphicsExtractor graphics, Font font, List<GuiMessage.Line> lines, int scroll,
			int perPage, ChatComponent.DisplayMode mode) {
		// 每帧清空：即使本帧提前返回，也不让上一帧的皮肤引用跨帧滞留。
		FRAME_SKINS.clear();
		FunctionConfig functions = TweakifyMod.config().functions;
		if (!functions.betterChat || (!functions.chatTimestamp && !functions.chatHeads) || lines.isEmpty()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		double scale = minecraft.options.chatScale().get();
		if (scale <= 0.0) {
			return;
		}
		int visible = Math.min(lines.size() - scroll, perPage);
		if (visible <= 0) {
			return;
		}
		int entryHeight = (int) (9.0 * (minecraft.options.chatLineSpacing().get() + 1.0));
		int chatBottom = ChatBetterState.chatBottom(graphics.guiHeight(), scale,
			ChatBetterState.chatRaise(functions));
		int guiTicks = minecraft.gui.hud.getGuiTicks();
		float textOpacity = (float) (minecraft.options.chatOpacity().get() * 0.9 + 0.1);
		boolean full = ChatBetterState.isFullFormat(functions.chatTimestampFormat);
		int timestampWidth = functions.chatTimestamp
			? ChatBetterState.timestampWidth(font, full) : 0;
		boolean heads = functions.chatHeads;
		// 每帧一次：时区检查与语言变化后的时间戳字形缓存失效。
		ChatBetterState.beginFrame();

		graphics.pose().pushMatrix();
		try {
			graphics.pose().scale((float) scale, (float) scale);
			graphics.pose().translate(4.0F, 0.0F);
			for (int index = visible - 1; index >= 0; index--) {
				GuiMessage.Line line = lines.get(index + scroll);
				float alpha = ChatFadeBar.barAlpha(guiTicks - line.addedTime(), mode.foreground) * textOpacity;
				if (alpha <= 1.0e-4F) {
					continue;
				}
				int entryBottom = chatBottom - index * entryHeight;
				// 默认行距下文字占满 [entryBottom-8, entryBottom]。
				int textTop = entryBottom - 8;
				GuiMessage message = line.parent();
				// 从背景左缘内边距开始，避开原版左侧的聊天标记竖条（-4 ~ -2）。
				int x = 0;
				if (functions.chatTimestamp) {
					FormattedCharSequence timestamp = ChatBetterState.timestampSequence(message, full);
					if (timestamp != null) {
						graphics.text(font, timestamp, x, textTop, ARGB.color(alpha, TIMESTAMP_RGB));
					}
					x += timestampWidth + 2;
				}
				if (heads) {
					UUID sender = ChatBetterState.senderOf(message);
					PlayerSkin skin;
					if (sender == null) {
						skin = null;
					} else if (FRAME_SKINS.containsKey(sender)) {
						skin = FRAME_SKINS.get(sender);
					} else {
						skin = ChatBetterState.skinOf(sender);
						FRAME_SKINS.put(sender, skin);
					}
					if (skin != null) {
						PlayerFaceExtractor.extractRenderState(graphics, skin, x, textTop,
							ChatBetterState.HEAD_SIZE);
					}
				}
			}
		} finally {
			graphics.pose().popMatrix();
		}
	}
}
