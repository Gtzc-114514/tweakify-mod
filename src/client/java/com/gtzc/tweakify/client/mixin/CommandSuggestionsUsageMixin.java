package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.CommandAnnotationLayout;
import com.gtzc.tweakify.client.state.CommandAnnotationRenderer;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.util.HookProbe;
import com.mojang.brigadier.Message;
import com.mojang.brigadier.suggestion.Suggestion;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的指令了解（候选行渲染）：用自定义绘制替换原版补全列表的文本绘制，
 * 统一处理「指令用途」右侧用法提示与「指令注释」中英双语候选 / 自定义样式；
 * 指令注释开启时隐藏原版候选悬停提示，Tab 仍补全原始内容。
 */
@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
public class CommandSuggestionsUsageMixin {
	@Unique
	private static final AtomicBoolean TWEAKIFY$COMMAND_USAGE_PROBE = new AtomicBoolean();
	@Unique
	private static final AtomicBoolean TWEAKIFY$COMMAND_ANNOTATION_TOOLTIP_PROBE = new AtomicBoolean();

	@Shadow
	@Final
	private String originalContents;

	@Shadow
	@Final
	private List<Suggestion> suggestionList;

	@Shadow
	private int offset;

	@Shadow
	private int current;

	@Shadow
	@Final
	private Rect2i rect;

	@Shadow
	@Final
	private CommandSuggestions this$0;

	// 替换单行建议文本的绘制调用：按当前配置绘制双语或用法信息；行号由 y 坐标反推。
	@Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text("
			+ "Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"), require = 0)
	private void tweakify$drawSuggestionRow(GuiGraphicsExtractor graphics, Font font, String text, int x, int y,
			int color) {
		HookProbe.markOnce(TWEAKIFY$COMMAND_USAGE_PROBE, "commandUsageHint");
		FunctionConfig functions = TweakifyMod.config().functions;
		int row = Math.max(0, (y - (this.rect.getY() + 2)) / 12);
		int index = this.offset + row;
		if (!functions.betterCommandHints || index < 0 || index >= this.suggestionList.size()) {
			graphics.text(font, text, x, y, color);
			return;
		}
		Suggestion suggestion = this.suggestionList.get(index);
		CommandAnnotationLayout layout = ((CommandAnnotationLayout.Owner) (Object) this.this$0)
			.tweakify$getCommandAnnotationLayout();
		CommandAnnotationRenderer.drawSuggestion(graphics, font, suggestion, text, x, y, color,
			index == this.current, this.originalContents, this.rect.getX() + this.rect.getWidth() - 2,
			layout, functions);
	}

	// 指令注释开启后隐藏候选旁的悬停提示（参考实现行为）。
	@Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lcom/mojang/brigadier/suggestion/Suggestion;getTooltip()Lcom/mojang/brigadier/Message;"),
		require = 0)
	private Message tweakify$hideAnnotationTooltip(Suggestion suggestion) {
		HookProbe.markOnce(TWEAKIFY$COMMAND_ANNOTATION_TOOLTIP_PROBE, "commandAnnotationTooltip");
		FunctionConfig functions = TweakifyMod.config().functions;
		if (functions.betterCommandHints && functions.commandAnnotation) {
			return null;
		}
		return suggestion.getTooltip();
	}
}
