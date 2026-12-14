package com.gtzc.tweakify.config;

import com.gtzc.tweakify.util.AsyncFileWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 收藏夹存储：切换语义、跨重启持久化、坏文件回退与非字符串元素容错。
 *
 * <p>写盘与主配置共用后台队列，测试结束必须等待队列排空，避免后台任务在
 * @TempDir 清理后仍写文件。
 */
class FavoritesStorageTest {
	private static final long DRAIN_TIMEOUT_MILLIS = 15_000L;

	@TempDir
	Path tempDir;

	private Path file;

	@BeforeEach
	void setUp() {
		file = tempDir.resolve(FavoritesStorage.FILE_NAME);
		FavoritesStorage.resetForTest(file);
	}

	@AfterEach
	void tearDown() {
		AsyncFileWriter.drain(DRAIN_TIMEOUT_MILLIS);
		FavoritesStorage.clearForTest();
	}

	@Test
	void togglingConfigFavoriteAddsAndRemoves() {
		assertTrue(FavoritesStorage.toggleConfigFavorite("cameraMotion"), "first toggle should favorite");
		assertTrue(FavoritesStorage.isConfigFavorite("cameraMotion"));
		assertFalse(FavoritesStorage.toggleConfigFavorite("cameraMotion"), "second toggle should unfavorite");
		assertFalse(FavoritesStorage.isConfigFavorite("cameraMotion"));
		assertTrue(FavoritesStorage.configFavorites().isEmpty());
	}

	@Test
	void togglingWorldFavoriteIsIndependentFromConfigFavorites() {
		assertTrue(FavoritesStorage.toggleWorldFavorite("world"));
		assertTrue(FavoritesStorage.isWorldFavorite("world"));
		assertFalse(FavoritesStorage.isConfigFavorite("world"));
		assertFalse(FavoritesStorage.toggleWorldFavorite("world"), "second toggle should unfavorite");
		assertFalse(FavoritesStorage.isWorldFavorite("world"));
	}

	@Test
	void favoritesPersistAcrossReload() throws IOException {
		assertTrue(FavoritesStorage.toggleConfigFavorite("cameraMotion"));
		assertTrue(FavoritesStorage.toggleWorldFavorite("world"));
		FavoritesStorage.flushOnShutdown();

		// 模拟重启：清空内存后从同一文件重新加载。
		FavoritesStorage.resetForTest(file);
		assertTrue(FavoritesStorage.isConfigFavorite("cameraMotion"));
		assertTrue(FavoritesStorage.isWorldFavorite("world"));
	}

	@Test
	void jsonContainsBothLists() {
		assertTrue(FavoritesStorage.toggleConfigFavorite("cameraMotion"));
		assertTrue(FavoritesStorage.toggleWorldFavorite("world"));
		FavoritesStorage.setItemFavorite(3, "minecraft:diamond_sword", 1, "{}");
		String json = FavoritesStorage.toJson();
		assertTrue(json.contains("\"configs\""));
		assertTrue(json.contains("\"worlds\""));
		assertTrue(json.contains("\"items\""));
		assertTrue(json.contains("cameraMotion"));
		assertTrue(json.contains("world"));
		assertTrue(json.contains("minecraft:diamond_sword"));
	}

	@Test
	void itemFavoritesPersistAndValidateSlots() {
		FavoritesStorage.setItemFavorite(3, "minecraft:diamond_sword", 1, "{\"id\":\"minecraft:diamond_sword\"}");
		assertEquals("minecraft:diamond_sword", FavoritesStorage.itemFavorite(3).itemId());
		assertTrue(FavoritesStorage.isItemFavorite(3));
		// 越界槽位与空物品 ID 不写入：与 PlayerInventory 的非装备槽位范围一致。
		FavoritesStorage.setItemFavorite(FavoritesStorage.MAX_ITEM_FAVORITE_SLOT + 1, "minecraft:stone", 1, null);
		FavoritesStorage.setItemFavorite(-1, "minecraft:stone", 1, null);
		FavoritesStorage.setItemFavorite(4, "  ", 1, null);
		assertFalse(FavoritesStorage.isItemFavorite(4));

		FavoritesStorage.flushOnShutdown();
		FavoritesStorage.resetForTest(file);
		List<FavoritesStorage.ItemFavorite> reloaded = FavoritesStorage.itemFavorites();
		assertEquals(1, reloaded.size());
		assertEquals(new FavoritesStorage.ItemFavorite(3,
			"minecraft:diamond_sword", 1, "{\"id\":\"minecraft:diamond_sword\"}"), reloaded.get(0));

		FavoritesStorage.clearItemFavorite(3);
		assertTrue(FavoritesStorage.itemFavorites().isEmpty());
	}

