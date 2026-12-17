package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.CommandAnnotationLayout;
import com.gtzc.tweakify.client.state.CommandAnnotationRenderer;
import com.gtzc.tweakify.client.state.CommandAnnotationSettings;
import com.gtzc.tweakify.client.state.CommandAnnotationUsageLabels;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.util.HookProbe;
import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的指令了解（补全列表测量侧）：在补全列表重建前按当前功能计算列宽与行数，
 * 并把指令注释的中文参数提示接入原版用法框（fillNodeUsage）。
 *
 * <p>宽度计算通过替换原版按建议文本测宽的调用注入；指令用途与指令注释都关闭时不改宽度。
 * 行数、列宽与用法翻译分别使用 require = 0 + 探针，目标方法被其他模组改写时降级。
 */
@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsAnnotationMixin implements CommandAnnotationLayout.Owner {
	@Unique
	private static final AtomicBoolean TWEAKIFY$COMMAND_ANNOTATION_LAYOUT_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$COMMAND_ANNOTATION_WIDTH_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$COMMAND_ANNOTATION_USAGE_PROBE = new AtomicBoolean();

	@Shadow
	@Final
	private EditBox input;

	@Shadow
	@Final
	private Font font;

	@Shadow
	@Final
	private Screen screen;

	@Shadow
	@Final
	@Mutable
	private int suggestionLineLimit;

	@Shadow
	private CompletableFuture<Suggestions> pendingSuggestions;

	@Unique
	private CommandAnnotationLayout tweakify$commandAnnotationLayout;
	@Unique
	private int tweakify$vanillaSuggestionLineLimit = -1;

	@Override
	public CommandAnnotationLayout tweakify$getCommandAnnotationLayout() {
		return this.tweakify$commandAnnotationLayout;
	}

	// 在 SuggestionsList 构造前计算列宽，并按指令注释行数档位更新行数上限。
	@Inject(method = "showSuggestions", at = @At("HEAD"), require = 0)
	private void tweakify$prepareCommandAnnotation(boolean tabComplete, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$COMMAND_ANNOTATION_LAYOUT_PROBE, "commandAnnotationLayout");
		this.tweakify$commandAnnotationLayout = null;
		// 每次重建补全列表前先恢复上次保存的原版行数上限，再按当前配置决定是否改写。
		if (this.tweakify$vanillaSuggestionLineLimit >= 0) {
			this.suggestionLineLimit = this.tweakify$vanillaSuggestionLineLimit;
			this.tweakify$vanillaSuggestionLineLimit = -1;
		}
		FunctionConfig functions = TweakifyMod.config().functions;
		if (!functions.betterCommandHints || this.pendingSuggestions == null
			|| !this.pendingSuggestions.isDone()) {
			return;
		}
		Suggestions suggestions;
		try {
			suggestions = this.pendingSuggestions.join();
		} catch (RuntimeException exception) {
			return;
		}
		if (suggestions == null || suggestions.isEmpty()) {
			return;
		}
		if (functions.commandAnnotation) {
			CommandAnnotationSettings settings = CommandAnnotationSettings.from(functions);
			if (this.tweakify$vanillaSuggestionLineLimit < 0) {
				this.tweakify$vanillaSuggestionLineLimit = this.suggestionLineLimit;
			}
			this.suggestionLineLimit = settings.suggestionRows(this.screen.height);
		}
		int available = Math.min(this.input.getInnerWidth(), this.screen.width - 6);
		this.tweakify$commandAnnotationLayout = CommandAnnotationRenderer.measure(this.font,
			suggestions.getList(), this.input.getValue(), available, functions);
	}

	// 替换原版按建议文本测宽：已有列宽快照时返回总宽度，让弹窗按内容加宽。
	@Redirect(method = "showSuggestions", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"), require = 0)
	private int tweakify$measureSuggestionWidth(Font font, String value) {
		HookProbe.markOnce(TWEAKIFY$COMMAND_ANNOTATION_WIDTH_PROBE, "commandAnnotationWidth");
		CommandAnnotationLayout layout = this.tweakify$commandAnnotationLayout;
		if (layout != null) {
			return layout.totalWidth();
		}
		return font.width(value);
	}

	// 原版用法框的中文参数提示：把 smart usage 里的 <targets> 等占位参数翻译成中文。
	@Redirect(method = "fillNodeUsage", at = @At(value = "INVOKE",
		target = "Ljava/util/Map$Entry;getValue()Ljava/lang/Object;"), require = 0)
	private Object tweakify$translateUsageValue(Map.Entry<?, ?> entry) {
		HookProbe.markOnce(TWEAKIFY$COMMAND_ANNOTATION_USAGE_PROBE, "commandAnnotationUsage");
		FunctionConfig functions = TweakifyMod.config().functions;
		Object value = entry.getValue();
		if (functions.betterCommandHints && functions.commandAnnotation && value instanceof String usage) {
			return CommandAnnotationUsageLabels.translate(usage);
		}
		return value;
	}
}
