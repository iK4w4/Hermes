package com.ik4w4.hermes;

import java.util.Locale;

/**
 * Pure clock arithmetic: no Minecraft types, no config, no mutable state.
 * Everything here is a function of its arguments, so it can be unit tested
 * without launching the game.
 */
public final class HermesClockMath {
	/** One full day of ticks. */
	public static final double DAY_TICKS = 24000.0;
	/** Ticks per second at normal flow. */
	public static final double TICKS_PER_SECOND = 20.0;

	private HermesClockMath() {
	}

	/**
	 * Visual time of day as HH:MM (dayTime 0 = 06:00, 6000 = 12:00).
	 *
	 * <p>Locale.ROOT on purpose: {@code %d} is locale-sensitive, and a locale
	 * with its own numbering system (ar-EG and friends) would render digits
	 * the game font has no glyphs for.
	 */
	public static String formatTime(double visualTime) {
		long t = Math.floorMod((long) Math.floor(visualTime), 24000L);
		int hours = (int) ((t / 1000 + 6) % 24);
		int minutes = (int) ((t % 1000) * 60 / 1000);
		return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
	}

	/**
	 * The in-game minute index the HUD and the wheel cache their text on.
	 * Matches {@link #formatTime}'s arithmetic exactly, so the cached string
	 * flips on the same tick the displayed minute does.
	 */
	public static long minuteKey(double visualTime) {
		long t = Math.floorMod((long) Math.floor(visualTime), 24000L);
		return (t / 1000) * 60 + (t % 1000) * 60 / 1000;
	}

	/** Wrap an offset into (-12000, +12000]. */
	public static double normaliseOffset(double offset) {
		double o = ((offset + 12000.0) % DAY_TICKS + DAY_TICKS) % DAY_TICKS - 12000.0;
		return o == -12000.0 ? 12000.0 : o;
	}

	/**
	 * Shortest signed delta from {@code from} to {@code to} on the day:
	 * at most half a day, one direction, landing exactly on {@code to}.
	 */
	public static double shortestDelta(double from, double to) {
		return ((to - from + 12000.0) % DAY_TICKS + DAY_TICKS) % DAY_TICKS - 12000.0;
	}

	/**
	 * A duration that can never wedge an animation: NaN and infinity fall back
	 * to half a second, and a positive value is floored at 50 ms.
	 */
	public static double saneDuration(double seconds) {
		return Double.isFinite(seconds) && seconds > 0.0 ? Math.max(0.05, seconds) : 0.5;
	}

	public static double smoothstep01(double t) {
		return t * t * (3.0 - 2.0 * t);
	}

	public static double easeInOutCubic(double t) {
		return t < 0.5 ? 4.0 * t * t * t : 1.0 - Math.pow(-2.0 * t + 2.0, 3.0) / 2.0;
	}

	/** Scrub tick pitch: direction sets the base (forward higher), speed adds up to 0.35. */
	public static float pitchFor(int dir, double scrubSpeed, double maxSpeed) {
		double base = dir >= 0 ? 1.0 : 0.82;
		double speedFactor = 0.35 * Math.min(1.0,
				Math.abs(scrubSpeed - TICKS_PER_SECOND) / Math.max(1.0, maxSpeed));
		return (float) Math.min(2.0, Math.max(0.5, base + speedFactor));
	}

	/** The scrub-tick boundary the visual time has crossed. */
	public static long boundaryFor(double visualTime, double spacing) {
		return (long) Math.floor(visualTime / Math.max(1.0, spacing));
	}
}
