package com.ik4w4.hermes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Plain JSON config, no extra dependency. Flat object, hand-rolled parse:
 * the file is ours, the keys are known, and a corrupt value just falls back
 * to its default instead of breaking the mod. Lives at
 * {@code config/hermes.json}; written with defaults on first load.
 */
public final class HermesConfig {
	public static final double DEFAULT_MAX_SCRUB_SPEED = 8000.0;
	public static final double DEFAULT_SPOOL_UP_SECONDS = 0.7;
	public static final double DEFAULT_SPOOL_DOWN_SECONDS = 0.35;
	public static final long DEFAULT_WHEEL_HOLD_DELAY_MS = 120;
	public static final int DEFAULT_WHEEL_OUTER_RADIUS = 92;
	public static final int DEFAULT_WHEEL_INNER_RADIUS = 34;
	public static final double DEFAULT_WHEEL_HYSTERESIS_DEGREES = 4.0;
	public static final double DEFAULT_PREVIEW_SECONDS = 1.2;
	public static final double DEFAULT_RELEASE_BOUNCE = 1.0;
	public static final double DEFAULT_RESYNC_SECONDS = 1.5;
	public static final long DEFAULT_WHEEL_OPEN_MS = 140;
	public static final long DEFAULT_WHEEL_CLOSE_MS = 110;
	public static final long DEFAULT_WHEEL_TICK_GAP_MS = 60;
	public static final double DEFAULT_HUD_DIM_ALPHA = 0.85;
	public static final double DEFAULT_HUD_LINGER_SECONDS = 2.5;
	public static final double DEFAULT_HUD_FADE_IN_SECONDS = 0.15;
	public static final double DEFAULT_HUD_FADE_OUT_SECONDS = 0.4;
	public static final int DEFAULT_HUD_OFFSET_Y = 12;
	public static final double DEFAULT_SCRUB_TICK_SPACING = 500.0;
	public static final long DEFAULT_SCRUB_TICK_GAP_MS = 60;
	public static final boolean DEFAULT_SOUNDS_ENABLED = true;
	public static final boolean DEFAULT_SCRUB_SOUNDS_ENABLED = true;
	public static final double DEFAULT_SCRUB_SOUND_VOLUME = 0.5;
	public static final boolean DEFAULT_CLOCK_HUD_ENABLED = true;
	public static final boolean DEFAULT_FREEZE_ENABLED = true;

	private static volatile HermesConfig instance;

	public double maxScrubSpeed = DEFAULT_MAX_SCRUB_SPEED;
	public double spoolUpSeconds = DEFAULT_SPOOL_UP_SECONDS;
	public double spoolDownSeconds = DEFAULT_SPOOL_DOWN_SECONDS;
	public long wheelHoldDelayMs = DEFAULT_WHEEL_HOLD_DELAY_MS;
	public int wheelOuterRadius = DEFAULT_WHEEL_OUTER_RADIUS;
	public int wheelInnerRadius = DEFAULT_WHEEL_INNER_RADIUS;
	public double wheelHysteresisDegrees = DEFAULT_WHEEL_HYSTERESIS_DEGREES;
	public double previewSeconds = DEFAULT_PREVIEW_SECONDS;
	public double releaseBounce = DEFAULT_RELEASE_BOUNCE;
	public double resyncSeconds = DEFAULT_RESYNC_SECONDS;
	public long wheelOpenMs = DEFAULT_WHEEL_OPEN_MS;
	public long wheelCloseMs = DEFAULT_WHEEL_CLOSE_MS;
	public long wheelTickGapMs = DEFAULT_WHEEL_TICK_GAP_MS;
	public double hudDimAlpha = DEFAULT_HUD_DIM_ALPHA;
	public double hudLingerSeconds = DEFAULT_HUD_LINGER_SECONDS;
	public double hudFadeInSeconds = DEFAULT_HUD_FADE_IN_SECONDS;
	public double hudFadeOutSeconds = DEFAULT_HUD_FADE_OUT_SECONDS;
	public int hudOffsetY = DEFAULT_HUD_OFFSET_Y;
	public double scrubTickSpacing = DEFAULT_SCRUB_TICK_SPACING;
	public long scrubTickGapMs = DEFAULT_SCRUB_TICK_GAP_MS;
	public boolean soundsEnabled = DEFAULT_SOUNDS_ENABLED;
	public boolean scrubSoundsEnabled = DEFAULT_SCRUB_SOUNDS_ENABLED;
	public double scrubSoundVolume = DEFAULT_SCRUB_SOUND_VOLUME;
	public boolean clockHudEnabled = DEFAULT_CLOCK_HUD_ENABLED;
	/** Freeze the visual time when it is set (arrows, wheel). On by default. */
	public boolean freezeEnabled = DEFAULT_FREEZE_ENABLED;

