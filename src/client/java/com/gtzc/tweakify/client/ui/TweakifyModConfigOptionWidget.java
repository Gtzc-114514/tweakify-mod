package com.gtzc.tweakify.client.ui;

import com.gtzc.tweakify.TweakifyMod;
import com.gtzc.tweakify.client.config.BlockOutlineWidthSliderCallback;
import com.gtzc.tweakify.client.config.FunctionConfigOptions;
import com.gtzc.tweakify.client.config.GeneralConfigOptions;
import com.gtzc.tweakify.client.config.SearchHighlightColor;
import com.gtzc.tweakify.client.config.TestingConfigOptions;
import com.gtzc.tweakify.client.mixin.EditBoxAccessor;
import com.gtzc.tweakify.client.render.FavoriteStarRenderer;
import com.gtzc.tweakify.client.state.LogCleanupState;
import com.gtzc.tweakify.config.FavoritesStorage;
import com.gtzc.tweakify.config.TweakifyModConfig;
import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.config.IConfigDouble;
import fi.dy.masa.malilib.config.IConfigSlider;
import fi.dy.masa.malilib.config.IConfigStringList;
import fi.dy.masa.malilib.config.gui.ConfigOptionListenerResetConfig;
import fi.dy.masa.malilib.gui.GuiConfigsBase;
import fi.dy.masa.malilib.gui.GuiTextFieldGeneric;
import fi.dy.masa.malilib.gui.button.ButtonBase;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.button.ConfigButtonStringList;
import fi.dy.masa.malilib.gui.interfaces.ISliderCallback;
import fi.dy.masa.malilib.gui.interfaces.IKeybindConfigGui;
import fi.dy.masa.malilib.gui.widgets.WidgetBase;
import fi.dy.masa.malilib.gui.widgets.WidgetConfigOption;
import fi.dy.masa.malilib.gui.widgets.WidgetHoverComponent;
import fi.dy.masa.malilib.gui.widgets.WidgetHoverInfo;
import fi.dy.masa.malilib.gui.widgets.WidgetLabel;
import fi.dy.masa.malilib.gui.widgets.WidgetListConfigOptionsBase;
import fi.dy.masa.malilib.gui.widgets.WidgetSlider;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.input.ScanCodes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 双层标签配置条目：左侧第一行显示本地化名称，第二行显示小号灰色英文配置键，
 * 条目整体加高，按钮等控件垂直居中，超宽配置键以省略号截断避免挤压按钮区域。
 * 搜索过滤生效时，命中关键词的部分改用高亮色绘制。
 */
public class TweakifyModConfigOptionWidget extends WidgetConfigOption {
	// 双层标签条目的统一高度（名称行 + 配置键行），紧凑布局避免条目间空隙过大。
	public static final int ENTRY_HEIGHT = 24;

	// 配置键第二行：不透明灰、缩放 0.75。
	private static final int KEY_COLOR = 0xFF808080;
	private static final float KEY_SCALE = 0.75f;

	// 高度 20 的按钮在条目中的垂直居中下移量。
	private static final int CONTROL_SHIFT = (ENTRY_HEIGHT - 20) / 2;

	// 配置键文字与按钮列之间的像素留白（按缩放后宽度计算）。
	private static final int KEY_MARGIN = 6;

	// 名称行由父类固定在 y + 8，配置键行紧随其后。
	private static final int KEY_LABEL_Y_OFFSET = 16;

	// 搜索高亮色：只给命中片段换色，其余文字保持原色，不引入额外背景色块。
	private static int highlightColor() {
		TweakifyModConfig config = TweakifyMod.config();
		return SearchHighlightColor.argbOf(config.general.searchHighlightColor);
	}

	// 树形缩进与展开按钮布局。
	public static final int INDENT_WIDTH = 10;
	public static final int EXPAND_BUTTON_WIDTH = 12;
	public static final int EXPAND_BUTTON_GAP = 4;
	public static final int LABEL_OFFSET = EXPAND_BUTTON_WIDTH + EXPAND_BUTTON_GAP;

	private final IConfigBase config;
	private final int labelWidth;
	private final int elementWidth;
	private final int labelShift;
	// 当前搜索过滤串（小写、| 分隔）；为空时不做高亮。
	private final String highlightFilter;

