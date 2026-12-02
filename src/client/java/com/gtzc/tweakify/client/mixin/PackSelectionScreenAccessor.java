package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.ResourcePackCompatibilityTargets;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.nio.file.Path;

/**
 * 读取资源包/数据包选择界面的目录与搜索框，用于区分 resourcepacks 与 datapacks，
 * 并让拖动排序在搜索过滤生效时暂不接管指针。
 */
@Mixin(PackSelectionScreen.class)
public interface PackSelectionScreenAccessor {
	@Accessor(ResourcePackCompatibilityTargets.SCREEN_PACK_DIR_FIELD)
	Path tweakify$getPackDir();

	@Accessor("search")
	EditBox tweakify$getSearch();
}
