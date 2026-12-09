package dev.reshader.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** The controls of the shader pack settings screens. */
final class OptionWidgets {
	private OptionWidgets() {
	}

	/** Something whose label follows the values being edited. */
	interface Refreshable {
		void refresh();
	}

	/** A button that steps through values: forwards on a click, backwards on a right or shift click. */
	static final class Cycle extends AbstractButton implements Refreshable {
		private final Supplier<Component> label;
		private final Consumer<Boolean> step;

		Cycle(int width, Supplier<Component> label, Consumer<Boolean> step) {
			super(0, 0, width, 20, label.get());
			this.label = label;
			this.step = step;
		}

		@Override
		public void onPress(InputWithModifiers input) {
			boolean backwards = input.hasShiftDown() || (input instanceof MouseButtonEvent event && event.button() == InputConstants.MOUSE_BUTTON_RIGHT);
			this.step.accept(backwards);
		}

		@Override
		protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
			return buttonInfo.button() == InputConstants.MOUSE_BUTTON_LEFT || buttonInfo.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
			this.extractDefaultSprite(graphics);
			this.extractDefaultLabel(graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			this.defaultButtonNarrationText(output);
		}

		@Override
		public void refresh() {
			this.setMessage(this.label.get());
		}
	}

	/** A slider over a list of values. */
	static final class Slider extends AbstractSliderButton implements Refreshable {
		private final List<String> choices;
		private final Supplier<String> current;
		private final Function<String, Component> label;
		private final Consumer<String> apply;

		Slider(int width, List<String> choices, Supplier<String> current, Function<String, Component> label, Consumer<String> apply) {
			super(0, 0, width, 20, Component.empty(), 0.0);
			this.choices = choices;
			this.current = current;
			this.label = label;
			this.apply = apply;
			this.refresh();
		}

		private int index() {
			return Math.clamp(Math.round(this.value * (this.choices.size() - 1)), 0, this.choices.size() - 1);
		}

		@Override
		protected void updateMessage() {
			this.setMessage(this.label.apply(this.choices.get(this.index())));
		}

		@Override
		protected void applyValue() {
			int index = this.index();
			// Rest on the chosen step rather than between two.
			if (this.choices.size() > 1) this.value = index / (double) (this.choices.size() - 1);
			String value = this.choices.get(index);
			if (!value.equals(this.current.get())) this.apply.accept(value);
		}

		@Override
		public void refresh() {
			int index = Math.max(this.choices.indexOf(this.current.get()), 0);
			this.value = this.choices.size() > 1 ? index / (double) (this.choices.size() - 1) : 0.0;
			this.updateMessage();
		}
	}
}
