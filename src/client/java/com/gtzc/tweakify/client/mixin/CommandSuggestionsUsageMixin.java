package com.gtzc.tweakify.client.mixin;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.state.CommandUsageHints;
import com.gtzc.tweakify.config.FunctionConfig;
import com.gtzc.tweakify.config.TweakifyModConfig;
import com.gtzc.tweakify.util.HookProbe;
import com.mojang.brigadier.suggestion.Suggestion;
import fi.dy.masa.malilib.util.GuiUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 更好的指令了解：在命令补全窗口每条建议的右侧显示该指令的用法参数。
 *
 * <p>在原版绘制完整个补全列表后叠加：逐可见行取 Brigadier smart usage，
 * 右对齐到列表右边缘，空间不足时按可用宽度截断并加省略号；
 * 只对指令/子指令名建议生效，参数建议不显示。
 * 注入失败时由探针记录，功能退回原版。
 */
@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
public class CommandSuggestionsUsageMixin {
	// 用法列的目标宽度（像素）：加宽补全弹窗，给右侧用法留出空间。
	@Unique
	private static final int USAGE_COLUMN_WIDTH = 110;

	@Unique
	private static final AtomicBoolean TWEAKIFY$COMMAND_USAGE_PROBE = new AtomicBoolean();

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

	// 弹窗在原版按最长建议文本定宽，右侧没有剩余空间：有用法提示时补一块预算，
	// 只在建议重建时执行一次；没有任一提示时保持原版宽度，避免参数补全留白。
	@Inject(method = "<init>", at = @At("RETURN"))
	private void tweakify$widenForUsageHints(CallbackInfo ci) {
		FunctionConfig functions = TweakifyMod.config().functions;
		if (!functions.commandUsageHint) {
			return;
		}
		boolean hasUsage = false;
		for (Suggestion suggestion : this.suggestionList) {
			if (CommandUsageHints.hintFor(suggestion.apply(this.originalContents),
				functions.commandUsageHintSubcommands) != null) {
				hasUsage = true;
				break;
			}
		}
		if (!hasUsage) {
			return;
		}
		int screenRight = GuiUtils.getScaledWindowWidth();
		int extra = Math.min(USAGE_COLUMN_WIDTH, screenRight - (this.rect.getX() + this.rect.getWidth()));
		if (extra > 0) {
			this.rect.setWidth(this.rect.getWidth() + extra);
		}
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
	private void tweakify$drawUsageHints(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
		HookProbe.markOnce(TWEAKIFY$COMMAND_USAGE_PROBE, "commandUsageHint");
		FunctionConfig functions = TweakifyMod.config().functions;
		if (!functions.commandUsageHint) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int lineHeight = CommandSuggestions.LINE_HEIGHT;
		int rows = Math.min(this.suggestionList.size() - this.offset, this.rect.getHeight() / lineHeight);
		for (int row = 0; row < rows; row++) {
			int index = this.offset + row;
			Suggestion suggestion = this.suggestionList.get(index);
			String usage = CommandUsageHints.hintFor(suggestion.apply(this.originalContents),
				functions.commandUsageHintSubcommands);
			if (usage == null || usage.isEmpty()) {
				continue;
			}
			int textX = this.rect.getX() + 1;
			int y = this.rect.getY() + 2 + row * lineHeight;
			int suggestionRight = textX + font.width(suggestion.getText());
			int rightEdge = this.rect.getX() + this.rect.getWidth() - 2;
			int available = rightEdge - suggestionRight - 6;
			if (available < 16) {
				continue;
			}
			String shown = fit(font, usage, available);
			if (shown.isEmpty()) {
				continue;
			}
			int color = index == this.current ? 0xFFC8C8C8 : 0xFF8A8A8A;
			graphics.text(font, shown, rightEdge - font.width(shown), y, color);
		}
	}

	// 按可用像素宽度截断，超出时以省略号结尾。
	@Unique
	private static String fit(Font font, String usage, int available) {
		String ellipsis = "…";
		if (font.width(usage) <= available) {
			return usage;
		}
		int budget = available - font.width(ellipsis);
		if (budget <= 0) {
			return "";
		}
		return font.plainSubstrByWidth(usage, budget) + ellipsis;
	}
}
