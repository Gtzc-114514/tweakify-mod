package com.gtzc.tweakify.client.state;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 断线清理调度：把会话清理切回客户端线程，并保证即使入队任务被丢弃也能补执行。
 *
 * <p>Fabric 的 DISCONNECT 事件在断网时可能由 Netty 线程在 {@code channelInactive} 中触发；
 * 客户端主动断开时，{@code Minecraft.disconnect()} 又会调用 {@code dropAllTasks()} 清空
 * 刚入队的清理任务。这里用待清理标记 + 客户端 tick/JOIN 时的 {@link #runPending()}
 * 排空兜底，退出时由 CLIENT_STOPPING 同步清理：断线清理不会因入队任务被清空而丢失，
 * 重复排空不会重复执行。
 *
 * <p>清理动作是幂等的（重置会话缓存、释放纹理、恢复窗口），
 * 因此重复排空无副作用。
 */
public final class DisconnectCleanupScheduler {
	private final Runnable cleanup;
	private final AtomicBoolean pending = new AtomicBoolean();

	public DisconnectCleanupScheduler(Runnable cleanup) {
		this.cleanup = Objects.requireNonNull(cleanup, "cleanup");
	}

	// 请求一次断线清理：客户端线程直接执行并清除遗留标记；
	// 其它线程只登记待清理标记并调用 schedule 安排尽早的客户端线程执行。
	public void request(boolean onClientThread, Runnable schedule) {
		if (onClientThread) {
			// 主线程已经能安全清理，清掉之前可能被丢弃任务的标记，避免下一 tick 重复执行。
			this.pending.set(false);
			this.cleanup.run();
			return;
		}
		this.pending.set(true);
		schedule.run();
	}

	// 客户端线程排空：有未执行的断线清理请求时执行一次；重复调用无副作用。
	public boolean runPending() {
		if (!this.pending.compareAndSet(true, false)) {
			return false;
		}
		this.cleanup.run();
		return true;
	}

	// 是否有尚未执行的清理请求。
	public boolean isPending() {
		return this.pending.get();
	}
}
