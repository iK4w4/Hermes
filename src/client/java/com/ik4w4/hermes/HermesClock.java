package com.ik4w4.hermes;

import net.minecraft.client.multiplayer.ClientLevel;

/**
 * The visual clock: the offset model.
 *
 * <p>Never stores an absolute fake time. Visual time = server-interpolated
 * time + OFFSET, offset a double normalised to (-12000, +12000]
 * whenever no glide is in flight (a glide carries it outside
 * that range mid-flight — whole-day shifts are invisible in
 * the sky timelines — and the landing normalises). Scrubbing
 * animates the offset; resync animates it back to 0. Everything advances by
 * real elapsed frame time (nanoTime deltas), never quantised to ticks.
 */
public final class HermesClock {
	public static final double DAY_TICKS = 24000.0;
	public static final double TICKS_PER_SECOND = 20.0;

	private double serverTime; // fractional ticks, re-anchored every game tick
	// The moment the freeze holds: while frozen, every frame re-pins
	// the offset so visualTime() equals this, whatever the server
	// clock does. A closed loop, not a delta estimate — the earlier
	// walk-the-offset-backwards design drifted whenever the client
	// clock's anchor steps did not match the frame flow exactly.
	private double frozenVisualTime;
	private double offset; // (-12000, +12000]
	// Scrub speed is the VISUAL TIME speed (ticks/s), signed: +8000 means
	// the sky runs forward at 8000 ticks/s, -8000 backward, 20 = normal
	// flow. Rest is TICKS_PER_SECOND, not 0 — the offset advances at
	// (scrubSpeed - 20), so rest means the offset holds still.
	private double scrubSpeed = TICKS_PER_SECOND;
	private double scrubAccel; // d(scrubSpeed)/dt, the spring's velocity
	private int scrubDir; // -1, 0, +1
	// Spool state: the speed eases from spoolStart to spoolTarget over
	// the configured spool time, smoothstep(0..1) — so 0->max really takes
	// spoolUpSeconds. The speed is SIGNED: a direction flip (up->down)
	// re-spools from +max to -max through zero instead of snapping the
	// sky's velocity instantly.
	private double spoolStart;
	private double spoolTarget;
	private double spoolElapsed;
	private boolean spooling;
	// Release settle: ONE-SIDED spring. The scrub speed approaches rest
	// but NEVER crosses it, so the visual time only ever travels toward
	// where it stops — the clock number can rise to 12:00 and stay, it
	// can never fall back to 11:45. (The earlier underdamped spring let
	// the speed dip past rest, which ran the sky backwards for a
	// moment; the user read that as the number glitching.) The bounce
	// feel now lives where it belongs: in the deceleration curve's
	// shape, in the landing IMPACT (thud + OSD shake) at the moment the
	// speed reaches rest, and in the OSD shake itself — never in the
	// time value. Two refinements: the approach damping scales with
	// the release energy (a gentle release settles gently), and as the
	// speed nears rest the damping ramps up to ~1.05 (soft landing),
	// so it glides in instead of slamming into the one-sided clamp
	// that guarantees the no-crossing rule.

	/** Approach damping for the release settle. At full bounce and
	 * full release energy it is zeta 0.55; the Bounce slider (0..1)
	 * fades it to 1.0. The soft-landing ramp near rest is applied by
	 * the caller. */
	static double releaseZeta(double releasePeak, double maxSpeed) {
		double bounce = Math.min(1.0, Math.max(0.0, HermesConfig.get().releaseBounce));
		double energy = maxSpeed > 0.0 ? Math.min(1.0, Math.max(0.0, releasePeak / maxSpeed)) : 0.0;
		return 1.0 - 0.45 * bounce * (0.35 + 0.65 * energy);
	}
	private double resyncFrom;
	private double resyncElapsed;
	private boolean resyncing;