	public TweakifyModConfigOptionWidget(int x, int y, int width, int height, int configWidth,
									   int elementWidth, GuiConfigsBase.ConfigOptionWrapper wrapper, int index,
									   IKeybindConfigGui host, WidgetListConfigOptionsBase<?, ?> parent) {
		super(x, y, width, height, configWidth, elementWidth, wrapper, index, host, parent);
		this.config = wrapper.getConfig();
		this.labelWidth = configWidth;
		this.elementWidth = elementWidth;
		this.labelShift = this.computeLabelShift();
		this.highlightFilter = this.parent instanceof TweakifyModConfigListWidget list
			? list.searchHighlightFilter()
			: "";
		this.shiftNameLabel();
		this.replaceNameLabel();
		this.addExpandButton();
		this.centerControls();
		this.extendHoverArea();
		this.addKeyLabel();
		this.replaceStringListButton();
		this.addHighlightPresetButton();
		this.addProfileEditorButton();
		this.addLogCleanupButton();
		this.addFavoriteStar();
	}

	// 线宽滑块使用自定义回调，把 MaLiLib 默认的四位小数显示改成一位小数。
	@Override
	protected void addConfigSliderEntry(int x, int y, int resetX, int configWidth, int configHeight,
									   IConfigSlider config) {
		if (config != FunctionConfigOptions.BLOCK_OUTLINE_WIDTH
			|| !(config instanceof IConfigDouble doubleConfig)) {
			super.addConfigSliderEntry(x, y, resetX, configWidth, configHeight, config);
			return;
		}
		ButtonGeneric resetButton = this.createResetButton(resetX, y, config);
		ISliderCallback callback = new BlockOutlineWidthSliderCallback(doubleConfig, resetButton);
		WidgetSlider slider = new WidgetSlider(x, y, configWidth, configHeight, callback);
		ConfigOptionListenerResetConfig listener = new ConfigOptionListenerResetConfig(
			config, null, resetButton, null);
		this.addWidget(slider);
		this.addButton(resetButton, listener);
	}

	// 亚行平滑滚动时只平移已有控件：子控件坐标是绝对值，需要逐层跟随。
	// 相比每帧重建，这样不会重置控件内部状态（例如重新注册快捷键变更监听）。
	void shiftVertically(int deltaY) {
		if (deltaY == 0) {
			return;
		}
		this.setY(this.getY() + deltaY);
		for (WidgetBase widget : this.subWidgets) {
			widget.setY(widget.getY() + deltaY);
		}
		// 数字/文本输入框由 MaLiLib 单独持有（不在 subWidgets 里，也不随父控件移动），
		// 漏掉它时滚动后输入框会留在原行位置，与整行越滚越开。
		GuiTextFieldGeneric textField = this.textFieldWidget();
		if (textField != null && !this.subWidgets.contains(textField)) {
			textField.setY(textField.getY() + deltaY);
			// 外框坐标在 GuiTextFieldGeneric 的 shadow 字段里，而 EditBox 的文字坐标是
			// 私有缓存（textX/textY）：不重算就会出现“外框跟着动、数字留在原地”。
			((EditBoxAccessor) textField).tweakify$updateTextPosition();
		}
	}

	// 当前条目的输入框控件：非输入类配置为 null。
	private GuiTextFieldGeneric textFieldWidget() {
		return this.textField == null ? null : this.textField.textField();
	}

	// 缩进 + 展开按钮占位：所有行统一左移，保证子项名称与分组名称对齐。
	// 收藏星放在行首时，标签与展开按钮再右移一个星标的宽度，避免星标压住名称。
	private int computeLabelShift() {
		TweakifyModConfigScreen.NodeInfo info = TweakifyModConfigScreen.getNodeInfo(this.config);
		int depth = info == null ? 0 : info.depth();
		return depth * INDENT_WIDTH + LABEL_OFFSET
			+ FavoriteStarRenderer.leftStarShift(this.isFavoritesTab());
	}

	// 当前行是否处于收藏标签：收藏标签内星标始终保留，即使关闭了侧边星标。
	private boolean isFavoritesTab() {
		return this.host instanceof TweakifyModConfigScreen screen
			&& screen.currentTab() == TweakifyModConfigScreen.ConfigTab.FAVORITES;
	}

	// 父类把名称标签加在 this.x，这里按缩进向右平移。
	private void shiftNameLabel() {
		if (this.labelShift <= 0) {
			return;
		}
		for (WidgetBase widget : this.subWidgets) {
			if (widget instanceof WidgetLabel) {
				widget.setX(widget.getX() + this.labelShift);
			}
		}
	}

