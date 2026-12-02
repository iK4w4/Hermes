package com.ik4w4.hermes;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import com.ik4w4.hermes.mixin.GuiGraphicsExtractorAccessor;

/**
 * HERMES's sky wheel: hold the wheel key (default middle mouse,
 * rebindable in Controls), aim, release to confirm. TIME ONLY —
 * weather is not the wheel's business.
 *
 * <p><b>The layout is the logic.</b> Four presets sit where the
 * sun sits: Sunrise left, Noon top, Sunset right, Midnight
 * bottom — the sun's own path, so a position IS its meaning.
 * Each segment carries its name as text, and the centre shows
 * the time.
 *
 * <p><b>The centre is a dead zone.</b> The cursor sits in the
 * centre when the wheel opens (the game centres it), so the
 * centre must mean NOTHING: hovering it previews nothing, and
 * releasing there cancels. This is the pie-menu canon (Blender's
 * pies, weapon wheels): the place you start is the place that
 * does nothing, so merely opening the wheel can never change
 * the sky. An earlier build put Real in the centre — holding
 * the key started handing the sky back at once, and any release
 * confirmed it. A reset is not a time of day and does not belong
 * on the sun's path at all.
 *
 * <p><b>Real is a button, not a segment.</b> Below the wheel, a
 * separate pill button labelled Real Sky: a different kind of
 * action (handing the sky back) gets a different kind of control
 * (a button, deliberately moved to and released on), never
 * mixed into the directional choice.
 *
 * <p><b>Hovering changes nothing.</b> Aiming at a segment only
 * highlights it and shows its time in the centre — the sky does
 * not move. The sky changes ONLY on the release: release on a
 * segment and the sky glides to that preset (the shortest path,
 * at most half a day, one direction, landing on the preset
 * exactly); release on Real hands the time back; release
 * anywhere else, or Esc, cancels and nothing has moved, ever.
 * (An earlier build previewed on hover and glided back on
 * cancel — the return landed minutes off the original moment,
 * and merely looking at a segment moved the sky. Both are gone:
 * no preview, no restore, nothing to restore.)
 *
 * <p><b>One driver, one path:</b> every frame, {@link #update}
 * recomputes the selection from the mouse position. The
 * release event's own position is fed through the same driver
 * as a final settle — never a side path — so the highlight the
 * player sees is the selection the release will confirm,
 * changed in the same place. A release inside the confirm
 * grace cancels instead — a slipped click confirms nothing.
 *
 * <p><b>Drawing:</b> one {@link HermesWheelRenderState} element
 * of sector strips through the GUI pipeline (disc, highlight
 * wedge, rings, separators, centre), the labels as text, and
 * the Real pill as plain fills. One layout function serves
 * both; the drawing fades in over the FINAL geometry (fade
 * only, no growth), and hit-testing uses that same geometry, so
 * the selection can never flip under a resting cursor.
 */
public class HermesWheelScreen extends Screen {
	private static final int WHEEL_BG = 0xC0101018; // dark translucent disc
	private static final int CENTRE_BG = 0xD81A1C26;
	private static final int PILL_BG = 0xD81A1C26;
	private static final int RIM = 0x80FFFFFF;
	private static final int HAIRLINE = 0x40FFFFFF;
	private static final int TEXT = 0xFFE8EAF0;
	private static final int TEXT_DISABLED = 0xFF606060;

	/** The Real pill's size and its gap below the wheel. */
	private static final int PILL_W = 116;
	private static final int PILL_H = 20;
	private static final int PILL_GAP = 14;

	/**
	 * A release within this long of the wheel opening AND with no
	 * aim shown is not a confirm — it is a click that slipped past
	 * the hold delay (a heavy click, a lag spike). It cancels
	 * instead. A release WITH aim (the mouse genuinely moved onto
	 * something) is deliberate at any age — instant key bindings
	 * open the wheel on the press, and a fast flick-release is
	 * exactly how they are meant to be used.
	 */
	private static final long CONFIRM_GRACE_MS = 250;