	// Glide (wheel confirm travel): easeInOutCubic over
	// glideSeconds. Retargeting mid-flight simply restarts the
	// ease from the current position — an earlier version blended
	// with a velocity-carrying Hermite curve, whose start-velocity
	// term could swing the sky PAST the target and loop extra
	// time; a plain restart cannot overshoot, ever.
	//
	// Two modes. OFFSET mode eases the offset from glideFrom to
	// glideTarget (the Real glide home: the target is an offset,
	// 0, by definition exact). DAY mode eases the VISUAL TIME from
	// glideFromVisual by glideDelta — the shortest signed delta
	// to the target time of day, computed once at the start — and
	// derives the offset from the live server time every frame,
	// so the landing is on the preset EXACTLY: an offset glide
	// computed once lands late by however long the travel took
	// (the server clock flows underneath it), which is the
	// "came back 2-3 minutes ahead" failure.
	private boolean gliding;
	private boolean glideDayMode;
	private double glideFrom;
	private double glideTarget;
	private double glideFromVisual;
	private double glideDelta;
	private double glideElapsed;
	private double glideSeconds;
	// Freeze armed for the moment a confirmed glide lands: the flag
	// is inert while the glide travels, then holds the sky on
	// arrival (the wheel's confirm, when the freeze setting is on).
	private boolean freezeAfterGlide;

	private double hudAlpha; // 0..1, clock HUD fade
	// The clock is an OSD, not a fixture: it shows while you interact
	// and for a few seconds after (config: hudLingerSeconds), then it
	// is gone — even with the sky offset or frozen.
	private long lastInteractionNanos = -1;
	private long lastFrameNanos = -1;

	private boolean timeAllowed = true;

	// Freeze: while frozen, the offset is re-pinned every frame so
	// the visual time equals frozenVisualTime, whatever the server
	// clock does (see the pin in onFrame). Engaged after a set
	// (scrub release, wheel confirm) when the freeze setting is on,
	// or directly via freezeNow(). Cleared by resync, by
	// unfreeze(), and when a new scrub or glide takes over.
	private boolean frozen;
	// Freeze asked for at scrub release, but the release spring (the
	// bounce) owns the sky until it settles: freeze engages the moment
	// the spring lands, never by cutting it short.
	private boolean freezePending;
	private double freezePendingElapsed;
	// |scrubSpeed - rest| at the moment of release, and which side of
	// rest the speed was on: the one-sided clamp holds the speed on
	// that side, and the landing impact scales with the peak.
	private double releasePeak;
	private int releaseSide;
	// Feel: the spring's onset is blended in over ~85 ms (no jerk
	// snap at the release instant), and when the speed LANDS on rest
	// after an energetic release, an IMPACT fires — a low thud and a
	// decaying shake on the clock OSD — so the settle has a landing,
	// not just a stop.
	private double releaseElapsed;
	private boolean impactFired;
	private boolean impactSoundPending;
	private long impactNanos;
	private double impactStrength;

	public void onLevelTick(ClientLevel level) {
		this.timeAllowed = !level.dimensionType().hasFixedTime();
		// Re-anchor server time to the real clock every tick: kills drift.
		// Default clock, not overworld: the dimension's own timeline clock.
		this.serverTime = level.getDefaultClockTime();
		if (!this.timeAllowed) {
			parkScrub(); // (it zeroes scrubDir and the impact state)
			this.resyncing = false;
			this.gliding = false;
			this.frozen = false;
			this.freezePending = false;
			this.freezePendingElapsed = 0.0;
			this.freezeAfterGlide = false;
		}
	}

