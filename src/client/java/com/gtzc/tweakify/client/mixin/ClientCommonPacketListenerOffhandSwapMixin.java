package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ItemFavoriteService;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 收藏锁定：阻止游戏内 F（与副手交换）绕过界面层锁定。
 *
 * <p>26.3 的 F 键在 {@code Minecraft.handleKeybinds} 里直接发送
 * {@code ServerboundPlayerActionPacket(SWAP_ITEM_WITH_OFFHAND)}，不经过 slotClicked
 * 或 MultiPlayerGameMode.dropItem，只能在客户端发包入口统一拦截。
 * 容器界面里的 F 走 slotClicked(SWAP, 40)，由界面侧的锁定判定处理。
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public class ClientCommonPacketListenerOffhandSwapMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$ITEM_FAVORITE_OFFHAND_PROBE = new AtomicBoolean();

	@Inject(method = "send", at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$blockLockedOffhandSwap(Packet<?> packet, CallbackInfo ci) {
		// 探针放在首行：功能关闭时也要能确认注入点存活。
		HookProbe.markOnce(TWEAKIFY$ITEM_FAVORITE_OFFHAND_PROBE, "itemFavoriteOffhandSwap");
		if (packet instanceof ServerboundPlayerActionPacket action
			&& action.getAction() == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND
			&& ItemFavoriteService.isSelectedSlotLocked()) {
			ci.cancel();
		}
	}
}