	// 有子节点的分组在左侧渲染纯文字 [+]/[-] 展开切换（不使用原版按钮框）。
	private void addExpandButton() {
		TweakifyModConfigScreen.NodeInfo info = TweakifyModConfigScreen.getNodeInfo(this.config);
		if (info == null || !info.hasChildren()) {
			return;
		}
		this.addWidget(new ExpandToggleWidget(
			this.x + FavoriteStarRenderer.leftStarShift(this.isFavoritesTab())
				+ info.depth() * INDENT_WIDTH,
			this.y + CONTROL_SHIFT, info.expanded(),
			() -> {
				if (this.host instanceof TweakifyModConfigScreen screen) {
					screen.toggleGroup(this.config.getName());
				}
			}));
	}

	// 将按钮等子控件下移，使它们在加高的条目中垂直居中。
	private void centerControls() {
		for (WidgetBase widget : this.subWidgets) {
			if (widget instanceof ButtonBase) {
				widget.setY(widget.getY() + CONTROL_SHIFT);
			}
		}
	}

	// 悬停提示区域覆盖整行，底部空白处也能看到配置说明。
	private void extendHoverArea() {
		for (WidgetBase widget : this.subWidgets) {
			if (widget instanceof WidgetHoverInfo || widget instanceof WidgetHoverComponent) {
				widget.setHeight(ENTRY_HEIGHT);
			}
		}
	}

	// 把 MaLiLib 默认的字符串列表按钮替换为自定义按钮，使其打开带物品 ID Tab 补全的对话框。
	private void replaceStringListButton() {
		if (!(this.config instanceof IConfigStringList)) {
			return;
		}
		for (int i = 0; i < this.subWidgets.size(); i++) {
			WidgetBase widget = this.subWidgets.get(i);
			if (widget instanceof ConfigButtonStringList) {
				this.subWidgets.set(i, new TweakifyModStringListButton(widget.getX(), widget.getY(),
					widget.getWidth(), widget.getHeight(), (IConfigStringList) this.config,
					this.host, this.host.getDialogHandler()));
			}
		}
	}

	// “显示”标签的高亮预设列表：用“打开”按钮替代字符串列表按钮，进入专用编辑器。
	private void addHighlightPresetButton() {
		if (this.config != FunctionConfigOptions.HIGHLIGHT_PRESETS) {
			return;
		}
		// 移除字符串列表按钮与重置按钮，只保留一个“打开”。
		this.subWidgets.removeIf(widget -> widget instanceof ButtonBase);
		int width = Math.max(80, this.elementWidth);
		ButtonGeneric button = new ButtonGeneric(this.x + this.labelWidth + 10,
			this.y + CONTROL_SHIFT, width, 20,
			StringUtils.translate("tweakify-mod.gui.highlight_preset.open"));
		button.setActionListener((buttonBase, mouseButton) -> {
			Screen parent = this.host instanceof Screen screen ? screen : null;
			Minecraft.getInstance().setScreenAndShow(new HighlightPresetEditorScreen(parent));
		});
		this.addWidget(button);
	}

	// “测试”标签的档案编辑器是界面操作项，用按钮替代普通配置控件。
	private void addProfileEditorButton() {
		if (this.config != TestingConfigOptions.PROFILE_EDITOR) {
			return;
		}
		// 视觉上只保留“打开”：移除 ConfigBoolean 自带的开关与重置按钮。
		this.subWidgets.removeIf(widget -> widget instanceof ButtonBase);
		int width = Math.max(80, this.elementWidth);
		ButtonGeneric button = new ButtonGeneric(this.x + this.labelWidth + 10,
			this.y + CONTROL_SHIFT, width, 20,
			StringUtils.translate("tweakify-mod.gui.profile_editor.open"));
		button.setActionListener((buttonBase, mouseButton) -> {
			Screen parent = this.host instanceof Screen screen ? screen : null;
			Minecraft.getInstance().setScreenAndShow(new ProfileEditorScreen(parent));
		});
		this.addWidget(button);
	}

	// 通用标签的“立刻清理”也是界面操作项：只保留一个执行按钮，点击后立即按保留数量清理。
	private void addLogCleanupButton() {
		if (this.config != GeneralConfigOptions.LOG_CLEANUP_NOW) {
			return;
		}
		this.subWidgets.removeIf(widget -> widget instanceof ButtonBase);
		int width = Math.max(80, this.elementWidth);
		ButtonGeneric button = new ButtonGeneric(this.x + this.labelWidth + 10,
			this.y + CONTROL_SHIFT, width, 20,
			StringUtils.translate("tweakify-mod.gui.log_cleanup.now"));
		button.setActionListener((buttonBase, mouseButton) ->
			LogCleanupState.cleanupNowAndNotify(Minecraft.getInstance()));
		this.addWidget(button);
	}

