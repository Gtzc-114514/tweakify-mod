package com.gtzc.tweakify.client.state;

/**
 * 可拖动资源包的数据侧能力：把某个资源包条目移动到其所属模型列表的指定下标。
 *
 * <p>实现挂在 {@code PackSelectionModel.EntryBase} 上：模型列表中的每个条目
 * 都知道自己所在的 Pack 列表，移动后由原版回调刷新两个列表。
 */
public interface MovablePackEntry {
	// targetIndex 为模型列表下标（0 = 显示顺序最上）。
	void tweakify$moveTo(int targetIndex);

	// 当前条目在所属模型列表中的下标。搜索过滤时可见下标与模型下标不再一一对应，
	// 落点需要先换算成模型下标再提交。
	int tweakify$modelIndex();
}
