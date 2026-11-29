package com.gtzc.tweakify.client.render;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.HashMap;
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

	private ChatDecorRenderer() {
	}

	public static void render(GuiGraphicsExtractor graphics, Font font, List<GuiMessage.Line> lines, int scroll,
			int perPage, ChatComponent.DisplayMode mode) {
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
		int chatBottom = Mth.floor((float) (graphics.guiHeight() - 40) / (float) scale);
		int guiTicks = minecraft.gui.hud.getGuiTicks();
		float textOpacity = (float) (minecraft.options.chatOpacity().get() * 0.9 + 0.1);
		boolean full = ChatBetterState.isFullFormat(functions.chatTimestampFormat);
		int timestampWidth = functions.chatTimestamp
			? font.width(ChatBetterState.sampleTimestamp(full)) : 0;
		// 同一帧内同一发送者只查一次玩家列表与皮肤。
		Map<UUID, PlayerSkin> skinCache = functions.chatHeads ? new HashMap<>() : Map.of();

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
					String timestamp = ChatBetterState.timestampOf(message, full);
					if (timestamp != null) {
						graphics.text(font, timestamp, x, textTop, ARGB.color(alpha, TIMESTAMP_RGB));
					}
					x += timestampWidth + 2;
				}
				if (functions.chatHeads) {
					UUID sender = ChatBetterState.senderOf(message);
					PlayerSkin skin;
					if (sender == null) {
						skin = null;
					} else if (skinCache.containsKey(sender)) {
						skin = skinCache.get(sender);
					} else {
						skin = ChatBetterState.skinOf(sender);
						skinCache.put(sender, skin);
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