	// 收藏星贴在控件行最右侧按钮（重置/打开）右边，而不是行尾；
	// 子设置「收藏星位置」改为左侧时贴在行首；子设置「显示收藏星标」关闭后不再绘制。
	// 收藏标签内始终保留星标：隐藏侧边星标后仍需在这里取消收藏。
	private void addFavoriteStar() {
		if (this.config == null) {
			return;
		}
		TweakifyModConfigScreen screen = this.host instanceof TweakifyModConfigScreen target ? target : null;
		boolean favoritesTab = screen != null
			&& screen.currentTab() == TweakifyModConfigScreen.ConfigTab.FAVORITES;
		if ((!FavoriteStarRenderer.isEnabled() || FavoriteStarRenderer.starsHidden()) && !favoritesTab) {
			return;
		}
		int starX;
		if (FavoriteStarRenderer.isStarOnLeft()) {
			starX = FavoriteStarRenderer.rowLeftStarX(this.x);
		} else {
			int controlsRight = this.x + this.labelWidth + 10 + this.elementWidth;
			for (WidgetBase widget : this.subWidgets) {
				if (widget instanceof ButtonBase) {
					controlsRight = Math.max(controlsRight, widget.getX() + widget.getWidth());
				}
			}
			starX = FavoriteStarRenderer.starXIfFits(controlsRight, this.x, this.getWidth());
			if (starX < 0) {
				// 极端窄行（4x/自动缩放 + 长名称）放不下星标：直接不显示，
				// 避免星标压到重置按钮上造成视觉重叠与点击被抢。
				return;
			}
		}
		int starY = FavoriteStarRenderer.rowStarY(this.y, ENTRY_HEIGHT);
		this.addWidget(new FavoriteStarWidget(starX, starY, this.config.getName(), screen));
	}

	// 用可截断的小号标签替换父类名称标签：窄屏（4x/自动缩放）下避免长名称压到右侧按钮。
	private void replaceNameLabel() {
		if (this.config == null) {
			return;
		}
		int maxWidth = Math.max(20, this.labelWidth - this.labelShift);
		String text = this.truncateToWidthKeepingMatch(
			this.config.getConfigGuiDisplayName(), maxWidth, this.highlightFilter);
		TweakifyModConfigScreen screen = this.host instanceof TweakifyModConfigScreen target ? target : null;
		// 收藏标签内点击名称跳回原配置行；其他标签的名称保持只读。
		Runnable onJump = screen != null
			&& screen.currentTab() == TweakifyModConfigScreen.ConfigTab.FAVORITES
			&& FavoriteStarRenderer.sourceJumpEnabled()
			? () -> screen.jumpToSource(this.config.getName())
			: null;
		for (int i = 0; i < this.subWidgets.size(); i++) {
			WidgetBase widget = this.subWidgets.get(i);
			if (widget instanceof WidgetLabel) {
				int labelWidth = onJump == null ? 0 : this.textRenderer.width(text);
				this.subWidgets.set(i, new NameLabel(widget.getX(), widget.getY(), labelWidth, text,
					this.highlightFilter, onJump));
				return;
			}
		}
	}

	// 在本地化名称下方追加小号灰色英文配置键。
	private void addKeyLabel() {
		if (this.config == null) {
			return;
		}
		int maxUnscaledWidth = (int) ((this.labelWidth - KEY_MARGIN - this.labelShift) / KEY_SCALE);
		String key = this.truncateToWidthKeepingMatch(
			this.config.getName(), maxUnscaledWidth, this.highlightFilter);
		this.addWidget(new ConfigKeyLabel(this.x + this.labelShift, this.y + KEY_LABEL_Y_OFFSET,
			key, KEY_COLOR, this.highlightFilter));
	}

	// 超宽时以省略号截断，避免文字压到按钮区域。
	private String truncateToWidth(String text, int maxWidth) {
		if (this.getStringWidth(text) <= maxWidth) {
			return text;
		}
		String shortened = text;
		while (!shortened.isEmpty() && this.getStringWidth(shortened + "…") > maxWidth) {
			shortened = shortened.substring(0, shortened.length() - 1);
		}
		return shortened + "…";
	}

