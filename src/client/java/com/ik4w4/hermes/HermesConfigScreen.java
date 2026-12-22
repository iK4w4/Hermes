package com.ik4w4.hermes;

import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.Function;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * HERMES's settings screen, reached from /hermes, ModMenu, or the
 * (unbound by default) Open Settings key. Plain vanilla widgets, standard layout: a code-drawn logo +
 * credit at the top, section tabs, controls, Reset, Done. Changes apply
 * to the live config immediately and are saved when the screen closes
 * (Done or Esc).
 *
 * <p>Every tunable aspect of the mod is here — no hidden constants.
 * Labels are plain words, and every control has a one-line tooltip
 * that says what it does in plain words too. Sliders are real sliders
 * (continuous ranges), not presets.
 */
public class HermesConfigScreen extends Screen {
	private static final List<Double> SCRUB_SPEEDS = List.of(1000.0, 4000.0, 8000.0, 16000.0, 48000.0);


	private enum Tab {
		SCRUB("hermes.config.tabScrub"),
		WHEEL("hermes.config.tabWheel"),
		LOOK("hermes.config.tabLook"),
		SOUND("hermes.config.tabSound");

		final String labelKey;

		Tab(String labelKey) {
			this.labelKey = labelKey;
		}
	}

	private final Screen parent;
	private final HermesConfig config;
	/** Row scrolling for small windows: pixels of content scrolled
	 * up, always a whole number of rows so a row never straddles
	 * the view edge. Zero whenever everything fits. */
	private int scrollPx;
	private int maxScrollPx;
	private long resetArmNanos;
	private Button resetButton;
	private int colW = 150;
	private final Component byline;
	private Tab tab = Tab.SCRUB;

	public HermesConfigScreen(Screen parent) {
		super(Component.translatable("hermes.config.title"));
		this.parent = parent;
		this.config = HermesConfig.get();
		String version = FabricLoader.getInstance().getModContainer("hermes")
				.map(c -> c.getMetadata().getVersion().getFriendlyString())
				.orElse("?");
		this.byline = Component.literal("by iK4w4 · v" + version);
	}

