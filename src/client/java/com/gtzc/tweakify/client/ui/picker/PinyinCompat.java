package com.gtzc.tweakify.client.ui.picker;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * 可选的拼音搜索桥：安装 JustEnoughCharacters 时用它的公共工具类匹配中文译名，
 * 未安装或接口变化时自动退化为不匹配，不产生硬依赖与私有反射。
 */
final class PinyinCompat {
	private static MethodHandle match = resolve();

	private PinyinCompat() {
	}

	private static MethodHandle resolve() {
		// 单元测试环境没有 FabricLoader 的模组列表：任何初始化失败都退化为不匹配。
		try {
			if (!FabricLoader.getInstance().isModLoaded("jecharacters")) {
				return null;
			}
			Class<?> type = Class.forName("me.towdium.jecharacters.utils.Match");
			return MethodHandles.publicLookup().findStatic(type, "contains",
					MethodType.methodType(boolean.class, String.class, CharSequence.class))
				.asType(MethodType.methodType(boolean.class, String.class, String.class));
		} catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
			return null;
		}
	}

	static boolean contains(String name, String query) {
		if (match == null || query.isEmpty()) {
			return false;
		}
		try {
			return (boolean) match.invokeExact(name, query);
		} catch (RuntimeException | LinkageError exception) {
			match = null;
			return false;
		} catch (Error error) {
			throw error;
		} catch (Throwable throwable) {
			match = null;
			return false;
		}
	}
}
