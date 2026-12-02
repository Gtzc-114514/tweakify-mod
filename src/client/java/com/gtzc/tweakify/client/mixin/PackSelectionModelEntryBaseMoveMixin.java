package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.client.state.MovablePackEntry;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.server.packs.repository.Pack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

/**
 * 资源包拖动排序（数据侧）：把当前条目一次挪到目标下标，并复用原版的列表刷新回调。
 *
 * <p>{@code move(delta)} 会重排它所在的那份 Pack 列表并触发 {@code onListChanged}，
 * 界面随后按新顺序重建条目；因此拖动预览阶段不能改模型，只在松手时调用一次。
 */
@Mixin(PackSelectionModel.EntryBase.class)
public abstract class PackSelectionModelEntryBaseMoveMixin implements MovablePackEntry {
	@Shadow
	@Final
	private Pack pack;

	@Shadow
	protected abstract List<Pack> getSelfList();

	@Shadow
	protected abstract void move(int direction);

	@Override
	public int tweakify$modelIndex() {
		return this.getSelfList().indexOf(this.pack);
	}

	@Override
	public void tweakify$moveTo(int targetIndex) {
		if (this.pack.isFixedPosition()) {
			return;
		}
		List<Pack> list = this.getSelfList();
		int from = list.indexOf(this.pack);
		if (from < 0) {
			return;
		}
		// 固定位置的包（原版包）必须留在末尾：目标下标只能落在它们之前。
		int lastMovable = list.size() - 1;
		while (lastMovable >= 0 && list.get(lastMovable).isFixedPosition()) {
			lastMovable--;
		}
		int target = Math.max(0, Math.min(lastMovable, targetIndex));
		if (target == from) {
			return;
		}
		this.move(target - from);
	}
}
