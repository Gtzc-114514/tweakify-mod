package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ItemFavoriteService;
import com.gtzc.tweakify.util.HookProbe;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 背包物品收藏（普通容器界面）：Ctrl+右键切换收藏，已收藏槽位拦截一切点击。
 *
 * <p>拦截点在 {@code slotClicked} 的最前面：左键/右键拿取、Shift 快速移动、数字键交换、
 * 拖拽分配与丢弃都会汇总到这里，因此只处理这一处就能保证收藏物品无法被移动。
 * 数字键交换（SWAP）的另一方是快捷栏槽，不在被点击槽上，需要额外按目标下标判定。
 * 创造模式物品栏覆写了 {@code slotClicked}，由单独的 Mixin 处理。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenItemFavoriteMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$ITEM_FAVORITE_CLICK_PROBE = new AtomicBoolean();

	// 26.3 同时存在 MouseButtonEvent 与 int 按钮两个同名重载，必须写全描述符，
	// 否则 Mixin 会尝试注入到事件版本并把 handler 参数判为不匹配。
	@Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private void tweakify$handleItemFavoriteClick(Slot slot, int slotId, int mouseButton,
												  ContainerInput type, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$ITEM_FAVORITE_CLICK_PROBE, "itemFavoriteSlotClick");
		// Ctrl+右键：切换收藏并消费本次点击（不触发原版拿起/放下）。
		if (ItemFavoriteService.handleFavoriteToggle(slot, mouseButton, type)) {
			ci.cancel();
			return;
		}
		// SWAP 的快捷栏目标槽不在被点击槽上（箱子槽按住 1–9）：目标槽被锁定时一并拦截。
		if (type == ContainerInput.SWAP && mouseButton >= 0 && mouseButton <= 8
			&& ItemFavoriteService.isLockedSlotIndex(mouseButton)) {
			ci.cancel();
			return;
		}
		// 双击收集的目标是光标栈（双击空槽时被点击槽为空）：按光标物品判定。
		if (type == ContainerInput.PICKUP_ALL) {
			AbstractContainerMenu menu = ((AbstractContainerScreen<?>) (Object) this).getMenu();
			if (ItemFavoriteService.shouldBlockPickupAll(menu.getCarried())) {
				ci.cancel();
				return;
			}
		}
		if (ItemFavoriteService.shouldBlockClick(slot)) {
			ci.cancel();
		}
	}
}
