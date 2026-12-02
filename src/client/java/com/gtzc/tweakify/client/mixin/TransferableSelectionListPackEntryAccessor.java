package com.gtzc.tweakify.client.mixin;

import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读取资源包条目对应的模型对象，用于判断是否已选择、是否固定位置与前后顺序。
 */
@Mixin(TransferableSelectionList.PackEntry.class)
public interface TransferableSelectionListPackEntryAccessor {
	@Accessor("pack")
	PackSelectionModel.Entry tweakify$getPack();
}