	/** Advance all animation by real elapsed time. Called once per frame (render thread = client thread). */
	public void onFrame() {
		long now = System.nanoTime();
		if (this.lastFrameNanos < 0) {
			this.lastFrameNanos = now;
			return;
		}
		double dt = (now - this.lastFrameNanos) / 1_000_000_000.0;
		this.lastFrameNanos = now;
		if (dt <= 0.0) {
			return;
		}
		// A hitch (window drag, GC pause, lag spike) must not teleport
		// the sky: animation integrates at most a quarter second.
		dt = Math.min(dt, 0.25);

		// Server time flows at 1x between ticks (the tick re-anchors
		// it to the real clock, which kills any flow error).
		this.serverTime += dt * TICKS_PER_SECOND;

		// Scrub press: a smoothstep ramp (ease-in on press, eases through
		// zero on a direction flip). Release: a second-order spring —
		// a spring tracking the press ramp would lag it and feel
		// sluggish, so the two phases use different curves. The offset
		// always advances at (scrubSpeed - 20), including after release,
		// so the sky decelerates smoothly instead of freezing.
		HermesConfig config = HermesConfig.get();
		double maxSpeed = config.maxScrubSpeed;
		if (this.scrubDir != 0) {
			this.resyncing = false;
			double target = this.scrubDir * maxSpeed;
			if (!this.spooling || target != this.spoolTarget) {
				this.spoolStart = this.scrubSpeed;
				this.spoolTarget = target;
				this.spoolElapsed = 0.0;
				this.spooling = true;
			}
			// (spooling is always true here: the block above just
			// set it, or it already was — no guard needed.)
			double spoolUp = config.spoolUpSeconds;
			this.spoolElapsed += dt;
			double t = Math.min(1.0, this.spoolElapsed / spoolUp);
			this.scrubSpeed = this.spoolStart
					+ (this.spoolTarget - this.spoolStart) * smoothstep01(t);
			if (t >= 1.0) {
				this.scrubSpeed = this.spoolTarget;
				this.spooling = false;
			}
			this.scrubAccel = 0.0;
		} else {
			this.spooling = false;
			double spoolDown = config.spoolDownSeconds;
			// Soft landing: as the speed closes on rest, ramp the
			// damping up to 1.05 so the last stretch glides in; the
			// one-sided clamp below is the hard guarantee behind it.
			double deviation = Math.abs(this.scrubSpeed - TICKS_PER_SECOND);
			double landT = 1.0 - Math.min(1.0,
					deviation / Math.max(40.0, 0.25 * this.releasePeak));
			double zeta = releaseZeta(this.releasePeak, maxSpeed);
			zeta += (1.05 - zeta) * landT * landT;
			// Soft attack: the spring's stiffness ramps in over the
			// first ~85 ms after release (and its base is gentler
			// than before), so the deceleration leans in instead of
			// snapping — the motion reads liquid, not mechanical.
			this.releaseElapsed += dt;
			double blendT = Math.min(1.0, this.releaseElapsed / 0.085);
			double blend = blendT * blendT * (3.0 - 2.0 * blendT);
			double omega = (2.4 / (zeta * spoolDown)) * (0.45 + 0.55 * blend);
			springTo(TICKS_PER_SECOND, zeta, omega, dt);
			// ONE-SIDED CLAMP: the speed may reach rest, never cross
			// it. Without this, the spring's momentum carries the
			// speed past rest and the visual time runs backwards —
			// the number overshoots and comes back. With it, the time
			// travels one way only, and reaching rest IS the landing.
			boolean landed = false;
			if (this.releaseSide > 0 && this.scrubSpeed <= TICKS_PER_SECOND) {
				this.scrubSpeed = TICKS_PER_SECOND;
				this.scrubAccel = 0.0;
				landed = true;
			} else if (this.releaseSide < 0 && this.scrubSpeed >= TICKS_PER_SECOND) {
				this.scrubSpeed = TICKS_PER_SECOND;
				this.scrubAccel = 0.0;
				landed = true;
			}
			// Impact at the landing: once per release, only when the
			// release carried real energy.
			if (landed && !this.impactFired && this.releasePeak > 0.15 * maxSpeed) {
				this.impactFired = true;
				this.impactSoundPending = true;
				this.impactNanos = now;
				this.impactStrength = Math.min(1.0, this.releasePeak / maxSpeed);
			}
			// Freeze-after-settle: the settle plays out in full, and
			// freeze takes hold the moment the speed lands on rest
			// (or when a generous multiple of the settle time has
			// passed, so a pathological spring can never postpone it
			// forever).
			if (this.freezePending) {
				this.freezePendingElapsed += dt;
				// Settled needs BOTH the speed error and the spring's
				// acceleration small: the one-sided clamp puts the
				// speed exactly on rest at the landing, so this fires
				// on the landing frame; the two-condition test stays
				// as the guard for the asymptotic tail behind it.
				boolean settled = Math.abs(this.scrubSpeed - TICKS_PER_SECOND) < Math.max(2.0, 0.01 * this.releasePeak)
						&& Math.abs(this.scrubAccel) < Math.max(30.0, 0.01 * this.releasePeak);
				if (settled || this.freezePendingElapsed > spoolDown * 6.0 + 0.5) {
					this.freezePending = false;
					if (this.gliding) {
						this.freezeAfterGlide = true; // hold at the destination, not a stale pin
					} else if (!this.resyncing) {
						engageFreeze();
					}
					this.scrubSpeed = TICKS_PER_SECOND;
					this.scrubAccel = 0.0;
					// A small landing as the pause bars arrive (unless
					// the settle's own impact just fired). The strength
					// comes from THIS release's peak, not a stale one.
					if (now - this.impactNanos > 250_000_000L) {
						this.impactNanos = now;
						this.impactStrength = Math.min(0.35,
								this.releasePeak / Math.max(1.0, maxSpeed));
					}
				}
			}
		}
		this.offset += (this.scrubSpeed - TICKS_PER_SECOND) * dt;
		this.normaliseOffset();

		// Freeze hold: nothing else owns the offset right now, so pin
		// it — recompute the offset from the frozen moment and the
		// CURRENT server time. The visual time stands still by
		// construction, through hitches, sleeps and clock jumps alike.
		if (this.timeAllowed && this.frozen && this.scrubDir == 0 && !this.gliding && !this.resyncing) {
			this.offset = this.frozenVisualTime - this.serverTime;
			this.normaliseOffset();
			this.frozenVisualTime = this.serverTime + this.offset;
		}

		// Resync glide home: easeInOutCubic over the configured time.
		if (this.resyncing) {
			this.resyncElapsed += dt;
			double t = Math.min(1.0, this.resyncElapsed / saneDuration(config.resyncSeconds));
			this.offset = this.resyncFrom * (1.0 - easeInOutCubic(t));
			if (t >= 1.0) {
				this.offset = 0.0;
				this.resyncing = false;
			}
		}

		// Glide: easeInOutCubic. The ease is monotonic and the
		// delta was fixed at the start, so the sky travels it
		// exactly once, in one direction, and lands exactly.
		if (this.gliding) {
			this.glideElapsed += dt;
			double t = Math.min(1.0, this.glideElapsed / this.glideSeconds);
			double e = easeInOutCubic(t);
			if (this.glideDayMode) {
				this.offset = this.glideFromVisual + this.glideDelta * e - this.serverTime;
			} else {
				this.offset = this.glideFrom + (this.glideTarget - this.glideFrom) * e;
			}
			if (t >= 1.0) {
				this.offset = this.glideDayMode
						? this.glideFromVisual + this.glideDelta - this.serverTime
						: this.glideTarget;
				this.gliding = false;
				this.normaliseOffset();
				if (this.freezeAfterGlide) {
					this.freezeAfterGlide = false;
					engageFreeze();
				}
			}
		}

		// Clock HUD alpha (OSD model): full while an interaction owns
		// the sky (scrubbing, gliding, resyncing); the linger alpha for
		// hudLingerSeconds after the last interaction; then gone, no
		// matter what state the sky is in. Fade times are config.
		boolean settling = this.scrubDir == 0
				&& Math.abs(this.scrubSpeed - TICKS_PER_SECOND) > 0.5;
		boolean interacting = this.scrubDir != 0 || this.gliding || this.resyncing
				|| this.freezePending || settling;
		if (interacting) {
			this.lastInteractionNanos = now;
		}
		boolean lingering = this.lastInteractionNanos > 0
				&& (now - this.lastInteractionNanos) / 1_000_000_000.0 < config.hudLingerSeconds;
		double targetAlpha = interacting ? 1.0 : lingering ? config.hudDimAlpha : 0.0;
		double fadeSeconds = targetAlpha > this.hudAlpha ? config.hudFadeInSeconds : config.hudFadeOutSeconds;
		// Exponential approach instead of a linear ramp (Zoomify's
		// SmoothInterpolator pattern): fast at the start, soft at the
		// tail, so the OSD settles in instead of stopping dead. tau is a
		// third of the configured fade time, which puts ~95% of the fade
		// inside it; snap the last epsilon so it truly reaches the target.
		double tau = Math.max(0.01, fadeSeconds / 3.0);
		this.hudAlpha = targetAlpha + (this.hudAlpha - targetAlpha) * Math.exp(-dt / tau);
		if (Math.abs(this.hudAlpha - targetAlpha) < 0.004) {
			this.hudAlpha = targetAlpha;
		}
	}