	private HermesConfig() {
	}

	/** Load (or create with defaults) and return the singleton.
	 * Double-checked locking: after the first load this is a plain
	 * volatile read, so per-frame callers pay nothing. */
	public static HermesConfig get() {
		HermesConfig current = instance;
		if (current == null) {
			synchronized (HermesConfig.class) {
				current = instance;
				if (current == null) {
					current = new HermesConfig();
					current.load();
					instance = current;
				}
			}
		}
		return current;
	}

	/** Re-read the file, keeping current values for anything missing or bad. */
	private synchronized void load() {
		Path file = configFile();
		if (!Files.isRegularFile(file)) {
			this.save();
			return;
		}
		String json;
		try {
			json = Files.readString(file, StandardCharsets.UTF_8);
		} catch (IOException e) {
			return; // unreadable: keep defaults
		}
		this.maxScrubSpeed = snapScrubSpeed(clamp(readDouble(json, "maxScrubSpeed", this.maxScrubSpeed), 1000.0, 48000.0));
		this.spoolUpSeconds = clamp(readDouble(json, "spoolUpSeconds", this.spoolUpSeconds), 0.05, 3.0);
		this.spoolDownSeconds = clamp(readDouble(json, "spoolDownSeconds", this.spoolDownSeconds), 0.05, 3.0);
		this.wheelHoldDelayMs = (long) clamp(readDouble(json, "wheelHoldDelayMs", this.wheelHoldDelayMs), 20.0, 300.0);
		this.wheelOuterRadius = (int) clamp(readDouble(json, "wheelOuterRadius", this.wheelOuterRadius), 40.0, 160.0);
		this.wheelInnerRadius = (int) clamp(readDouble(json, "wheelInnerRadius", this.wheelInnerRadius), 16.0, 48.0);
		// The wheel's geometry invariant, enforced in the data as
		// well as in the layout: the centre can never swallow the
		// ring (inner stays at least 12 px inside the outer edge).
		this.wheelInnerRadius = Math.min(this.wheelInnerRadius, Math.max(8, this.wheelOuterRadius - 12));
		this.wheelHysteresisDegrees = clamp(readDouble(json, "wheelHysteresisDegrees", this.wheelHysteresisDegrees), 0.0, 10.0);
		this.previewSeconds = clamp(readDouble(json, "previewSeconds", this.previewSeconds), 0.3, 3.0);
		this.releaseBounce = clamp(readDouble(json, "releaseBounce", this.releaseBounce), 0.0, 1.0);
		this.resyncSeconds = clamp(readDouble(json, "resyncSeconds", this.resyncSeconds), 0.3, 5.0);
		this.wheelOpenMs = (long) clamp(readDouble(json, "wheelOpenMs", this.wheelOpenMs), 0.0, 400.0);
		this.wheelCloseMs = (long) clamp(readDouble(json, "wheelCloseMs", this.wheelCloseMs), 0.0, 400.0);
		this.wheelTickGapMs = (long) clamp(readDouble(json, "wheelTickGapMs", this.wheelTickGapMs), 0.0, 200.0);
		this.hudDimAlpha = clamp(readDouble(json, "hudDimAlpha", this.hudDimAlpha), 0.05, 1.0);
		this.hudLingerSeconds = clamp(readDouble(json, "hudLingerSeconds", this.hudLingerSeconds), 0.0, 6.0);
		this.hudFadeInSeconds = clamp(readDouble(json, "hudFadeInSeconds", this.hudFadeInSeconds), 0.05, 1.0);
		this.hudFadeOutSeconds = clamp(readDouble(json, "hudFadeOutSeconds", this.hudFadeOutSeconds), 0.05, 1.5);
		this.hudOffsetY = (int) clamp(readDouble(json, "hudOffsetY", this.hudOffsetY), -60.0, 60.0);
		this.scrubTickSpacing = clamp(readDouble(json, "scrubTickSpacing", this.scrubTickSpacing), 100.0, 2000.0);
		this.scrubTickGapMs = (long) clamp(readDouble(json, "scrubTickGapMs", this.scrubTickGapMs), 0.0, 200.0);
		this.soundsEnabled = readBoolean(json, "soundsEnabled", this.soundsEnabled);
		this.scrubSoundsEnabled = readBoolean(json, "scrubSoundsEnabled", this.scrubSoundsEnabled);
		this.scrubSoundVolume = clamp(readDouble(json, "scrubSoundVolume", this.scrubSoundVolume), 0.0, 1.0);
		this.clockHudEnabled = readBoolean(json, "clockHudEnabled", this.clockHudEnabled);
		this.freezeEnabled = readBoolean(json, "freezeEnabled", this.freezeEnabled);
	}