	private static final int NONE = -2; // no selection (time not allowed here)
	private static final int DEAD = -1; // the centre: cancel, no preview
	private static final int REAL = 4; // the pill below the wheel

	/** A time preset: where it sits (the sun's path), what it sets. */
	public enum Segment {
		SUNSET(0.0, "hermes.wheel.sunset", 12000, 0xFFFF7A1A),
		MIDNIGHT(90.0, "hermes.wheel.midnight", 18000, 0xFF9BB8E8),
		SUNRISE(180.0, "hermes.wheel.sunrise", 0, 0xFFFFB84D),
		NOON(270.0, "hermes.wheel.noon", 6000, 0xFFFFD24D);

		public final double angleDegrees; // screen coords: 0 = right, clockwise
		/** Cached label: Component.translatable() per frame was an allocation in the render hook. */
		public final Component label;
		public final int presetTicks;
		/** The preset's time as text, computed once: formatTime is a String.format, never per frame. */
		public final String timeText;

		/** This segment's accent colour (built in — the wheel's
		 * colours are part of its design, not a setting). */
		public final int accent;

		Segment(double angleDegrees, String labelKey, int presetTicks, int accent) {
			this.angleDegrees = angleDegrees;
			this.label = Component.translatable(labelKey);
			this.presetTicks = presetTicks;
			this.timeText = HermesClock.formatTime(presetTicks);
			this.accent = accent;
		}
	}

	/** Cached: Segment.values() allocates a new array per call — never in render. */
	private static final Segment[] SEGMENTS = Segment.values();
	private static final Component REAL_LABEL = Component.translatable("hermes.wheel.real");
	/** The Real pill's accent (built in, like the segment colours). */
	private static final int REAL_ACCENT = 0xFF7AD98A;

	/** The wheel's life in three phases: open, animating closed, done. */
	private enum Phase { OPEN, CLOSING, DONE }

	private final HermesClock clock;
	// Two clocks for two jobs. createdNanos (constructor) drives
	// the confirm GRACE: a slipped click is a physical event timed
	// from the open, and a presentation stall must not stretch
	// the grace over a deliberate release seconds later.
	// openedNanos drives the open ANIMATION and is stamped on the
	// FIRST extracted frame — stamping it at construction let any
	// delay before presentation silently eat the ease, so the
	// wheel popped in part-grown. 0 = not presented yet.
	private final long createdNanos = System.nanoTime();
	private long openedNanos;

	private double lastMouseX; // for a keyboard-bound wheel key's release,
	private double lastMouseY; // which carries no position of its own
	private boolean mouseSeen; // update() has run at least once (the seed is set)
	private double seedX; // the first frame's (synthetic, resynced) position
	private double seedY;
	private boolean aimLive; // the mouse has genuinely moved since open
	private HermesWheelRenderState renderState; // reused across frames
	private int renderStateW = -1;
	private int renderStateH = -1;
	private long centreTimeKey = Long.MIN_VALUE; // formatTime cache
	private String centreTimeText = "";
	private int selected = DEAD; // the cursor starts in the centre: dead
	private long lastTickNanos;
	private Phase phase = Phase.OPEN;
	private long closeNanos;

	public HermesWheelScreen(HermesClock clock) {
		super(Component.translatable("hermes.wheel.title"));
		this.clock = clock;
	}

	// -- the driver ---------------------------------------------------------