	private static double smoothstep01(double t) {
		return t * t * (3.0 - 2.0 * t);
	}

	/**
	 * Second-order spring on the scrub speed: acceleration = w^2 * (target
	 * - speed) - 2*zeta*w * accel. Semi-implicit Euler, substepped so
	 * omega*h stays under 0.5 even on a hitch frame (dt up to 0.25 s),
	 * within the 64-substep cap — config's spool range keeps omega
	 * far below the cap —
	 * an unsubstepped spring would blow up there. Snaps to rest once
	 * settled, so the tail of the release bounce does not ring forever
	 * on float noise.
	 */
	private void springTo(double target, double zeta, double omega, double dt) {
		int steps = (int) Math.ceil(dt * omega / 0.5);
		if (steps < 1) {
			steps = 1;
		}
		if (steps > 64) {
			steps = 64;
		}
		double h = dt / steps;
		for (int i = 0; i < steps; i++) {
			this.scrubAccel += (omega * omega * (target - this.scrubSpeed)
					- 2.0 * zeta * omega * this.scrubAccel) * h;
			this.scrubSpeed += this.scrubAccel * h;
		}
		if (Math.abs(this.scrubSpeed - target) < 0.5 && Math.abs(this.scrubAccel) < 5.0) {
			this.scrubSpeed = target;
			this.scrubAccel = 0.0;
		}
	}

