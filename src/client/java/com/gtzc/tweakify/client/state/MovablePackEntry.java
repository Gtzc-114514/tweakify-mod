package com.gtzc.tweakify.client.state;

/**
 * 可拖动资源包的数据侧能力：把某个已选择资源包移动到指定模型下标。
 *
 * <p>实现挂在 {@code PackSelectionModel.EntryBase} 上：模型列表中的每个条目
 * 都知道自己所在的 Pack 列表，移动后由原版回调刷新两个列表。
 */
public interface MovablePackEntry {
	// targetIndex 为模型列表下标（0 = 显示顺序最上面的资源包）。
	void tweakify$moveTo(int targetIndex);
}
