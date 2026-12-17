package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.ChatBetterState;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import com.gtzc.tweakify.util.HookProbe;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的聊天框（消息侧）：连续重复消息压缩、接收时间与发送者记录、历史数量上限、
 * 换行宽度让出左侧装饰列。
 *
 * <p>压缩在 {@code addMessage} 头部取消本次入列，把最新一条替换为带次数的版本并重建
 * 显示行；命令方块等来源的连续相同系统消息同样合并。
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentBetterChatMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_COMPACT_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_RECORD_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_HISTORY_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_DISPLAY_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_WRAP_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$CHAT_REFRESH_PROBE = new AtomicBoolean();

	@Shadow
	@Final
	private List<GuiMessage> allMessages;

	// 压缩：与最新一条内容（纯文本）和来源都相同时合并。
	@Inject(method = "addMessage", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$compactRepeats(Component content, MessageSignature signature, GuiMessageSource source,
			GuiMessageTag tag, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$CHAT_COMPACT_PROBE, "chatCompact");
		FunctionConfig functions = TweakifyMod.config().functions;
		if (!functions.betterChat || !functions.chatCompact || this.allMessages.isEmpty()) {
			return;
		}
		GuiMessage last = this.allMessages.get(0);
		// 与原始纯文本比较：最新一条可能已带 (Nx) 后缀，直接比 content 会让后续重复无法继续折叠。
		if (last.source() != source
			|| !ChatBetterState.baseTextOf(last).equals(content.getString())) {
			return;
		}
		int count = ChatBetterState.repeats(last) + 1;
		GuiMessage merged = new GuiMessage(last.addedTime(), ChatBetterState.compactedContent(last, count),
			last.signature(), last.source(), last.tag());
		this.allMessages.set(0, merged);
		ChatBetterState.migrate(last, merged, count);
		// 不在这里直接全量重建显示行：高频重复（如命令方块刷屏）合并到下一 tick 统一刷新。
		ChatBetterState.requestRefresh();
		ChatBetterState.consumePendingSenderForMessage(content, signature);
		ci.cancel();
	}

	// 每 tick 最多重建一次显示行：压缩次数再多也不会反复全量重算。
	@Inject(method = "tick", at = @At("HEAD"), require = 0)
	private void tweakify$flushPendingRefresh(CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$CHAT_REFRESH_PROBE, "chatCompactRefresh");
		if (ChatBetterState.consumeRefreshRequest()) {
			((ChatComponentAccessor) this).tweakify$refreshTrimmedMessages();
		}
	}

	// 记录接收时间与发送者（发送者由 ClientPacketListener 在聊天包处理前暂存）。
	@Inject(method = "addMessage", at = @At("RETURN"), require = 0)
	private void tweakify$recordState(Component content, MessageSignature signature, GuiMessageSource source,
			GuiMessageTag tag, CallbackInfo ci, @Local(ordinal = 0) GuiMessage message) {
		HookProbe.markOnce(TWEAKIFY$CHAT_RECORD_PROBE, "chatRecord");
		if (message == null) {
			return;
		}
		ChatBetterState.recordReceived(message);
		if (source == GuiMessageSource.PLAYER) {
			ChatBetterState.recordSender(message,
				ChatBetterState.consumePendingSenderForMessage(content, signature));
		}
	}

	// 清空聊天时释放全部状态。
	@Inject(method = "clearMessages", at = @At("HEAD"))
	private void tweakify$clearState(boolean clearHistory, CallbackInfo ci) {
		ChatBetterState.clear();
	}

	// 历史消息条数上限：替换原版固定的 100 条。
	@ModifyConstant(method = "addMessageToQueue", constant = @Constant(intValue = 100), require = 0)
	private int tweakify$messageLimit(int original) {
		HookProbe.markOnce(TWEAKIFY$CHAT_HISTORY_PROBE, "chatHistoryLimit");
		return tweakify$historyLimit(original);
	}

	// 显示行数上限：与历史条数同步放宽，滚动才能看到更早的消息。
	@ModifyConstant(method = "addMessageToDisplayQueue", constant = @Constant(intValue = 100), require = 0)
	private int tweakify$displayLineLimit(int original) {
		HookProbe.markOnce(TWEAKIFY$CHAT_DISPLAY_PROBE, "chatDisplayLineLimit");
		return tweakify$historyLimit(original);
	}

	// 原版私有渲染入口同时服务 HUD 与聊天界面的点击命中：只改这里的底部留白常量（原版 40），
	// 文字、背景、滚动条与点击区域会一起上移，不会出现“看得见点不到”。
	// 用常量注入而不是参数注入：公开重载与私有重载同名，按参数槽位定位会落在公开重载上。
	@ModifyConstant(method = "extractRenderState("
		+ "Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;"
		+ "IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
		constant = @Constant(intValue = 40))
	private int tweakify$raiseChatBottomMargin(int margin) {
		return margin + ChatBetterState.chatRaise(TweakifyMod.config().functions);
	}

	// 换行宽度减去左侧装饰列，避免右移后的文本溢出聊天背景。
	@ModifyVariable(method = "addMessageToDisplayQueue", at = @At("STORE"), index = 2, require = 0)
	private int tweakify$wrapWidth(int width) {
		HookProbe.markOnce(TWEAKIFY$CHAT_WRAP_PROBE, "chatWrapWidth");
		FunctionConfig functions = TweakifyMod.config().functions;
		if (!functions.betterChat) {
			return width;
		}
		int decor = ChatBetterState.computeDecorWidth(Minecraft.getInstance().font, functions);
		return Math.max(20, width - decor);
	}

	@Unique
	private static int tweakify$historyLimit(int original) {
		FunctionConfig functions = TweakifyMod.config().functions;
		if (!functions.betterChat) {
			return original;
		}
		return Math.max(TweakifyModConfig.MIN_CHAT_HISTORY_LIMIT,
			Math.min(TweakifyModConfig.MAX_CHAT_HISTORY_LIMIT, functions.chatHistoryLimit));
	}
}