	/** Park the scrub at rest (normal flow): used when a glide or a
	 * resync takes over the offset, so a decaying scrub speed cannot
	 * fight it. */
	private void parkScrub() {
		this.scrubDir = 0;
		this.scrubSpeed = TICKS_PER_SECOND;
		this.scrubAccel = 0.0;
		this.spooling = false;
		// The release is over when something else takes the offset: a
		// parked speed satisfies the landing test, so without this the
		// interrupted spring would still "land" next frame and fire
		// its impact thud/shake with no landing.
		this.releaseSide = 0;
		this.impactFired = true;
		this.impactSoundPending = false;
	}

	public void setScrubDirection(int dir) {
		if (!this.timeAllowed) {
			dir = 0;
		}
		if (dir != 0) {
			this.resyncing = false;
			this.gliding = false;
			this.freezeAfterGlide = false;
			this.frozen = false;
			this.freezePending = false;
		} else if (this.scrubDir != 0) {
			this.releasePeak = Math.abs(this.scrubSpeed - TICKS_PER_SECOND);
			this.releaseSide = this.scrubSpeed > TICKS_PER_SECOND ? 1
					: this.scrubSpeed < TICKS_PER_SECOND ? -1 : 0;
			this.releaseElapsed = 0.0;
			this.impactFired = false;
		}
		this.scrubDir = dir;
	}

	/** A scrub key was genuinely released in-world (the mod calls
	 * this only for a real release, never for a screen opening mid-hold
	 * or a death): with the freeze setting on, freeze is now PENDING —
	 * the release spring plays its bounce out in full, and freeze
	 * engages the moment the spring settles (see onFrame). The sky
	 * ends frozen at wherever the bounce lands. */
	public void releaseScrub() {
		this.lastInteractionNanos = System.nanoTime();
		if (this.timeAllowed && HermesConfig.get().freezeEnabled) {
			this.freezePending = true;
			this.freezePendingElapsed = 0.0;
		}
	}