	// 超宽截断时优先让命中片段可见：MaLiLib 用完整文本做过滤，如果关键词只落在
	// 被截掉的后半段，条目会被保留却完全看不到高亮，用户会以为高亮失效。
	private String truncateToWidthKeepingMatch(String text, int maxWidth, String filter) {
		String truncated = this.truncateToWidth(text, maxWidth);
		if (filter == null || filter.isEmpty() || truncated.equals(text)
			|| !ConfigSearchHighlighter.ranges(truncated, filter).isEmpty()) {
			return truncated;
		}
		List<ConfigSearchHighlighter.Range> ranges = ConfigSearchHighlighter.ranges(text, filter);
		if (ranges.isEmpty()) {
			return truncated;
		}
		// 以首个命中点为窗口起点（前留 2 个字符做上下文），尾部再按剩余宽度截断。
		int start = ConfigSearchHighlighter.windowStartForFirstMatch(text, filter);
		String prefix = start > 0 ? "…" : "";
		int available = maxWidth - this.getStringWidth(prefix);
		if (available <= 0) {
			return truncated;
		}
		return prefix + truncateToWidth(text.substring(start), available);
	}

	// 收藏星：未收藏/已收藏两种基础外观，鼠标悬停时换成悬停色并叠加聚焦外框。
	private static class FavoriteStarWidget extends WidgetBase {
		private final String configName;
		private final TweakifyModConfigScreen screen;

		FavoriteStarWidget(int x, int y, String configName, TweakifyModConfigScreen screen) {
			super(x, y, FavoriteStarRenderer.starSize(), FavoriteStarRenderer.starSize());
			this.configName = configName;
			this.screen = screen;
		}

		@Override
		public void render(GuiContext gui, int mouseX, int mouseY, boolean hovered) {
			FavoriteStarRenderer.draw(gui, this.x, this.y,
				FavoritesStorage.isConfigFavorite(this.configName), this.isMouseOver(mouseX, mouseY));
		}

		@Override
		protected boolean onMouseClickedImpl(MouseButtonEvent event, boolean notHovering) {
			if (!FavoriteStarRenderer.isEnabled()
				|| event.input() != ScanCodes.OFFSET_MOUSE_LEFT) {
				return false;
			}
			FavoritesStorage.toggleConfigFavorite(this.configName);
			if (this.screen != null) {
				this.screen.onFavoriteToggled();
			}
			return true;
		}
	}

	// 纯文字的展开/折叠切换控件：仅渲染 + 或 - 文本，鼠标悬停高亮，点击切换。
	private static class ExpandToggleWidget extends WidgetBase {
		private final TextSegment symbol;
		private final int color;
		private final Runnable onToggle;

		ExpandToggleWidget(int x, int y, boolean expanded, Runnable onToggle) {
			super(x, y, EXPAND_BUTTON_WIDTH, 20);
			this.symbol = new TextSegment(expanded ? "-" : "+", false);
			this.color = expanded ? 0xFFFF5555 : 0xFF55FF55;
			this.onToggle = onToggle;
		}

		@Override
		public void render(GuiContext gui, int mouseX, int mouseY, boolean hovered) {
			// 与旧 5 参 text 重载一致：默认开启阴影。
			gui.text(this.textRenderer, this.symbol.visual(this.textRenderer, Language.getInstance()),
				this.x, this.y + 5, hovered ? 0xFFFFFFFF : this.color, true);
		}

		@Override
		protected boolean onMouseClickedImpl(MouseButtonEvent event, boolean notHovering) {
			this.onToggle.run();
			return true;
		}
	}

	// 本地化名称标签：与 WidgetLabel 相同的阴影文字样式，但文本已在构造时截断；
	// 命中搜索关键词的片段换成高亮色；收藏标签里悬停时显示下划线并可点击跳回原标签。
	private static class NameLabel extends WidgetBase {
		private final List<TextSegment> segments;
		private final String text;
		private final Runnable onJump;

		NameLabel(int x, int y, int width, String text, String filter, Runnable onJump) {
			super(x, y, width, 9);
			// 文本、过滤词与高亮区间在控件生命周期内不变：分段与字形序列构造时备好，
			// 渲染帧不再 substring / 重新匹配 / 重新排版。
			this.segments = segments(text, ConfigSearchHighlighter.ranges(text, filter));
			this.text = text;
			this.onJump = onJump;
		}