	/** A double on its way to the file: NaN/Infinity are not JSON,
	 * so a field that somehow held one writes 0 (which the loader
	 * then clamps or snaps to a real value) instead of corrupting
	 * the file. Unreachable through the UI; pure defense. */
	private static double finite(double v) {
		return Double.isFinite(v) ? v : 0.0;
	}

	public synchronized void save() {
		Path file = configFile();
		String json = "{\n"
				+ "  \"maxScrubSpeed\": " + finite(this.maxScrubSpeed) + ",\n"
				+ "  \"spoolUpSeconds\": " + finite(this.spoolUpSeconds) + ",\n"
				+ "  \"spoolDownSeconds\": " + finite(this.spoolDownSeconds) + ",\n"
				+ "  \"wheelHoldDelayMs\": " + this.wheelHoldDelayMs + ",\n"
				+ "  \"wheelOuterRadius\": " + this.wheelOuterRadius + ",\n"
				+ "  \"wheelInnerRadius\": " + this.wheelInnerRadius + ",\n"
				+ "  \"wheelHysteresisDegrees\": " + finite(this.wheelHysteresisDegrees) + ",\n"
				+ "  \"previewSeconds\": " + finite(this.previewSeconds) + ",\n"
				+ "  \"releaseBounce\": " + finite(this.releaseBounce) + ",\n"
				+ "  \"resyncSeconds\": " + finite(this.resyncSeconds) + ",\n"
				+ "  \"wheelOpenMs\": " + this.wheelOpenMs + ",\n"
				+ "  \"wheelCloseMs\": " + this.wheelCloseMs + ",\n"
				+ "  \"wheelTickGapMs\": " + this.wheelTickGapMs + ",\n"
				+ "  \"hudDimAlpha\": " + finite(this.hudDimAlpha) + ",\n"
				+ "  \"hudLingerSeconds\": " + finite(this.hudLingerSeconds) + ",\n"
				+ "  \"hudFadeInSeconds\": " + finite(this.hudFadeInSeconds) + ",\n"
				+ "  \"hudFadeOutSeconds\": " + finite(this.hudFadeOutSeconds) + ",\n"
				+ "  \"hudOffsetY\": " + this.hudOffsetY + ",\n"
				+ "  \"scrubTickSpacing\": " + finite(this.scrubTickSpacing) + ",\n"
				+ "  \"scrubTickGapMs\": " + this.scrubTickGapMs + ",\n"
				+ "  \"soundsEnabled\": " + this.soundsEnabled + ",\n"
				+ "  \"scrubSoundsEnabled\": " + this.scrubSoundsEnabled + ",\n"
				+ "  \"scrubSoundVolume\": " + finite(this.scrubSoundVolume) + ",\n"
				+ "  \"clockHudEnabled\": " + this.clockHudEnabled + ",\n"
				+ "  \"freezeEnabled\": " + this.freezeEnabled + "\n"
				+ "}\n";
		try {
			Files.createDirectories(file.getParent());
			// Temp file + rename: a crash mid-write must never
			// leave a truncated hermes.json behind — the loader
			// falls back per key, so a cut file would silently
			// reset every setting after the cut.
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, json, StandardCharsets.UTF_8);
			try {
				Files.move(tmp, file, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
						java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			} catch (java.nio.file.AtomicMoveNotSupportedException e) {
				Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			// Config is best-effort; the mod runs on defaults without it.
		}
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("hermes.json");
	}

	private static double readDouble(String json, String key, double fallback) {
		return HermesConfigParser.readDouble(json, key, fallback);
	}

	private static boolean readBoolean(String json, String key, boolean fallback) {
		return HermesConfigParser.readBoolean(json, key, fallback);
	}


	/** Restore every field to its default (used by the settings screen). */
	public synchronized void resetToDefaults() {
		this.maxScrubSpeed = DEFAULT_MAX_SCRUB_SPEED;
		this.spoolUpSeconds = DEFAULT_SPOOL_UP_SECONDS;
		this.spoolDownSeconds = DEFAULT_SPOOL_DOWN_SECONDS;
		this.wheelHoldDelayMs = DEFAULT_WHEEL_HOLD_DELAY_MS;
		this.wheelOuterRadius = DEFAULT_WHEEL_OUTER_RADIUS;
		this.wheelInnerRadius = DEFAULT_WHEEL_INNER_RADIUS;
		this.wheelHysteresisDegrees = DEFAULT_WHEEL_HYSTERESIS_DEGREES;
		this.previewSeconds = DEFAULT_PREVIEW_SECONDS;
		this.releaseBounce = DEFAULT_RELEASE_BOUNCE;
		this.resyncSeconds = DEFAULT_RESYNC_SECONDS;
		this.wheelOpenMs = DEFAULT_WHEEL_OPEN_MS;
		this.wheelCloseMs = DEFAULT_WHEEL_CLOSE_MS;
		this.wheelTickGapMs = DEFAULT_WHEEL_TICK_GAP_MS;
		this.hudDimAlpha = DEFAULT_HUD_DIM_ALPHA;
		this.hudLingerSeconds = DEFAULT_HUD_LINGER_SECONDS;
		this.hudFadeInSeconds = DEFAULT_HUD_FADE_IN_SECONDS;
		this.hudFadeOutSeconds = DEFAULT_HUD_FADE_OUT_SECONDS;
		this.hudOffsetY = DEFAULT_HUD_OFFSET_Y;
		this.scrubTickSpacing = DEFAULT_SCRUB_TICK_SPACING;
		this.scrubTickGapMs = DEFAULT_SCRUB_TICK_GAP_MS;
		this.soundsEnabled = DEFAULT_SOUNDS_ENABLED;
		this.scrubSoundsEnabled = DEFAULT_SCRUB_SOUNDS_ENABLED;
		this.scrubSoundVolume = DEFAULT_SCRUB_SOUND_VOLUME;
		this.clockHudEnabled = DEFAULT_CLOCK_HUD_ENABLED;
		this.freezeEnabled = DEFAULT_FREEZE_ENABLED;
	}

	/** Value text after "key": up to the next comma or closing brace. */
	private static String readRaw(String json, String key) {
		return HermesConfigParser.readRaw(json, key);
	}

	/** The settings screen offers scrub speeds as a fixed preset list;
	 * snap a hand-edited value to the nearest preset so the cycle
	 * button always has a valid current value. */
	private static double snapScrubSpeed(double v) {
		double[] presets = {1000.0, 4000.0, 8000.0, 16000.0, 48000.0};
		double best = presets[0];
		for (double preset : presets) {
			if (Math.abs(preset - v) < Math.abs(best - v)) {
				best = preset;
			}
		}
		return best;
	}

	private static double clamp(double v, double min, double max) {
		return Math.min(max, Math.max(min, v));
	}
}