	/** A new world, dimension or server: every piece of visual state
	 * starts from the real sky, so nothing pinned, gliding or frozen
	 * leaks across the transition. */
	public void resetForNewWorld() {
		this.offset = 0.0;
		this.scrubDir = 0;
		parkScrub();
		this.gliding = false;
		this.freezeAfterGlide = false;
		this.resyncing = false;
		this.frozen = false;
		this.freezePending = false;
		this.freezePendingElapsed = 0.0;
		this.releasePeak = 0.0;
		// Impact + HUD state too: a thud queued the frame the world
		// changed must not play over the new world's sky, and the
		// clock OSD starts dark here.
		this.impactSoundPending = false;
		this.impactNanos = 0L;
		this.impactStrength = 0.0;
		this.hudAlpha = 0.0;
		this.lastInteractionNanos = 0L;
		this.lastFrameNanos = -1L; // first frame of the new world integrates nothing
	}

	/** Freeze the visual time where it is right now — an explicit
	 * freeze (key, settings toggle) stops even a playing bounce. */
	public void freezeNow() {
		this.lastInteractionNanos = System.nanoTime();
		if (!this.timeAllowed) {
			return;
		}
		this.freezePending = false;
		if (this.gliding) {
			// Another owner is travelling: pinning NOW would capture
			// the pre-travel moment and snap the sky back to it when
			// the travel lands. Freeze at the destination instead.
			this.freezeAfterGlide = true;
			return;
		}
		this.freezeAfterGlide = false;
		// A resync's destination is the server's flowing time —
		// there is nothing to freeze at the end of it. Freeze
		// means HERE: cancel the hand-back and pin this moment.
		this.resyncing = false;
		engageFreeze();
		parkScrub();
	}

	/** Let the visual time flow again from where it is. */
	public void unfreeze() {
		this.frozen = false;
		this.freezePending = false;
		this.freezeAfterGlide = false;
	}

	/** Engage the freeze, holding the current visual moment: the pin
	 * target is captured here, and onFrame holds it from then on. */
	private void engageFreeze() {
		this.frozen = true;
		this.freezePending = false;
		this.freezePendingElapsed = 0.0;
		this.frozenVisualTime = visualTime();
		this.lastInteractionNanos = System.nanoTime();
	}

	public boolean frozen() {
		return this.frozen;
	}

	/** Flip the freeze state; returns the new state. */
	public boolean toggleFrozen() {
		// A freeze that is armed for a glide landing or pending a
		// scrub settle is just as ON as an engaged one: toggling
		// must cancel it, not re-arm it (and then report "off"
		// while a freeze was still committed to land).
		if (this.frozen || this.freezeAfterGlide || this.freezePending) {
			this.unfreeze();
			return false;
		}
		this.freezeNow();
		return this.frozen || this.freezeAfterGlide || this.freezePending;
	}

	public void requestResync() {
		// While a scrub key is held the scrub owns the sky (the frame
		// handler re-asserts the direction every frame) — a resync
		// here is a no-op; release the key first.
		if (this.scrubDir != 0) {
			return;
		}
		parkScrub();
		this.frozen = false;
		this.freezePending = false;
		this.freezeAfterGlide = false;
		this.gliding = false; // the resync supersedes any glide, even one crossing home this instant
		if (!this.timeAllowed || this.offset == 0.0) {
			return;
		}
		this.resyncing = true;
		this.resyncFrom = this.offset;
		this.resyncElapsed = 0.0;
		this.scrubDir = 0;
	}

