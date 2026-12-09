package dev.reshader.gui;

import dev.reshader.pack.OptionDef;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

/**
 * One page of a shader pack's settings, laid out the way the pack describes in its
 * {@code shaders.properties}. Sub-pages share the values being edited; nothing is stored or
 * applied until the first page is closed with Done.
 */
public final class PackOptionsScreen extends Screen {
	private static final int CELL_GAP = 6;

	private final Screen parent;
	private final PackOptions options;
	private final String screen;
	private final Runnable onDone;
	private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
	private final List<OptionWidgets.Refreshable> refreshables = new ArrayList<>();
	private Rows rows;

	/**
	 * @param screen the page's name in the pack's layout, or null for the first page
	 * @param onDone run after the values were stored (first page only)
	 */
	public PackOptionsScreen(Screen parent, PackOptions options, String screen, Runnable onDone) {
		super(screen == null
			? Component.translatable("options.reshader.packSettings.title", options.packName())
			: Component.literal(options.screenName(screen)));
		this.parent = parent;
		this.options = options;
		this.screen = screen;
		this.onDone = onDone;
	}

	@Override
	protected void init() {
		this.refreshables.clear();
		this.layout.addTitleHeader(this.title, this.font);

		this.rows = this.layout.addToContents(new Rows(this.minecraft));
		int columns = this.options.columns(this.screen);
		int cellWidth = Math.min(200, (Math.min(this.width - 40, 620) - CELL_GAP * (columns - 1)) / columns);
		List<AbstractWidget> row = new ArrayList<>();
		for (String entry : this.options.entries(this.screen)) {
			row.add(this.createWidget(entry, cellWidth));
			if (row.size() == columns) {
				this.rows.add(row, cellWidth);
				row = new ArrayList<>();
			}
		}
		if (!row.isEmpty()) this.rows.add(row, cellWidth);

		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		if (this.screen == null) {
			footer.addChild(Button.builder(Component.translatable("options.reshader.packSettings.reset"), button -> {
				this.options.resetAll();
				this.refresh();
			}).width(100).build());
			footer.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> this.minecraft.gui.setScreen(this.parent)).width(100).build());
			footer.addChild(Button.builder(CommonComponents.GUI_DONE, button -> this.done()).width(100).build());
		} else {
			footer.addChild(Button.builder(CommonComponents.GUI_BACK, button -> this.onClose()).width(200).build());
		}

		this.layout.visitWidgets(this::addRenderableWidget);
		this.repositionElements();
	}

	@Override
	protected void repositionElements() {
		this.layout.arrangeElements();
		if (this.rows != null) this.rows.updateSize(this.width, this.layout);
	}

	private void done() {
		boolean changed = this.options.changed();
		this.options.save();
		this.minecraft.gui.setScreen(this.parent);
		if (changed && this.onDone != null) this.onDone.run();
	}

	@Override
	public void onClose() {
		// Leaving a sub-page keeps the edits; leaving the first page with Escape discards them.
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public void added() {
		// Coming back from a sub-page: a profile there may have changed what is shown here.
		this.refresh();
	}

	private void refresh() {
		for (OptionWidgets.Refreshable widget : this.refreshables) widget.refresh();
	}

	// ---------------------------------------------------------------------------------- widgets

	/** The control for a layout entry, or null for a gap. */
	private AbstractWidget createWidget(String entry, int width) {
		if (entry.startsWith("[") && entry.endsWith("]")) {
			String target = entry.substring(1, entry.length() - 1);
			Button button = Button.builder(Component.literal(this.options.screenName(target) + "..."),
				b -> this.minecraft.gui.setScreen(new PackOptionsScreen(this, this.options, target, null))).width(width).build();
			button.setTooltip(tooltip(this.options.screenComment(target)));
			return button;
		}

		if (entry.equals("<profile>")) {
			if (!this.options.hasProfiles()) return null;
			OptionWidgets.Cycle button = new OptionWidgets.Cycle(width, this::profileLabel, backwards -> {
				this.options.cycleProfile(backwards);
				this.refresh();
			});
			button.setTooltip(Tooltip.create(Component.translatable("options.reshader.packSettings.profile.tooltip")));
			this.refreshables.add(button);
			return button;
		}

		OptionDef def = this.options.def(entry);
		if (def == null) return null;

		AbstractWidget widget;
		if (!def.isBoolean() && this.options.isSlider(entry) && this.options.choices(entry).size() > 1) {
			widget = new OptionWidgets.Slider(width, this.options.choices(entry), () -> this.options.value(entry), value -> this.label(entry, value), value -> {
				this.options.set(entry, value);
				this.refresh();
			});
		} else {
			widget = new OptionWidgets.Cycle(width, () -> this.label(entry, this.options.value(entry)), backwards -> {
				this.options.cycle(entry, backwards);
				this.refresh();
			});
		}
		if (this.options.isUnavailable(entry)) {
			// The pack is loaded with the option off; showing it as a choice would promise what cannot be had.
			widget.active = false;
			widget.setTooltip(Tooltip.create(Component.translatable("options.reshader.packSettings.unavailable")));
		} else {
			widget.setTooltip(tooltip(this.options.optionComment(entry)));
		}
		this.refreshables.add((OptionWidgets.Refreshable) widget);
		return widget;
	}

	private static Tooltip tooltip(String text) {
		return text == null || text.isBlank() ? null : Tooltip.create(Component.literal(text.trim()));
	}

	private Component profileLabel() {
		String profile = this.options.currentProfile();
		Component name = profile.equals(PackOptions.CUSTOM_PROFILE)
			? Component.translatable("options.reshader.packSettings.profile.custom").withStyle(ChatFormatting.YELLOW)
			: Component.literal(this.options.profileName(profile)).withStyle(ChatFormatting.AQUA);
		return Component.translatable("options.reshader.packSettings.profile", name);
	}

	private Component label(String option, String value) {
		OptionDef def = this.options.def(option);
		MutableComponent shown;
		if (this.options.isUnavailable(option)) {
			shown = CommonComponents.OPTION_OFF.copy().withStyle(ChatFormatting.DARK_GRAY);
		} else if (def.isBoolean()) {
			boolean on = value.equalsIgnoreCase("true");
			shown = (on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF).copy();
			// Changed values stand out; untouched ones keep the usual on/off colours.
			shown.withStyle(def.defaultValue.equalsIgnoreCase(value) ? (on ? ChatFormatting.GREEN : ChatFormatting.RED) : ChatFormatting.YELLOW);
		} else {
			shown = Component.literal(this.options.valueName(option, value));
			shown.withStyle(def.defaultValue.equals(value) ? ChatFormatting.WHITE : ChatFormatting.YELLOW);
		}
		return Component.literal(this.options.optionName(option) + ": ").append(shown);
	}

	// ---------------------------------------------------------------------------------- list

	private final class Rows extends ContainerObjectSelectionList<Row> {
		Rows(Minecraft minecraft) {
			super(minecraft, PackOptionsScreen.this.width, PackOptionsScreen.this.layout.getContentHeight(), PackOptionsScreen.this.layout.getHeaderHeight(), 25);
			this.centerListVertically = false;
		}

		void add(List<AbstractWidget> cells, int cellWidth) {
			this.addEntry(new Row(new ArrayList<>(cells), cellWidth));
		}

		@Override
		public int getRowWidth() {
			return Math.min(this.width - 40, 620);
		}
	}

	private final class Row extends ContainerObjectSelectionList.Entry<Row> {
		private final List<AbstractWidget> cells;
		private final List<AbstractWidget> present = new ArrayList<>();
		private final int cellWidth;

		Row(List<AbstractWidget> cells, int cellWidth) {
			this.cells = cells;
			this.cellWidth = cellWidth;
			for (AbstractWidget cell : cells) {
				if (cell != null) this.present.add(cell);
			}
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
			int columns = PackOptionsScreen.this.options.columns(PackOptionsScreen.this.screen);
			int total = columns * this.cellWidth + (columns - 1) * CELL_GAP;
			int left = PackOptionsScreen.this.width / 2 - total / 2;
			for (int i = 0; i < this.cells.size(); i++) {
				AbstractWidget cell = this.cells.get(i);
				if (cell == null) continue;
				cell.setPosition(left + i * (this.cellWidth + CELL_GAP), this.getContentY());
				cell.extractRenderState(graphics, mouseX, mouseY, a);
			}
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return this.present;
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return this.present;
		}
	}
}
