package com.gtzc.tweakify.client.state;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 断线清理调度：客户端线程立即执行、其它线程只登记并在排空时执行一次，
 * 以及入队任务被丢弃（模拟 dropAllTasks）时由后续排空补执行。
 */
class DisconnectCleanupSchedulerTest {
	@Test
	void requestOnClientThreadRunsImmediatelyWithoutScheduling() {
		AtomicInteger runs = new AtomicInteger();
		AtomicInteger scheduled = new AtomicInteger();
		DisconnectCleanupScheduler scheduler = new DisconnectCleanupScheduler(runs::incrementAndGet);

		scheduler.request(true, scheduled::incrementAndGet);

		assertEquals(1, runs.get());
		assertEquals(0, scheduled.get());
		assertFalse(scheduler.isPending());
	}

	@Test
	void requestOnClientThreadClearsStalePendingMarker() {
		AtomicInteger runs = new AtomicInteger();
		DisconnectCleanupScheduler scheduler = new DisconnectCleanupScheduler(runs::incrementAndGet);

		// 模拟上一断线任务已入队但尚未执行；主线程直接清理后不应再重复执行。
		scheduler.request(false, () -> {
		});
		assertTrue(scheduler.isPending());
		scheduler.request(true, () -> {
		});

		assertEquals(1, runs.get());
		assertFalse(scheduler.isPending());
		assertFalse(scheduler.runPending());
		assertEquals(1, runs.get());
	}

	@Test
	void requestFromOtherThreadOnlyRegistersUntilDrained() {
		AtomicInteger runs = new AtomicInteger();
		AtomicInteger scheduled = new AtomicInteger();
		DisconnectCleanupScheduler scheduler = new DisconnectCleanupScheduler(runs::incrementAndGet);

		scheduler.request(false, scheduled::incrementAndGet);
		assertEquals(0, runs.get(), "非客户端线程不能直接执行清理");
		assertEquals(1, scheduled.get(), "必须安排一次客户端线程排空");
		assertTrue(scheduler.isPending());

		assertTrue(scheduler.runPending());
		assertEquals(1, runs.get());
		assertFalse(scheduler.isPending());
		assertFalse(scheduler.runPending(), "重复排空不应再次执行");
		assertEquals(1, runs.get());
	}

	@Test
	void droppedScheduledTaskIsRecoveredByNextRunPending() {
		AtomicInteger runs = new AtomicInteger();
		DisconnectCleanupScheduler scheduler = new DisconnectCleanupScheduler(runs::incrementAndGet);

		// schedule 不执行任何动作：模拟 client.execute 入队后被 dropAllTasks 清空。
		scheduler.request(false, () -> {
		});
		assertTrue(scheduler.isPending());
		assertTrue(scheduler.runPending(), "下一 tick / JOIN / 关闭排空应补执行被丢弃的清理");
		assertEquals(1, runs.get());
	}

	@Test
	void laterDisconnectRunsCleanupAgainAfterPreviousDrain() {
		AtomicInteger runs = new AtomicInteger();
		DisconnectCleanupScheduler scheduler = new DisconnectCleanupScheduler(runs::incrementAndGet);

		scheduler.request(false, () -> {
		});
		assertTrue(scheduler.runPending());
		scheduler.request(false, () -> {
		});
		assertTrue(scheduler.runPending());
		assertEquals(2, runs.get());
	}

	@Test
	void consecutiveRequestsBeforeDrainMergeIntoOneCleanup() {
		AtomicInteger runs = new AtomicInteger();
		AtomicInteger scheduled = new AtomicInteger();
		DisconnectCleanupScheduler scheduler = new DisconnectCleanupScheduler(runs::incrementAndGet);

		scheduler.request(false, scheduled::incrementAndGet);
		scheduler.request(false, scheduled::incrementAndGet);
		assertEquals(2, scheduled.get());
		assertEquals(0, runs.get());
		assertTrue(scheduler.runPending());
		assertEquals(1, runs.get(), "排空前多次请求只应执行一次清理");
		assertFalse(scheduler.runPending());
	}

	@Test
	void requestDuringCleanupIsPreservedForNextDrain() {
		AtomicInteger runs = new AtomicInteger();
		AtomicReference<DisconnectCleanupScheduler> holder = new AtomicReference<>();
		DisconnectCleanupScheduler scheduler = new DisconnectCleanupScheduler(() -> {
			if (runs.incrementAndGet() == 1) {
				// 清理执行期间又收到一次断线请求：标记不能被本次 CAS 吞掉。
				holder.get().request(false, () -> {
				});
			}
		});
		holder.set(scheduler);

		scheduler.request(false, () -> {
		});
		assertTrue(scheduler.runPending());
		assertTrue(scheduler.isPending(), "清理期间的新请求必须保留待清理标记");
		assertTrue(scheduler.runPending());
		assertEquals(2, runs.get());
		assertFalse(scheduler.isPending());
	}

	@Test
	void drainBetweenRegisterAndScheduledExecutionRunsCleanupOnce() throws InterruptedException {
		AtomicInteger runs = new AtomicInteger();
		DisconnectCleanupScheduler scheduler = new DisconnectCleanupScheduler(runs::incrementAndGet);
		CountDownLatch scheduled = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		Thread eventThread = new Thread(() -> scheduler.request(false, () -> {
			scheduled.countDown();
			try {
				release.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}), "disconnect-event-test");
		eventThread.start();
		try {
			assertTrue(scheduled.await(2, TimeUnit.SECONDS));
			// 模拟客户端线程在 execute 任务真正执行前先排空（例如 tick 边界）。
			assertTrue(scheduler.runPending());
		} finally {
			release.countDown();
			eventThread.join(2_000L);
		}
		assertFalse(scheduler.runPending(), "迟到的 execute 任务不能重复执行清理");
		assertEquals(1, runs.get());
	}
}