	/**
	 * The wheel's one logic path, run once per frame (and once at
	 * release, with {@code settle}). Recomputes the selection from
	 * the mouse position — and that is ALL it does: the sky never
	 * moves from here. Only the release confirms.
	 */
	private void update(double mouseX, double mouseY, boolean settle) {
		this.lastMouseX = mouseX;
		this.lastMouseY = mouseY;
		if (!this.mouseSeen) {
			// The first position a fresh screen is handed is the
			// mouse handler's resynced position (the desktop cursor
			// re-seeded at the grab release) — synthetic, not aim.
			// Seed on it; vanilla distrusts the first move the same
			// way (MouseHandler.ignoreFirstMove).
			this.mouseSeen = true;
			this.seedX = mouseX;
			this.seedY = mouseY;
		}
		if (this.phase != Phase.OPEN) {
			return;
		}
		if (!this.aimLive && (Math.hypot(mouseX - this.seedX, mouseY - this.seedY) > 3.0
				|| graceAgeMs() >= CONFIRM_GRACE_MS)) {
			// The mouse genuinely moved — or the grace has passed,
			// after which wherever the cursor rests IS the aim (a
			// fast flick that landed before the first frame seeded
			// on its target; it must still highlight, and release
			// must still confirm it).
			this.aimLive = true;
		}
		// Until then, the only selection is the dead centre — the
		// resync position can never flash a highlight wedge for a
		// frame, and a no-move release can never confirm whatever
		// the synthetic seed position happened to sit on. This
		// holds for the settle too: no movement, no confirm.
		int next = !this.aimLive ? DEAD : segmentAt(mouseX, mouseY);
		if (next != this.selected) {
			this.selected = next;
			// A real segment here means aimLive is true (without it
			// next is DEAD), so the grace test the tick once carried
			// could never say no; only the settle is a real gate.
			if (next != NONE && next != DEAD && !settle) {
				playTick();
			}
		}
	}

	/** Milliseconds since the wheel was created (the confirm grace runs on this). */
	private long graceAgeMs() {
		return (System.nanoTime() - this.createdNanos) / 1_000_000L;
	}