	/**
	 * Ease the visual offset toward an absolute target offset over
	 * {@code seconds} (easeInOutCubic). The delta is taken on the shortest
	 * path around the 24000-tick day, so the sky never travels the long
	 * way. A scrub or a resync cancels the glide. Retargeting mid-glide
	 * restarts the ease from the current offset (see the field note:
	 * no velocity term, no overshoot).
	 */
	public void glideOffsetTo(double targetOffset, double seconds) {
		if (!this.timeAllowed) {
			return;
		}
		// Already there? The only caller is the wheel's Real
		// confirm, and for it "already home" is an ARRIVAL, not a
		// no-op: the sky must end up handed back — flowing, not
		// frozen — even when the offset is already ~0. Mid-glide, a
		// retarget onto the current position STOPS the glide here
		// (an earlier version finished the old glide instead, which
		// jumped the sky to the previous destination).
		double delta = ((targetOffset - this.offset + 12000.0) % DAY_TICKS + DAY_TICKS) % DAY_TICKS - 12000.0;
		if (Math.abs(delta) < 0.5) {
			if (this.gliding) {
				this.gliding = false;
				this.freezeAfterGlide = false;
			} else {
				this.lastInteractionNanos = System.nanoTime();
				this.resyncing = false;
				this.frozen = false;
				this.freezePending = false;
				this.freezeAfterGlide = false;
			}
			parkScrub(); // same ownership rule as the glide path: this call owns the offset now
			return;
		}
		this.lastInteractionNanos = System.nanoTime();
		this.resyncing = false;
		this.frozen = false;
		this.freezePending = false;
		this.freezeAfterGlide = false;
		parkScrub(); // the glide owns the offset now, not the scrub spring
		this.glideFrom = this.offset;
		this.glideTarget = this.offset + delta;
		this.glideElapsed = 0.0;
		this.glideSeconds = saneDuration(seconds);
		this.glideDayMode = false;
		this.gliding = true;
	}

	/**
	 * Glide to a time of day (0–23999): the delta is computed ONCE,
	 * here, from the current day-time, on the shortest path around
	 * the day — at most half a day, one direction — and the glide
	 * then tracks the target TIME, not a fixed offset, so it lands
	 * on the preset exactly however long the travel takes. (Doing
	 * the delta here, in one place, from the day-time, is also what
	 * guarantees the "hit Midnight, travel for days" failure cannot
	 * recur.)
	 */
	public void glideToDayTime(int dayTicks, double seconds) {
		if (!this.timeAllowed) {
			return;
		}
		double dayNow = ((this.visualTime() % DAY_TICKS) + DAY_TICKS) % DAY_TICKS;
		double delta = ((dayTicks - dayNow + 12000.0) % DAY_TICKS + DAY_TICKS) % DAY_TICKS - 12000.0;
		if (Math.abs(delta) < 0.5) {
			// Already there. Not gliding: a pure no-op (the wheel's
			// arm, called next, engages the freeze here). Gliding:
			// STOP — the sky is passing through the requested time;
			// finishing the old glide would carry it to the old
			// destination instead.
			if (this.gliding) {
				this.gliding = false;
				this.freezeAfterGlide = false;
			}
			parkScrub(); // same ownership rule as the glide path: this call owns the offset now
			return;
		}
		this.lastInteractionNanos = System.nanoTime();
		this.resyncing = false;
		this.frozen = false;
		this.freezePending = false;
		this.freezeAfterGlide = false;
		parkScrub(); // the glide owns the offset now, not the scrub spring
		this.glideFromVisual = visualTime();
		this.glideDelta = delta;
		this.glideElapsed = 0.0;
		this.glideSeconds = saneDuration(seconds);
		this.glideDayMode = true;
		this.gliding = true;
	}

	/** Arm the freeze for the moment the current glide lands, or
	 * engage it at once when nothing is travelling — the wheel
	 * confirms after a hold during which the glide it started may
	 * already have landed, and an arm that waits for a landing
	 * that already happened never engages (the "keeps time going"
	 * bug). Called by the wheel right after it starts a confirm
	 * glide. If a resync is somehow running instead, it is
	 * cancelled and the freeze pins the current moment (a resync's
	 * destination flows; there is nothing to freeze at its end). */
	public void armFreezeAfterGlide() {
		if (!this.timeAllowed) {
			return;
		}
		if (this.gliding) {
			this.freezeAfterGlide = true;
		} else if (this.resyncing) {
			this.resyncing = false;
			engageFreeze();
		} else {
			engageFreeze();
		}
	}

