package dev.reshader.gui;

import com.mojang.blaze3d.Blaze3D;
import dev.reshader.ReShader;
import dev.reshader.config.ReShaderConfig;
import dev.reshader.render.ShaderRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;

/** Lists the installed shader packs; picks one, turns shaders on and off, opens a pack's settings. */
public final class ShaderPackScreen extends Screen {
	private static final int HEADER_HEIGHT = 44;
	private static final int FOOTER_HEIGHT = 60;

	private final Screen parent;
	private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this, HEADER_HEIGHT, FOOTER_HEIGHT);
	private PackList list;
	private MultiLineTextWidget status;
	private Button toggleButton;
	private Button settingsButton;
	private Button applyButton;

	private boolean enabled;
	private String selected;
	private Component notice;

	public ShaderPackScreen(Screen parent) {
		super(Component.translatable("options.reshader.shaderPackSelection.title"));
		this.parent = parent;
		ReShaderConfig config = ReShader.config();
		this.enabled = config.enabled;
		this.selected = config.shaderPack;
	}

	@Override
	protected void init() {
		LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(4));
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title, this.font));
		this.status = header.addChild(new MultiLineTextWidget(Component.empty(), this.font).setMaxRows(3).setCentered(true));

		this.list = this.layout.addToContents(new PackList(this.minecraft));

		LinearLayout footer = this.layout.addToFooter(LinearLayout.vertical().spacing(4));
		footer.defaultCellSetting().alignHorizontallyCenter();
		LinearLayout top = footer.addChild(LinearLayout.horizontal().spacing(8));
		this.toggleButton = top.addChild(Button.builder(Component.empty(), button -> {
			this.enabled = !this.enabled;
			this.updateButtons();
		}).width(150).build());
		this.settingsButton = top.addChild(Button.builder(Component.translatable("options.reshader.packSettings"), button -> this.openSettings()).width(150).build());

		LinearLayout bottom = footer.addChild(LinearLayout.horizontal().spacing(8));
		bottom.addChild(Button.builder(Component.translatable("options.reshader.openFolder"), button -> Blaze3D.openPath(ReShader.shaderPacksDirectory())).width(150).build());
		this.applyButton = bottom.addChild(Button.builder(Component.translatable("options.reshader.apply"), button -> this.apply()).width(71).build());
		bottom.addChild(Button.builder(CommonComponents.GUI_DONE, button -> {
			this.apply();
			this.onClose();
		}).width(71).build());

		this.layout.visitWidgets(this::addRenderableWidget);
		this.refreshList();
		this.repositionElements();
	}

	@Override
	protected void repositionElements() {
		// A long reason for a pack being switched off runs over several lines, and the header grows with it.
		this.status.setMaxWidth(this.width - 40);
		this.layout.setHeaderHeight(Math.max(HEADER_HEIGHT, HEADER_HEIGHT - 9 + this.status.getHeight()));
		this.layout.arrangeElements();
		if (this.list != null) this.list.updateSize(this.width, this.layout);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public void tick() {
		this.updateStatus();
	}

	private void refreshList() {
		this.list.reload(this.selected);
		this.updateButtons();
		this.updateStatus();
	}

	private boolean dirty() {
		ReShaderConfig config = ReShader.config();
		return config.enabled != this.enabled || !config.shaderPack.equals(this.selected);
	}

	private void updateButtons() {
		this.toggleButton.setMessage(Component.translatable("options.reshader.shaders", CommonComponents.optionStatus(this.enabled)));
		this.settingsButton.active = !this.selected.isEmpty();
		this.applyButton.active = this.dirty();
	}

	private void updateStatus() {
		Component text;
		if (this.notice != null) {
			text = this.notice;
		} else if (this.dirty()) {
			text = Component.translatable("options.reshader.status.pending").withStyle(ChatFormatting.YELLOW);
		} else if (!this.enabled || this.selected.isEmpty()) {
			text = Component.translatable("options.reshader.status.off").withStyle(ChatFormatting.GRAY);
		} else if (!ReShader.onVulkan()) {
			text = Component.translatable("options.reshader.status.notVulkan").withStyle(ChatFormatting.RED);
		} else if (ShaderRenderer.failure() != null) {
			text = Component.translatable("options.reshader.status.failed", ShaderRenderer.failure()).withStyle(ChatFormatting.RED);
		} else if (ShaderRenderer.pack() == null) {
			text = Component.translatable("options.reshader.status.missing", this.selected).withStyle(ChatFormatting.RED);
		} else {
			text = Component.translatable("options.reshader.status.active", this.selected).withStyle(ChatFormatting.GREEN);
		}
		if (!text.equals(this.status.getMessage())) {
			this.status.setMessage(text);
			this.repositionElements();
		}
	}

	private void select(String pack) {
		this.selected = pack;
		this.notice = null;
		this.updateButtons();
	}

	private void apply() {
		this.notice = null;
		if (this.dirty()) ReShader.selectPack(this.selected, this.enabled);
		this.updateButtons();
	}

	private void openSettings() {
		if (this.selected.isEmpty()) return;
		Path path = ReShader.shaderPacksDirectory().resolve(this.selected);
		PackOptions options;
		try {
			options = PackOptions.load(path, this.minecraft.getLanguageManager().getSelected());
		} catch (Exception e) {
			ReShader.LOGGER.error("Could not read the settings of {}", this.selected, e);
			this.notice = Component.translatable("options.reshader.status.unreadable", this.selected).withStyle(ChatFormatting.RED);
			return;
		}
		if (!options.hasOptions()) {
			this.notice = Component.translatable("options.reshader.status.noSettings", this.selected).withStyle(ChatFormatting.GRAY);
			return;
		}
		String pack = this.selected;
		this.minecraft.gui.setScreen(new PackOptionsScreen(this, options, null, () -> {
			// New values only matter right away for the pack that is in use.
			ReShaderConfig config = ReShader.config();
			if (config.enabled && config.shaderPack.equals(pack)) ReShader.reloadPack();
		}));
	}

	/** Packs dropped onto the window are copied into the shaderpacks folder. */
	@Override
	public void onFilesDrop(List<Path> files) {
		int added = 0;
		for (Path file : files) {
			if (!ReShaderConfig.looksLikePack(file)) continue;
			Path target = ReShader.shaderPacksDirectory().resolve(file.getFileName().toString());
			if (Files.exists(target)) continue;
			try {
				if (Files.isDirectory(file)) copyDirectory(file, target);
				else Files.copy(file, target);
				added++;
			} catch (IOException e) {
				ReShader.LOGGER.warn("Could not copy {} into the shaderpacks folder", file, e);
			}
		}
		this.notice = added > 0
			? Component.translatable("options.reshader.status.added", added).withStyle(ChatFormatting.GREEN)
			: Component.translatable("options.reshader.status.notAdded").withStyle(ChatFormatting.RED);
		this.refreshList();
	}

	private static void copyDirectory(Path from, Path to) throws IOException {
		try (Stream<Path> walk = Files.walk(from)) {
			for (Path source : (Iterable<Path>) walk::iterator) {
				Path target = to.resolve(from.relativize(source).toString());
				if (Files.isDirectory(source)) Files.createDirectories(target);
				else Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
			}
		}
	}

	// ---------------------------------------------------------------------------------- list

	private final class PackList extends ObjectSelectionList<PackEntry> {
		PackList(Minecraft minecraft) {
			super(minecraft, ShaderPackScreen.this.width, ShaderPackScreen.this.layout.getContentHeight(), ShaderPackScreen.this.layout.getHeaderHeight(), 18);
		}

		void reload(String selected) {
			this.clearEntries();
			PackEntry current = null;
			for (String name : ReShader.installedPacks()) {
				PackEntry entry = new PackEntry(name);
				this.addEntry(entry);
				if (name.equals(selected)) current = entry;
			}
			this.setSelected(current);
			if (current != null) this.centerScrollOn(current);
		}

		@Override
		public int getRowWidth() {
			return Math.min(this.width - 40, 360);
		}
	}

	private final class PackEntry extends ObjectSelectionList.Entry<PackEntry> {
		private final String name;

		PackEntry(String name) {
			this.name = name;
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
			boolean chosen = this.name.equals(ShaderPackScreen.this.selected);
			String shown = ShaderPackScreen.this.font.plainSubstrByWidth(this.name, this.getContentWidth() - 4);
			graphics.centeredText(ShaderPackScreen.this.font, shown, ShaderPackScreen.this.width / 2, this.getContentYMiddle() - 9 / 2, chosen ? 0xFFFFFF55 : 0xFFFFFFFF);
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (event.isSelection()) {
				this.choose();
				return true;
			}
			return super.keyPressed(event);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			this.choose();
			if (doubleClick) ShaderPackScreen.this.apply();
			return super.mouseClicked(event, doubleClick);
		}

		private void choose() {
			ShaderPackScreen.this.list.setSelected(this);
			ShaderPackScreen.this.select(this.name);
		}

		@Override
		public Component getNarration() {
			return Component.translatable("narrator.select", this.name);
		}
	}
}