	// -- input --------------------------------------------------------------

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (this.phase != Phase.OPEN || !HermesMod.isWheelKeyMouseRelease(event)) {
			return false;
		}
		onWheelKeyReleased(event.x(), event.y());
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (this.phase != Phase.OPEN || !HermesMod.isWheelKeyKeyboardRelease(event)) {
			return super.keyReleased(event);
		}
		onWheelKeyReleased(this.lastMouseX, this.lastMouseY);
		return true;
	}

	/**
	 * The screen's own housekeeping, per tick. Two jobs:
	 *
	 * <p>1. Backstop for a release event that never arrives (focus
	 * change): the PHYSICAL key state says the hold is over, so
	 * the release happens here. Physical is the operative word —
	 * see {@link HermesMod#wheelKeyDown}: KeyMapping state is
	 * wiped by the very setScreen that opened this wheel, so a
	 * mapping-based check reads "released" on the first tick no
	 * matter what the finger is doing (the open/close strobe
	 * that this rewrite removes). The hardware truth needs no
	 * arming and no priming: it is true from the first tick to
	 * the real release.
	 *
	 * <p>2. Close: when the close animation is done (or has
	 * overrun badly because frames stalled), the screen closes
	 * ITSELF — vanilla screens close from their own tick the
	 * same way. There is no flag-and-poll handshake with the
	 * mod's tick to desync.
	 */
	@Override
	public void tick() {
		super.tick();
		if (this.phase == Phase.DONE) {
			Minecraft.getInstance().gui.setScreen(null);
			return;
		}
		if (this.phase == Phase.CLOSING) {
			double closeMs = Math.max(1.0, HermesConfig.get().wheelCloseMs);
			if ((System.nanoTime() - this.closeNanos) / 1_000_000.0 > closeMs + 250.0) {
				this.phase = Phase.DONE;
				Minecraft.getInstance().gui.setScreen(null);
			}
			return;
		}
		if (!HermesMod.wheelKeyDown()) {
			onWheelKeyReleased(this.lastMouseX, this.lastMouseY);
		}
	}

	/** The wheel key came up — mouse or keyboard, whichever it is
	 * bound to. Inside the grace window this is a slipped click and
	 * cancels; past it, the aimed direction or the Real pill
	 * confirms and the centre cancels. */
	private void onWheelKeyReleased(double x, double y) {
		if (this.phase != Phase.OPEN) {
			return;
		}
		// Aim can arrive WITH the release (a flick faster than a
		// frame never ran update): judge it by the release position
		// against the seed before applying the grace.
		boolean aimed = this.aimLive || (this.mouseSeen
				&& Math.hypot(x - this.seedX, y - this.seedY) > 3.0);
		if (graceAgeMs() < CONFIRM_GRACE_MS && !aimed) {
			cancel();
			return;
		}
		// Settle the selection at the release position itself, through
		// the same driver the frames use — never a side path. If no
		// frame ever delivered a position (a lost release plus a
		// render stall right at open), settle at the centre: the
		// dead zone, which cancels and changes nothing.
		if (!this.mouseSeen) {
			Layout layout = layout();
			x = layout.cx();
			y = layout.cy();
		}
		update(x, y, true);
		if (this.selected == NONE || this.selected == DEAD) {
			cancel();
		} else {
			confirm();
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE || event.keycode() == InputConstants.KEY_ESCAPE) {
			cancel();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false; // we handle Esc in keyPressed so the cancel runs
	}

	@Override
	public boolean isPauseScreen() {
		return false; // the world keeps running behind the wheel
	}

	@Override
	public void onClose() {
		if (this.phase == Phase.OPEN) {
			cancel();
		}
	}

	/** Close without touching the clock: used when the world changed
	 * under the open wheel — the clock has already been reset for
	 * the new world; a cancel would be a no-op anyway (a cancel
	 * never moves the sky), but the phase ends at once, with no
	 * close animation on a world that is gone. */
	public void discardQuietly() {
		this.phase = Phase.DONE;
	}

	@Override
	public void removed() {
		// Replaced by another screen (the death screen is the
		// concrete case) without onClose: nothing was ever applied,
		// so there is nothing to undo — and a removed screen never
		// extracts again, so the close animation could never run
		// anyway. End the phase outright.
		if (this.phase == Phase.OPEN) {
			this.phase = Phase.DONE;
		}
		super.removed();
	}

	// -- selection ------------------------------------------------------------

	/**
	 * The wheel's geometry for a given open-animation scale — the
	 * ONE source both the drawing and the hit test read, so they
	 * cannot disagree. The whole composition (wheel + gap + pill)
	 * is centred as a unit, and the radius shrinks to fit when the
	 * screen is too small: unclamped, at small GUI heights the
	 * wheel ran off the top and bottom and the Real pill landed
	 * below the screen entirely, drawn and hit-tested off-screen.
	 */
	private record Layout(int cx, int cy, double outer, double inner) {
	}

	private Layout layout() {
		HermesConfig config = HermesConfig.get();
		double outerWanted = Math.max(1.0, config.wheelOuterRadius);
		double availH = this.height - (PILL_GAP + PILL_H + 8);
		double outer = Math.min(outerWanted,
				Math.min(this.width / 2.0 - 4.0, availH / 2.0));
		outer = Math.max(24.0, outer);
		double inner = config.wheelInnerRadius * (outer / outerWanted);
		// The two radii are clamped independently in config, so a
		// legal pair (wheel 40, centre 48) would put the centre
		// OUTSIDE the rim: the segment annulus vanishes, nothing
		// can ever be selected, and the labels/highlight invert.
		// The centre always leaves a usable segment band.
		inner = Math.min(inner, Math.max(8.0, outer - 12.0));
		double totalH = 2.0 * outer + PILL_GAP + PILL_H;
		int cx = this.width / 2;
		int cy = (int) Math.round((this.height - totalH) / 2.0 + outer);
		return new Layout(cx, cy, outer, inner);
	}

	/** The Real pill's top edge for the given layout. */
	private static int pillTop(Layout layout) {
		return layout.cy() + (int) Math.round(layout.outer()) + PILL_GAP;
	}

	/** Selection is DIRECTION, not position. The cursor starts
	 * at the wheel's centre (the game centres it when a screen
	 * opens), so the direction the player pushes the mouse IS
	 * the choice: push right, get Sunset — a flick of any length,
	 * clear across the screen, counts the same as a careful aim
	 * inside the ring. Distance never selects and never cancels;
	 * only the centre is dead (release there, or Esc, cancels),
	 * and the Real pill owns the column below the wheel. The
	 * angle picks the nearest segment (sun-path positions), with
	 * hysteresis so the boundary never flickers. */
	private int segmentAt(double mouseX, double mouseY) {
		if (!this.clock.timeAllowed()) {
			return NONE;
		}
		HermesConfig config = HermesConfig.get();
		Layout layout = layout();
		int cx = layout.cx();
		int cy = layout.cy();
		double inner = layout.inner();
		// The pill first — but ONLY the pill: its box, a small
		// margin, and a short overshoot zone below it. An earlier
		// build let the pill's column run to the bottom of the
		// screen, and a down-left flick for Midnight that crossed
		// the column confirmed Real instead — the one selection
		// that erases a set sky. Below the overshoot zone the
		// angle decides again, like everywhere else. The box is
		// wider while Real is already selected (stickiness), so
		// jitter on its edge cannot flicker the selection.
		int top = pillTop(layout);
		int pad = this.selected == REAL ? 10 : 6;
		int below = this.selected == REAL ? PILL_H + 16 : PILL_H + 10;
		if (mouseX >= cx - PILL_W / 2 - pad && mouseX < cx + PILL_W / 2 + pad
				&& mouseY >= top - pad && mouseY < top + below) {
			return REAL;
		}
		double dx = mouseX - cx;
		double dy = mouseY - cy;
		double dist = Math.hypot(dx, dy);
		if (dist <= inner) {
			return DEAD;
		}
		double angle = Math.toDegrees(Math.atan2(dy, dx));
		if (angle < 0.0) {
			angle += 360.0;
		}
		int candidate = (int) Math.round(angle / 90.0) % 4;
		if (candidate == this.selected || this.selected < 0 || this.selected == REAL) {
			return candidate;
		}
		// Hysteresis: only switch when the mouse is past the diagonal
		// boundary between the current segment and the candidate by
		// the configured margin.
		double boundary = SEGMENTS[this.selected].angleDegrees + 45.0;
		if (candidate == (this.selected + 3) % 4) {
			boundary = SEGMENTS[this.selected].angleDegrees - 45.0;
		}
		double past = angularDistance(boundary, angle);
		double dir = angularDelta(this.selected, candidate);
		if (dir == 0.0) {
			return candidate; // mouse teleported across the wheel: switch at once
		}
		if (dir > 0 && past >= config.wheelHysteresisDegrees && angleIsBeyond(angle, boundary, 1.0)) {
			return candidate;
		}
		if (dir < 0 && past >= config.wheelHysteresisDegrees && angleIsBeyond(angle, boundary, -1.0)) {
			return candidate;
		}
		return this.selected;
	}

	/** Smallest absolute angular distance between two angles, in degrees. */
	private static double angularDistance(double a, double b) {
		double d = (b - a) % 360.0;
		if (d > 180.0) {
			d -= 360.0;
		} else if (d < -180.0) {
			d += 360.0;
		}
		return Math.abs(d);
	}

	/** +1 if candidate is the next segment clockwise from current, -1 if counter. */
	private static double angularDelta(int current, int candidate) {
		if (candidate == (current + 1) % 4) {
			return 1.0;
		}
		if (candidate == (current + 3) % 4) {
			return -1.0;
		}
		return 0.0; // jumped (mouse teleported): switch immediately
	}

	/** True when angle lies past boundary in the given rotational direction. */
	private static boolean angleIsBeyond(double angle, double boundary, double direction) {
		double d = (angle - boundary) % 360.0;
		if (d > 180.0) {
			d -= 360.0;
		} else if (d < -180.0) {
			d += 360.0;
		}
		return direction > 0 ? d > 0.0 : d < 0.0;
	}

	// -- confirm / cancel ------------------------------------------------------

	private void confirm() {
		if (this.phase != Phase.OPEN) {
			return;
		}
		this.phase = Phase.CLOSING;
		this.closeNanos = System.nanoTime();
		// THE click: the sky starts moving only now, and keeps
		// gliding after the wheel closes so the player watches it
		// land. A confirmed preset freezes where it lands (when
		// the freeze setting is on) — armed after the glide starts,
		// engaged by the clock on the landing frame (or at once,
		// if the sky is already there). Real never freezes: it
		// hands the sky back, and the glide home clears the freeze.
		double seconds = HermesConfig.get().previewSeconds;
		if (this.selected == REAL) {
			this.clock.glideOffsetTo(0.0, seconds);
		} else if (this.selected >= 0) {
			this.clock.glideToDayTime(SEGMENTS[this.selected].presetTicks, seconds);
			if (HermesConfig.get().freezeEnabled) {
				this.clock.armFreezeAfterGlide();
			}
		}
		playConfirm();
	}

	private void cancel() {
		if (this.phase != Phase.OPEN) {
			return;
		}
		this.phase = Phase.CLOSING;
		this.closeNanos = System.nanoTime();
		// Nothing to restore: hovering never moved the sky, so a
		// cancel is just the wheel going away. (The restore glides
		// of earlier builds existed only to undo their own hover
		// previews — and landed minutes off. Gone with them.)
	}

	private void playTick() {
		if (!HermesConfig.get().soundsEnabled) {
			return;
		}
		long now = System.nanoTime();
		if (now - this.lastTickNanos < HermesConfig.get().wheelTickGapMs * 1_000_000L) {
			return;
		}
		this.lastTickNanos = now;
		Minecraft.getInstance().getSoundManager()
				.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	private void playConfirm() {
		if (!HermesConfig.get().soundsEnabled) {
			return;
		}
		Minecraft.getInstance().getSoundManager()
				.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.8F));
	}

	// -- rendering -------------------------------------------------------------

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		// No vanilla dim/dirt: the wheel draws its own soft vignette.
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		if (this.openedNanos == 0L) {
			this.openedNanos = now; // the animation starts at presentation, not construction
		}
		if (this.phase == Phase.CLOSING) {
			double closeT = (now - this.closeNanos) / Math.max(1.0, HermesConfig.get().wheelCloseMs * 1_000_000.0);
			if (closeT >= 1.0) {
				// Animation done: stop drawing; the screen's own
				// tick closes it (setScreen during render is unsafe).
				this.phase = Phase.DONE;
				return;
			}
			drawWheel(graphics, 1.0 - closeT);
			return;
		}
		if (this.phase == Phase.DONE) {
			return;
		}
		update(mouseX, mouseY, false);
		double openT = Math.min(1.0, (now - this.openedNanos) / Math.max(1.0, HermesConfig.get().wheelOpenMs * 1_000_000.0));
		drawWheel(graphics, easeOutQuint(openT));
	}

	private void drawWheel(GuiGraphicsExtractor graphics, double alphaScale) {
		HermesConfig config = HermesConfig.get();
		// Fade only — the geometry is final from the first frame.
		// An earlier build also GREW the wheel from 85%: the drawn
		// disc and pill then disagreed with the (final) hit-test
		// geometry for the whole animation — the visible pill's top
		// strip did not highlight, an invisible strip below it did.
		// One geometry, one truth; the ease lives in the alpha.
		Layout layout = layout();
		int cx = layout.cx();
		int cy = layout.cy();
		double outer = layout.outer();
		double inner = layout.inner();
		boolean allowed = this.clock.timeAllowed();

		// Soft vignette first (extractor fills, below the geometry).
		int dim = withAlpha(0x60101014, alphaScale);
		graphics.fill(0, 0, this.width, this.height, dim);

		if (this.renderState == null || this.renderStateW != this.width || this.renderStateH != this.height) {
			this.renderState = new HermesWheelRenderState(0, 0, this.width, this.height);
			this.renderStateW = this.width;
			this.renderStateH = this.height;
		}
		HermesWheelRenderState state = this.renderState;
		state.reset();
		state.disc(cx, cy, outer, withAlpha(WHEEL_BG, alphaScale));
		if (allowed && this.selected >= 0 && this.selected != REAL) {
			Segment segment = SEGMENTS[this.selected];
			state.sector(cx, cy, inner + 2, outer - 2,
					segment.angleDegrees - 45.0, segment.angleDegrees + 45.0, 2.0,
					withAlpha(segment.accent, alphaScale * 0.38));
		}
		state.sector(cx, cy, outer - 1.5, outer, 0.0, 360.0, 6.0, withAlpha(RIM, alphaScale));
		for (int k = 0; k < 4; k++) {
			double boundary = 45.0 + k * 90.0;
			state.sector(cx, cy, inner + 3, outer - 3, boundary - 0.7, boundary + 0.7, 1.4,
					withAlpha(HAIRLINE, alphaScale));
		}
		state.disc(cx, cy, inner, withAlpha(CENTRE_BG, alphaScale));
		state.sector(cx, cy, inner - 1.0, inner, 0.0, 360.0, 6.0, withAlpha(RIM, alphaScale));
		((GuiGraphicsExtractorAccessor) graphics).hermes$guiRenderState().addGuiElement(state);

		// Labels: the segment names on their segments.
		double labelR = (inner + outer) / 2.0;
		for (Segment segment : SEGMENTS) {
			double rad = Math.toRadians(segment.angleDegrees);
			int lx = cx + (int) Math.round(Math.cos(rad) * labelR);
			int ly = cy + (int) Math.round(Math.sin(rad) * labelR);
			int color = !allowed ? TEXT_DISABLED
					: this.selected >= 0 && this.selected != REAL && SEGMENTS[this.selected] == segment
							? segment.accent : TEXT;
			graphics.centeredText(this.font, segment.label, lx, ly - 4, withAlpha(color, alphaScale));
		}
		// Centre: the time — the hovered preset's in its accent while
		// aiming, otherwise the sky's current time. The centre is
		// dead: nothing here arms, tints, or confirms.
		String centreTime;
		int centreColor;
		if (allowed && this.selected >= 0 && this.selected != REAL) {
			centreTime = SEGMENTS[this.selected].timeText;
			centreColor = SEGMENTS[this.selected].accent;
		} else if (!allowed) {
			centreTime = currentTimeText();
			centreColor = TEXT_DISABLED;
		} else {
			centreTime = currentTimeText();
			centreColor = TEXT;
		}
		graphics.centeredText(this.font, centreTime, cx, cy - 4, withAlpha(centreColor, alphaScale));

		// The Real pill: its own button, below the wheel. Hovered,
		// it takes the Real accent; otherwise it sits quiet.
		int top = pillTop(layout);
		int left = cx - PILL_W / 2;
		boolean realHovered = allowed && this.selected == REAL;
		graphics.fill(left, top, left + PILL_W, top + PILL_H,
				withAlpha(realHovered ? REAL_ACCENT : PILL_BG, realHovered ? alphaScale * 0.5 : alphaScale));
		graphics.outline(left, top, PILL_W, PILL_H,
				withAlpha(realHovered ? REAL_ACCENT : RIM, alphaScale));
		graphics.centeredText(this.font, REAL_LABEL, cx, top + (PILL_H - 8) / 2,
				withAlpha(!allowed ? TEXT_DISABLED : realHovered ? REAL_ACCENT : TEXT, alphaScale));
	}

	/** The sky's current time as text, cached per game-minute:
	 * formatTime is a String.format and the wheel redraws every
	 * frame, so the string is rebuilt only when it changes. */
	private String currentTimeText() {
		double visual = this.clock.visualTime();
		// The key must match formatTime's arithmetic exactly
		// (t/1000 = hour, (t%1000)*60/1000 = minute): a plain
		// floor(visual * 0.06) key flips up to a tick BEFORE the
		// displayed minute does and then lags it — the HUD's cache
		// already learned this; this is the same computation.
		long t = Math.floorMod((long) Math.floor(visual), 24000L);
		long key = (t / 1000) * 60 + (t % 1000) * 60 / 1000;
		if (key != this.centreTimeKey) {
			this.centreTimeKey = key;
			this.centreTimeText = HermesClock.formatTime(visual);
		}
		return this.centreTimeText;
	}

	private static double easeOutQuint(double t) {
		double u = 1.0 - t;
		return 1.0 - u * u * u * u * u;
	}

	/** Scale a colour's alpha byte by the animation progress. */
	private static int withAlpha(int argb, double scale) {
		int a = (int) Math.round(((argb >>> 24) & 0xFF) * Math.max(0.0, Math.min(1.0, scale)));
		return (a << 24) | (argb & 0x00FFFFFF);
	}
}