		@Override
		public void render(GuiContext gui, int mouseX, int mouseY, boolean hovered) {
			drawSegments(gui, this.textRenderer, this.segments, this.x, this.y, 0xFFFFFFFF, true);
			if (this.onJump != null && hovered) {
				// 悬停时按当前字体现测：资源/字体包重载后下划线宽度仍与文字一致（同旧实现）。
				gui.fill(this.x, this.y + 9, this.x + this.textRenderer.width(this.text), this.y + 10,
					0xFFFFFFFF);
			}
		}

		@Override
		protected boolean onMouseClickedImpl(MouseButtonEvent event, boolean notHovering) {
			if (this.onJump == null || event.input() != ScanCodes.OFFSET_MOUSE_LEFT) {
				return false;
			}
			this.onJump.run();
			return true;
		}
	}

	// 小号灰色配置键标签，按 KEY_SCALE 缩放绘制。
	private static class ConfigKeyLabel extends WidgetBase {
		private final List<TextSegment> segments;
		private final int color;

		ConfigKeyLabel(int x, int y, String text, int color, String filter) {
			super(x, y, 0, 9);
			this.color = color;
			// 同 NameLabel：分段与字形序列构造时备好，渲染帧只按段绘制。
			this.segments = segments(text, ConfigSearchHighlighter.ranges(text, filter));
		}

		@Override
		public void render(GuiContext gui, int mouseX, int mouseY, boolean hovered) {
			Matrix3x2fStack pose = gui.pose();
			pose.pushMatrix();
			pose.scale(KEY_SCALE, KEY_SCALE);
			drawSegments(gui, this.textRenderer, this.segments,
				Math.round(this.x / KEY_SCALE), Math.round(this.y / KEY_SCALE), this.color, false);
			pose.popMatrix();
		}
	}

	// 按高亮区间预切分：区间与文本在控件生命周期内不变，渲染帧不再 substring / 重新匹配。
	private static List<TextSegment> segments(String text, List<ConfigSearchHighlighter.Range> ranges) {
		if (ranges.isEmpty()) {
			return List.of(new TextSegment(text, false));
		}
		List<TextSegment> segments = new ArrayList<>(ranges.size() * 2 + 1);
		int cursor = 0;
		for (ConfigSearchHighlighter.Range range : ranges) {
			if (range.start() > cursor) {
				segments.add(new TextSegment(text.substring(cursor, range.start()), false));
			}
			segments.add(new TextSegment(text.substring(range.start(), range.end()), true));
			cursor = range.end();
		}
		if (cursor < text.length()) {
			segments.add(new TextSegment(text.substring(cursor), false));
		}
		return segments;
	}

	// 按预切分段绘制：普通段用原色、命中段用高亮色，阴影设置与整体保持一致。
	// x / y 是调用方在当前 pose 下的绘制坐标（配置键标签传入的是缩放后的坐标）。
	private static void drawSegments(GuiContext gui, Font font, List<TextSegment> segments, int x, int y,
									 int color, boolean shadow) {
		int drawX = x;
		int highlight = 0;
		boolean highlightResolved = false;
		Language language = Language.getInstance();
		for (TextSegment segment : segments) {
			int segmentColor = color;
			if (segment.highlighted) {
				if (!highlightResolved) {
					highlight = highlightColor();
					highlightResolved = true;
				}
				segmentColor = highlight;
			}
			gui.text(font, segment.visual(font, language), drawX, y, segmentColor, shadow);
			// 宽度与字形序列同时按 Language 纪元缓存：字体包重载会更换 Language 实例。
			drawX += segment.width();
		}
	}

	// 单段文字：内容固定，字形序列与像素宽度按 Language 实例缓存（语言/资源/字体包重载时自动失效；
	// Minecraft.font 是 final，字体度量只在资源重载时变化）。
	private static final class TextSegment {
		private final String text;
		private final boolean highlighted;
		private Language language;
		private FormattedCharSequence visual;
		private int width;

		TextSegment(String text, boolean highlighted) {
			this.text = text;
			this.highlighted = highlighted;
		}

		FormattedCharSequence visual(Font font, Language current) {
			if (this.visual == null || current != this.language) {
				this.visual = current.getVisualOrder(FormattedText.of(this.text));
				this.width = font.width(this.text);
				this.language = current;
			}
			return this.visual;
		}

		// 必须先调用 visual(...)：宽度与字形序列在同一次检查里更新。
		int width() {
			return this.width;
		}
	}
}
