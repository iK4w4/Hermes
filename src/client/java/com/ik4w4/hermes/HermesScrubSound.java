package com.ik4w4.hermes;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/**
 * Scrub sounds: the sky makes a sound when you push time.
 *
 * <p>The design is a tape fast-forward, not a metronome. One soft tick
 * fires every 500 ticks of VISUAL time that pass under the scrub — so the
 * tick rate follows the scrub itself: sparse while the speed spools up,
 * rapid at full speed, silent at rest. The pitch carries what the rate
 * cannot: it rises with speed (0.35 of an octave from rest to max) and
 * sits lower going backward than forward, so the ear hears both how fast
 * and which way. A short engage blip marks the press, a soft settle blip
 * marks the release — the bounce you feel gets a landing you hear.
 *
 * <p>Same sound as the wheel's ticks (UI_BUTTON_CLICK, no new assets),
 * same 60 ms minimum gap, same master sounds toggle, plus its own
 * toggle and volume in the config. Nothing plays when time is not
 * allowed (fixed-time dimension) or when the player is not scrubbing.
 */
public final class HermesScrubSound {

	private static long lastBoundary = Long.MIN_VALUE;
	private static long lastPlayNanos;
	private static boolean wasScrubbing;

	private HermesScrubSound() {
	}

	/** Called once per frame from HermesMod.onFrame (client thread). */
	public static void tick(Minecraft client, int dir, HermesClock clock) {
		HermesConfig config = HermesConfig.get();
		boolean scrubbing = dir != 0 && clock.timeAllowed();
		if (!config.soundsEnabled || !config.scrubSoundsEnabled || client.player == null) {
			// Sounds off mid-scrub: forget the state, no settle blip.
			wasScrubbing = false;
			lastBoundary = Long.MIN_VALUE;
			return;
		}
		if (scrubbing && !wasScrubbing) {
			// Rising edge: engage. Stamp lastPlayNanos too, or the
			// first boundary tick next frame passes the gap check
			// against a stale stamp and stacks on the engage blip.
			play(client, dir > 0 ? 1.15F : 0.85F, (float) (config.scrubSoundVolume * 0.6));
			lastPlayNanos = System.nanoTime();
			lastBoundary = boundaryFor(clock.visualTime(), config.scrubTickSpacing);
		} else if (!scrubbing && wasScrubbing) {
			// Falling edge: settle (the release spring starts here).
			// If the spring already landed this same frame, the
			// impact thud — consumed right after this call — speaks
			// for the landing; a blip under it would double.
			if (!clock.impactPending()) {
				play(client, 0.7F, (float) (config.scrubSoundVolume * 0.5));
			}
			lastPlayNanos = System.nanoTime();
			lastBoundary = Long.MIN_VALUE;
		} else if (scrubbing) {
			long boundary = boundaryFor(clock.visualTime(), config.scrubTickSpacing);
			long now = System.nanoTime();
			if (boundary != lastBoundary && now - lastPlayNanos >= config.scrubTickGapMs * 1_000_000L) {
				lastBoundary = boundary;
				lastPlayNanos = now;
				play(client, pitchFor(dir, clock.scrubSpeed(), config.maxScrubSpeed),
						(float) (config.scrubSoundVolume * 0.35));
			}
		}
		wasScrubbing = scrubbing;
	}

	/** The bounce's landing: a low, soft thud under the settle blip,
	 * louder the harder the release was. Same toggles as every other
	 * Hermes sound. */
	public static void impact(Minecraft client, double strength) {
		HermesConfig config = HermesConfig.get();
		if (!config.soundsEnabled || !config.scrubSoundsEnabled || client.player == null) {
			return;
		}
		play(client, 0.5F, (float) (config.scrubSoundVolume * (0.35 + 0.45 * strength)));
	}

	/** Pitch for a tick: direction sets the base (forward higher),
	 * speed adds up to 0.35 on top. Clamped to the sound engine's range. */
	static float pitchFor(int dir, double scrubSpeed, double maxSpeed) {
		double base = dir >= 0 ? 1.0 : 0.82;
		double speedFactor = 0.35 * Math.min(1.0, Math.abs(scrubSpeed - HermesClock.TICKS_PER_SECOND) / Math.max(1.0, maxSpeed)); // divisor guarded locally; the result is clamped below, and every input is finite-filtered at config load
		return (float) Math.min(2.0, Math.max(0.5, base + speedFactor));
	}

	static long boundaryFor(double visualTime, double spacing) {
		return (long) Math.floor(visualTime / Math.max(1.0, spacing)); // local guard, as in pitchFor
	}

	private static void play(Minecraft client, float pitch, float volume) {
		// SoundEvents fields are Holder<SoundEvent> in 26.3; the
		// 3-arg forUI (with volume) takes the raw event, so unwrap it.
		client.getSoundManager().play(SimpleSoundInstance.forUI(
				SoundEvents.UI_BUTTON_CLICK.value(), pitch, volume));
	}
}