	/** Visual time in ticks (fractional), server time + offset. */
	public double visualTime() {
		return this.serverTime + this.offset;
	}

	/** Current visual-time speed in ticks/s (20 at rest, signed). The
	 * scrub sound's pitch follows this. */
	public double scrubSpeed() {
		return this.scrubSpeed;
	}

	/** Whole-tick offset for timeline sampling (the probe lerp carries the fraction per frame). */
	public long offsetTicks() {
		// The sampler's offset point honours the same rule as the
		// controls: in a fixed-time dimension Hermes is hands-off,
		// whatever offset is stored. (The stored value itself is
		// kept — it belongs to the dimension it was set in, and a
		// world change resets it anyway.)
		return this.timeAllowed ? (long) this.offset : 0L;
	}

	public double offset() {
		return this.offset;
	}

	public boolean isOffset() {
		return Math.abs(this.offset) > 0.5 || this.frozen;
	}

	public boolean timeAllowed() {
		return this.timeAllowed;
	}

	/** Strength of the impact whose sound has not played yet, or -1.
	 * Consumed by the mod, which owns the sound call. */
	public double consumeImpact() {
		if (!this.impactSoundPending) {
			return -1.0;
		}
		this.impactSoundPending = false;
		return this.impactStrength;
	}

	/** Whether an impact sound is waiting to be consumed. The
	 * scrub sound peeks on its settle edge: if a hard release
	 * landed in this same frame (a long hitch can settle the
	 * spring in one step), the impact thud replaces the settle
	 * blip instead of doubling it. */
	public boolean impactPending() {
		return this.impactSoundPending;
	}

	/** The clock OSD's impact shake: a decaying oscillation (down
	 * first, like a landing), over ~230 ms. Amplitude follows the
	 * trauma model (Eiserloh): strength SQUARED times the max offset,
	 * so small landings stay subtle and only a full-speed landing
	 * punches the full ~2.4 px. Zero when no impact is live. */
	public int impactOffsetY(long now) {
		if (this.impactNanos <= 0) {
			return 0;
		}
		double t = (now - this.impactNanos) / 230_000_000.0;
		if (t >= 1.0) {
			return 0;
		}
		double decay = (1.0 - t) * (1.0 - t);
		double amp = this.impactStrength * this.impactStrength * 2.4;
		return (int) Math.round(amp * Math.sin(t * 9.0) * decay);
	}

	public double hudAlpha() {
		return this.hudAlpha;
	}

	/** Durations come from config (clamped there), but a NaN or
	 * infinite value reaching the clock would wedge a glide or
	 * resync forever — t stays NaN and nothing ever lands. Fall
	 * back to a sane half-second instead. */
	private static double saneDuration(double seconds) {
		return Double.isFinite(seconds) && seconds > 0.0 ? Math.max(0.05, seconds) : 0.5;
	}

	private void normaliseOffset() {
		this.offset = ((this.offset + 12000.0) % DAY_TICKS + DAY_TICKS) % DAY_TICKS - 12000.0;
		if (this.offset == -12000.0) {
			this.offset = 12000.0;
		}
	}



	private static double easeInOutCubic(double t) {
		return t < 0.5 ? 4.0 * t * t * t : 1.0 - Math.pow(-2.0 * t + 2.0, 3.0) / 2.0;
	}

	/** Visual time of day as HH:MM (dayTime 0 = 06:00, 6000 = 12:00). */
	public static String formatTime(double visualTime) {
		long t = Math.floorMod((long) Math.floor(visualTime), 24000L);
		int hours = (int) ((t / 1000 + 6) % 24);
		int minutes = (int) ((t % 1000) * 60 / 1000);
		return String.format("%02d:%02d", hours, minutes);
	}
}