	@Test
	void itemFavoriteSnapshotsRefreshOnMutationWithoutMutatingEarlierCopies() {
		assertTrue(FavoritesStorage.itemFavorites().isEmpty());
		FavoritesStorage.setItemFavorite(3, "minecraft:diamond_sword", 2, null);
		List<FavoritesStorage.ItemFavorite> first = FavoritesStorage.itemFavorites();
		assertEquals(1, first.size());
		assertEquals("minecraft:diamond_sword", FavoritesStorage.itemFavorite(3).itemId());
		FavoritesStorage.setItemFavorite(1, "minecraft:stone", 1, null);
		List<FavoritesStorage.ItemFavorite> second = FavoritesStorage.itemFavorites();
		assertEquals(1, first.size(), "earlier snapshot must not be mutated");
		assertEquals(List.of(1, 3), second.stream()
			.map(FavoritesStorage.ItemFavorite::slot).toList());
		assertEquals("minecraft:stone", FavoritesStorage.itemFavorite(1).itemId());

		FavoritesStorage.clearItemFavorite(3);
		assertFalse(FavoritesStorage.isItemFavorite(3));
		assertEquals(List.of(1), FavoritesStorage.itemFavorites().stream()
			.map(FavoritesStorage.ItemFavorite::slot).toList());
		assertEquals(2, second.size(), "earlier snapshot must not be mutated by clear");
	}

	@Test
	void itemFavoriteSnapshotsRebuildAfterReload() throws IOException {
		FavoritesStorage.setItemFavorite(4, "minecraft:bread", 5, null);
		FavoritesStorage.flushOnShutdown();
		FavoritesStorage.resetForTest(file);
		assertEquals("minecraft:bread", FavoritesStorage.itemFavorite(4).itemId());
		assertEquals(1, FavoritesStorage.itemFavorites().size());
	}

	@Test
	void invalidItemEntriesAreIgnored() throws IOException {
		Files.writeString(file, "{\"items\":[{\"slot\":-1,\"item\":\"minecraft:stone\"},"
			+ "{\"slot\":4,\"item\":\"\"},"
			+ "{\"slot\":5,\"item\":\"minecraft:stone\",\"count\":0},"
			+ "{\"slot\":\"x\",\"item\":\"minecraft:stone\"},42]}");
		List<FavoritesStorage.ItemFavorite> items = FavoritesStorage.itemFavorites();
		assertEquals(1, items.size());
		assertEquals(5, items.get(0).slot());
		// 数量下限为 1：0 或负数在读取时被夹紧。
		assertEquals(1, items.get(0).count());
	}

	@Test
	void brokenFileFallsBackToEmptyAndIsBackedUp() throws IOException {
		Files.writeString(file, "{not-json");
		assertFalse(FavoritesStorage.isConfigFavorite("cameraMotion"));
		assertTrue(FavoritesStorage.configFavorites().isEmpty());
		// 损坏文件被移到 .broken-<时间戳>，原路径留空等待下一次写盘。
		assertFalse(Files.exists(file));
		try (var files = Files.list(tempDir)) {
			assertTrue(files.anyMatch(path -> path.getFileName().toString()
				.startsWith(FavoritesStorage.FILE_NAME + ".broken-")));
		}
	}

	@Test
	void nonStringEntriesAreIgnored() throws IOException {
		Files.writeString(file,
			"{\"configs\":[\"cameraMotion\",1,true,null],\"worlds\":\"not-an-array\"}");
		assertEquals(List.of("cameraMotion"), FavoritesStorage.configFavorites());
		assertTrue(FavoritesStorage.worldFavorites().isEmpty());
	}

	@Test
	void retainWorldFavoritesDropsStaleIds() {
		assertTrue(FavoritesStorage.toggleWorldFavorite("a"));
		assertTrue(FavoritesStorage.toggleWorldFavorite("b"));
		assertTrue(FavoritesStorage.toggleWorldFavorite("c"));
		FavoritesStorage.retainWorldFavorites(List.of("b"));
		assertEquals(List.of("b"), FavoritesStorage.worldFavorites());
		// 第二次收敛：集合无变化时保持原样，也不会把不存在的存档加回来。
		FavoritesStorage.retainWorldFavorites(List.of("b", "d"));
		assertEquals(List.of("b"), FavoritesStorage.worldFavorites());
		assertFalse(FavoritesStorage.isWorldFavorite("d"));
	}

	@Test
	void blankNamesAreIgnored() {
		assertFalse(FavoritesStorage.toggleConfigFavorite("  "));
		assertFalse(FavoritesStorage.toggleWorldFavorite(null));
		assertTrue(FavoritesStorage.configFavorites().isEmpty());
		assertTrue(FavoritesStorage.worldFavorites().isEmpty());
	}
}