	@Override
	protected void init() {
		// Two columns of 150 px plus a 10 px gap need 310 px. At a high GUI
		// scale on a small window the screen is narrower than that, and the
		// columns ran off both edges (the left one off-screen entirely).
		// Shrink the columns to fit instead of overflowing.
		int gap = 10;
		int colW = Math.min(150, Math.max(40, (this.width - gap - 8) / 2));
		this.colW = colW;
		int x0 = (this.width - (colW * 2 + gap)) / 2;
		int x1 = x0 + colW + gap;
		boolean tiny = this.height < 320;
		boolean compact = tiny || this.height < 360;
		int rowH = tiny ? 20 : compact ? 22 : 24;
		int rowsTop = tiny ? 52 : compact ? 74 : 76;
		int y = rowsTop - this.scrollPx;

		// Section tabs under the logo; the current one is greyed out.
		// On tiny screens the logo is skipped and the tabs move up.
		int tabGap = 6;
		int tabW = Math.min(73, Math.max(30,
				(this.width - tabGap * (Tab.values().length - 1) - 8) / Tab.values().length));
		int tabY = tiny ? 30 : 52;
		int tx = (this.width - (tabW * Tab.values().length + tabGap * (Tab.values().length - 1))) / 2;
		for (Tab t : Tab.values()) {
			Component tabLabel = Component.translatable(t.labelKey);
			if (t == this.tab) {
				// Gold = "you are here"; the others stay plain.
				tabLabel = tabLabel.copy().withStyle(ChatFormatting.GOLD);
			}
			Button button = Button.builder(tabLabel, b -> {
				this.tab = t;
				this.scrollPx = 0;
				this.rebuildWidgets();
			}).bounds(tx, tabY, tabW, 20).build();
			button.active = t != this.tab;
			this.addRenderableWidget(button);
			tx += tabW + tabGap;
		}

		int rowWidgetsFrom = this.children().size();
		switch (this.tab) {
			case SCRUB -> {
				CycleButton<Double> speed = CycleButton.builder((Double v) -> {
					net.minecraft.network.chat.MutableComponent text = Component.literal(((int) v.doubleValue()) + " ticks/s");
					return v.doubleValue() != HermesConfig.DEFAULT_MAX_SCRUB_SPEED
							? text.withStyle(ChatFormatting.GOLD) : text;
				},
										this.config.maxScrubSpeed)
								.withValues(SCRUB_SPEEDS)
								.create(x0, y, colW, 20, Component.translatable("hermes.config.maxScrubSpeed"),
										(button, value) -> this.config.maxScrubSpeed = value);
				speed.setTooltip(tip("hermes.config.maxScrubSpeedTip"));
				this.addRenderableWidget(speed);
				y += rowH;
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.spoolUp", "hermes.config.spoolUpTip",
						0.05, 3.0, this.config.spoolUpSeconds, v -> this.config.spoolUpSeconds = v,
						v -> String.format(Locale.ROOT, "%.2f s", v), HermesConfig.DEFAULT_SPOOL_UP_SECONDS);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.spoolDown", "hermes.config.spoolDownTip",
						0.05, 3.0, this.config.spoolDownSeconds, v -> this.config.spoolDownSeconds = v,
						v -> String.format(Locale.ROOT, "%.2f s", v), HermesConfig.DEFAULT_SPOOL_DOWN_SECONDS);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.bounce", "hermes.config.bounceTip",
						0.0, 1.0, this.config.releaseBounce, v -> this.config.releaseBounce = v,
						v -> ((int) Math.round(v * 100)) + "%", HermesConfig.DEFAULT_RELEASE_BOUNCE);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.resyncSeconds", "hermes.config.resyncSecondsTip",
						0.3, 5.0, this.config.resyncSeconds, v -> this.config.resyncSeconds = v,
						v -> String.format(Locale.ROOT, "%.2f s", v), HermesConfig.DEFAULT_RESYNC_SECONDS);
				// Freeze toggle: turning it off also unfreezes a sky that
				// is frozen right now; turning it on freezes the current
				// sky if one is set. Future sets follow the setting.
				this.toggle(x0, y, (x1 + colW) - x0, "hermes.config.freeze", "hermes.config.freezeTip",
						this.config.freezeEnabled, v -> {
							this.config.freezeEnabled = v;
							if (!v) {
								HermesMod.CLOCK.unfreeze();
							} else if (HermesMod.CLOCK.isOffset()) {
								HermesMod.CLOCK.freezeNow();
							}
						});
				y += rowH; // the toggle is a row too: the scroll bookkeeping counts from y
			}
			case WHEEL -> {
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.wheelHoldDelay", "hermes.config.wheelHoldDelayTip",
						20.0, 300.0, this.config.wheelHoldDelayMs, v -> this.config.wheelHoldDelayMs = Math.round(v),
						v -> ((int) Math.round(v)) + " ms", HermesConfig.DEFAULT_WHEEL_HOLD_DELAY_MS);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.wheelRadius", "hermes.config.wheelRadiusTip",
						40.0, 160.0, this.config.wheelOuterRadius, v -> this.config.wheelOuterRadius = (int) Math.round(v),
						v -> ((int) Math.round(v)) + " px", HermesConfig.DEFAULT_WHEEL_OUTER_RADIUS);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.wheelInnerRadius", "hermes.config.wheelInnerRadiusTip",
						16.0, 48.0, this.config.wheelInnerRadius, v -> this.config.wheelInnerRadius = (int) Math.round(v),
						v -> ((int) Math.round(v)) + " px", HermesConfig.DEFAULT_WHEEL_INNER_RADIUS);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.wheelHysteresis", "hermes.config.wheelHysteresisTip",
						0.0, 10.0, this.config.wheelHysteresisDegrees, v -> this.config.wheelHysteresisDegrees = v,
						v -> String.format(Locale.ROOT, "%.1f\u00B0", v), HermesConfig.DEFAULT_WHEEL_HYSTERESIS_DEGREES);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.previewSeconds", "hermes.config.previewSecondsTip",
						0.3, 3.0, this.config.previewSeconds, v -> this.config.previewSeconds = v,
						v -> String.format(Locale.ROOT, "%.2f s", v), HermesConfig.DEFAULT_PREVIEW_SECONDS);
				y = this.sliderHalf(x0, x1, y, rowH,
						"hermes.config.wheelOpenMs", "hermes.config.wheelOpenMsTip",
						0.0, 400.0, this.config.wheelOpenMs, v -> this.config.wheelOpenMs = Math.round(v),
						v -> ((int) Math.round(v)) + " ms",
						"hermes.config.wheelCloseMs", "hermes.config.wheelCloseMsTip",
						0.0, 400.0, this.config.wheelCloseMs, v -> this.config.wheelCloseMs = Math.round(v),
						v -> ((int) Math.round(v)) + " ms", HermesConfig.DEFAULT_WHEEL_OPEN_MS, HermesConfig.DEFAULT_WHEEL_CLOSE_MS);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.wheelTickGapMs", "hermes.config.wheelTickGapMsTip",
						0.0, 200.0, this.config.wheelTickGapMs, v -> this.config.wheelTickGapMs = Math.round(v),
						v -> ((int) Math.round(v)) + " ms", HermesConfig.DEFAULT_WHEEL_TICK_GAP_MS);
			}
			case LOOK -> {
				this.toggle(x0, y, (x1 + colW) - x0, "hermes.config.clockHud", "hermes.config.clockHudTip", this.config.clockHudEnabled,
						v -> this.config.clockHudEnabled = v);
				y += rowH;
				y = this.sliderHalf(x0, x1, y, rowH,
						"hermes.config.hudDimAlpha", "hermes.config.hudDimAlphaTip",
						0.05, 1.0, this.config.hudDimAlpha, v -> this.config.hudDimAlpha = v,
						v -> ((int) Math.round(v * 100)) + "%",
						"hermes.config.hudLinger", "hermes.config.hudLingerTip",
						0.0, 6.0, this.config.hudLingerSeconds, v -> this.config.hudLingerSeconds = v,
						v -> String.format(Locale.ROOT, "%.1f s", v), HermesConfig.DEFAULT_HUD_DIM_ALPHA, HermesConfig.DEFAULT_HUD_LINGER_SECONDS);
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.hudOffsetY", "hermes.config.hudOffsetYTip",
						-60.0, 60.0, this.config.hudOffsetY, v -> this.config.hudOffsetY = (int) Math.round(v),
						v -> ((int) Math.round(v)) + " px", HermesConfig.DEFAULT_HUD_OFFSET_Y);
				y = this.sliderHalf(x0, x1, y, rowH,
						"hermes.config.hudFadeInSeconds", "hermes.config.hudFadeInSecondsTip",
						0.05, 1.0, this.config.hudFadeInSeconds, v -> this.config.hudFadeInSeconds = v,
						v -> String.format(Locale.ROOT, "%.2f s", v),
						"hermes.config.hudFadeOutSeconds", "hermes.config.hudFadeOutSecondsTip",
						0.05, 1.5, this.config.hudFadeOutSeconds, v -> this.config.hudFadeOutSeconds = v,
						v -> String.format(Locale.ROOT, "%.2f s", v), HermesConfig.DEFAULT_HUD_FADE_IN_SECONDS, HermesConfig.DEFAULT_HUD_FADE_OUT_SECONDS);
			}
			case SOUND -> {
				this.toggle(x0, y, colW, "hermes.config.sounds", "hermes.config.soundsTip", this.config.soundsEnabled,
						v -> this.config.soundsEnabled = v);
				this.toggle(x1, y, colW, "hermes.config.scrubSounds", "hermes.config.scrubSoundsTip", this.config.scrubSoundsEnabled,
						v -> this.config.scrubSoundsEnabled = v);
				y += rowH;
				y = this.sliderRow(x0, x1, y, rowH, "hermes.config.scrubVolume", "hermes.config.scrubVolumeTip",
						0.0, 1.0, this.config.scrubSoundVolume, v -> this.config.scrubSoundVolume = v,
						v -> ((int) Math.round(v * 100)) + "%", HermesConfig.DEFAULT_SCRUB_SOUND_VOLUME);
				y = this.sliderHalf(x0, x1, y, rowH,
						"hermes.config.scrubTickSpacing", "hermes.config.scrubTickSpacingTip",
						100.0, 2000.0, this.config.scrubTickSpacing, v -> this.config.scrubTickSpacing = v,
						v -> ((int) Math.round(v)) + " ticks",
						"hermes.config.scrubTickGapMs", "hermes.config.scrubTickGapMsTip",
						0.0, 200.0, this.config.scrubTickGapMs, v -> this.config.scrubTickGapMs = Math.round(v),
						v -> ((int) Math.round(v)) + " ms", HermesConfig.DEFAULT_SCRUB_TICK_SPACING, HermesConfig.DEFAULT_SCRUB_TICK_GAP_MS);
			}
		}

		// Scroll bookkeeping: the rows region runs from rowsTop to
		// just above the footer. Rows built outside it (scrolled
		// past either edge) are hidden and disarmed, so nothing
		// draws over the tabs or the footer and nothing invisible
		// can be clicked.
		int rowsBottom = y + this.scrollPx;
		int viewBottom = this.height - 36;
		// Whole rows only, rounded UP: a partial-row maximum would
		// leave the bottom scroll position off the row grid (the
		// field's own invariant), hiding a straddling row whole.
		this.maxScrollPx = rowsBottom <= viewBottom ? 0
				: ((rowsBottom - viewBottom + rowH - 1) / rowH) * rowH;
		if (this.scrollPx > this.maxScrollPx) {
			// The rows above were built at the stale offset (a
			// resize shrank the maximum): rebuild at the clamped
			// offset now, or the tab renders blank until some
			// later rebuild happens to repair it.
			this.scrollPx = this.maxScrollPx;
			this.rebuildWidgets();
			return;
		}
		java.util.List<? extends net.minecraft.client.gui.components.events.GuiEventListener> kids = this.children();
		for (int i = rowWidgetsFrom; i < kids.size(); i++) {
			if (kids.get(i) instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
				int wy = widget.getY();
				if (wy < rowsTop || wy + 20 > viewBottom - 3) { // -3: the hint line's bottom edge, not the footer line
					widget.visible = false;
					widget.active = false;
				}
			}
		}

		// The hint sits above Reset/Done, centred on the screen
		// (StringWidget draws from its x with no alignment of its
		// own, so the widget is sized to the text and centred by
		// hand). On tiny windows it is skipped entirely: the taller
		// tabs' rows end where the hint would sit.
		if (!tiny) {
			Component hintText = Component.translatable("hermes.config.hint").withStyle(ChatFormatting.GRAY);
			int hintW = this.font.width(hintText);
			StringWidget hint = new StringWidget((this.width - hintW) / 2, this.height - 48, hintW, 9,
					hintText, this.font);
			this.addRenderableWidget(hint);
		}

		// Reset is destructive and one click used to do it: now the
		// first click arms the button ("Click again to reset") and
		// only a second click inside 3 s goes through.
		boolean resetArmed = this.resetArmNanos != 0
				&& System.nanoTime() - this.resetArmNanos < 3_000_000_000L;
		Button reset = Button.builder(resetLabel(resetArmed), button -> {
			long now = System.nanoTime();
			if (this.resetArmNanos != 0 && now - this.resetArmNanos < 3_000_000_000L) {
				this.resetArmNanos = 0;
				this.config.resetToDefaults();
				this.config.save();
				// Reset restores freezeEnabled = true: apply the
				// toggle's live semantics too, or the switch
				// reads ON while a set sky keeps flowing until
				// the next set happens to consult the flag.
				if (HermesMod.CLOCK.isOffset()) {
					HermesMod.CLOCK.freezeNow();
				}
				this.rebuildWidgets();
			} else {
				this.resetArmNanos = now;
				button.setMessage(resetLabel(true));
			}
		}).bounds(x0, this.height - 28, colW, 20).build();
		reset.setTooltip(tip("hermes.config.resetTip"));
		this.resetButton = reset;
		this.addRenderableWidget(reset);

		Button done = Button.builder(Component.translatable("gui.done").withStyle(ChatFormatting.GREEN), button -> this.onClose())
				.bounds(x1, this.height - 28, colW, 20).build();
		done.setTooltip(tip("hermes.config.doneTip"));
		this.addRenderableWidget(done);
	}

	/** The Reset button's label: red for "this wipes your
	 * settings", bold red once armed. One builder for all three
	 * places that set it (build, arm, arm-expiry) so they match. */
	private static Component resetLabel(boolean armed) {
		Component label = Component.translatable(armed ? "hermes.config.resetSure" : "hermes.config.reset")
				.withStyle(ChatFormatting.RED);
		return armed ? label.copy().withStyle(ChatFormatting.BOLD) : label;
	}

	/** One-line plain-words tooltip for a control. */
	private static Tooltip tip(String tipKey) {
		return Tooltip.create(Component.translatable(tipKey));
	}

	/** One wide slider per row, spanning both columns: a slider reads
	 * better wide than squeezed into half the screen. Returns the next
	 * row's y. */
	private int sliderRow(int x0, int x1, int y, int rowH, String labelKey, String tipKey,
			double min, double max, double initial, DoubleConsumer onChange, Function<Double, String> format,
			double defaultValue) {
		int w = (x1 + this.colW) - x0;
		HermesSlider slider = new HermesSlider(x0, y, w,
				Component.translatable(labelKey), min, max, initial, onChange, format, defaultValue);
		slider.setTooltip(tip(tipKey));
		this.addRenderableWidget(slider);
		return y + rowH;
	}

	/** Two half-width sliders on one row (left + right setting). */
	private int sliderHalf(int x0, int x1, int y, int rowH,
			String leftKey, String leftTipKey, double leftMin, double leftMax, double leftInitial,
			DoubleConsumer leftOnChange, Function<Double, String> leftFormat,
			String rightKey, String rightTipKey, double rightMin, double rightMax, double rightInitial,
			DoubleConsumer rightOnChange, Function<Double, String> rightFormat,
			double leftDefault, double rightDefault) {
		HermesSlider left = new HermesSlider(x0, y, this.colW,
				Component.translatable(leftKey), leftMin, leftMax, leftInitial, leftOnChange, leftFormat, leftDefault);
		left.setTooltip(tip(leftTipKey));
		this.addRenderableWidget(left);
		HermesSlider right = new HermesSlider(x1, y, this.colW,
				Component.translatable(rightKey), rightMin, rightMax, rightInitial, rightOnChange, rightFormat, rightDefault);
		right.setTooltip(tip(rightTipKey));
		this.addRenderableWidget(right);
		return y + rowH;
	}


	private void toggle(int x, int y, int w, String labelKey, String tipKey, boolean initial,
			java.util.function.Consumer<Boolean> onChange) {
		CycleButton<Boolean> button = CycleButton.builder((Boolean v) -> Component.translatable(v ? "options.on" : "options.off")
				.withStyle(v ? ChatFormatting.GREEN : ChatFormatting.RED), initial)
				.withValues(List.of(Boolean.TRUE, Boolean.FALSE))
				.create(x, y, w, 20, Component.translatable(labelKey),
						(button2, value) -> onChange.accept(value));
		button.setTooltip(tip(tipKey));
		this.addRenderableWidget(button);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (this.height < 320) {
			// Tiny screen: title only, no logo — the space belongs to
			// the controls.
			graphics.centeredText(this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);
			return;
		}
		// Logo: a small sun (disc + rays, a noon sun) beside the
		// title, and the credit line under it. All drawn in code, no assets.
		int titleW = this.font.width(this.title);
		// Title and icon are centred as one group: the group is the
		// title plus 26 px on its left (the icon's 17 px span and the
		// 9 px gap), so the pair shifts 13 px right of centre — at
		// 9 px the group sat ~4 px left of centre.
		int cx = this.width / 2 + 13;
		int iconX = cx - titleW / 2 - 18;
		int iconY = 28;
		for (int i = 0; i < 8; i++) {
			double a = Math.toRadians(i * 45.0);
			int rx = iconX + (int) Math.round(Math.cos(a) * 8);
			int ry = iconY + (int) Math.round(Math.sin(a) * 8);
			graphics.fill(rx, ry, rx + 1, ry + 1, 0xFFFFD24D);
		}
		for (int dy = -4; dy <= 4; dy++) {
			int half = (int) Math.sqrt(16 - dy * dy);
			graphics.fill(iconX - half, iconY + dy, iconX + half + 1, iconY + dy + 1, 0xFFFFD24D);
		}
		graphics.centeredText(this.font, this.title, cx, 24, 0xFFFFFFFF);
		graphics.centeredText(this.font, this.byline,
				this.width / 2, 40, 0xFF808080);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (this.maxScrollPx > 0 && scrollY != 0.0) {
			int rowH = this.height < 320 ? 20 : this.height < 360 ? 22 : 24;
			int next = this.scrollPx - (int) Math.signum(scrollY) * rowH;
			next = Math.max(0, Math.min(this.maxScrollPx, next));
			if (next != this.scrollPx) {
				this.scrollPx = next;
				this.rebuildWidgets();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void tick() {
		super.tick();
		// The Reset arm expires on its own: without this, the
		// button kept saying "Click again to reset" after the
		// window closed, while the next click only re-armed.
		if (this.resetArmNanos != 0 && System.nanoTime() - this.resetArmNanos >= 3_000_000_000L) {
			this.resetArmNanos = 0;
			// Relabel in place: a full rebuild here would destroy
			// a slider the user happens to be dragging at the
			// moment the arm expires.
			if (this.resetButton != null) {
				this.resetButton.setMessage(resetLabel(false));
			}
		}
	}

	@Override
	public void onClose() {
		this.config.save();
		Minecraft.getInstance().gui.setScreen(this.parent); // plain setter: setScreenAndShow forces a frame (flicker)
	}

	@Override
	public void removed() {
		// onClose covers the normal exit, but a screen replaced
		// without closing (or a disconnect with settings open) skips
		// it — and every change here applies live, so an unsaved
		// session would silently vanish on the next launch.
		this.config.save();
		super.removed();
	}

	/** A real slider: AbstractSliderButton with a continuous range, the
	 * value applied live on every drag (not only on release), so the
	 * scrub feel changes under the finger. */
	private static final class HermesSlider extends AbstractSliderButton {
		private final double min;
		private final double max;
		private final DoubleConsumer onChange;
		private final Function<Double, String> format;
		private final Component label;
		private final double defaultValue;

		HermesSlider(int x, int y, int width, Component label, double min, double max,
				double initial, DoubleConsumer onChange, Function<Double, String> format, double defaultValue) {
			super(x, y, width, DEFAULT_HEIGHT, Component.empty(),
					Math.min(1.0, Math.max(0.0, (initial - min) / (max - min))));
			this.min = min;
			this.max = max;
			this.onChange = onChange;
			this.format = format;
			this.label = label;
			this.defaultValue = defaultValue;
			this.updateMessage();
		}

		private double currentValue() {
			return this.min + this.value * (this.max - this.min);
		}

		@Override
		protected void applyValue() {
			this.onChange.accept(this.currentValue());
		}

		// No setValue override: AbstractSliderButton.setValue already calls
		// applyValue() whenever the value actually changes (verified in the
		// 26.3 bytecode), so the old override applied every drag twice.

		@Override
		protected void updateMessage() {
			// Gold value = "you changed this from the standard
			// setting"; plain = still standard. The comparison
			// uses the FORMATTED text — what the user sees and
			// what the setting rounds to — not the raw drag
			// position: a slider displaying "120 ms" IS at its
			// 120 ms default, even if the drag value is 120.37.
			// Updates live while dragging, so sliding back to
			// the default turns it plain again.
			String shown = this.format.apply(this.currentValue());
			Component value = Component.literal(shown);
			if (!shown.equals(this.format.apply(this.defaultValue))) {
				value = value.copy().withStyle(ChatFormatting.GOLD);
			}
			this.setMessage(Component.literal(this.label.getString() + ": ").append(value));
		}
	}
}
