package com.ik4w4.hermes;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Clock HUD, drawn with the extractor API (no textures). */
public final class HermesHud {
	private HermesHud() {
	}

	// Zero-allocation rule (hot path): the displayed time only changes once
	// per in-game minute, so the formatted string is cached and rebuilt
	// only when the minute flips — no String.format per frame.
	private static long cachedMinute = Long.MIN_VALUE;
	private static String cachedTime = "";

	public static void render(GuiGraphicsExtractor graphics, HermesClock clock) {
		Minecraft client = Minecraft.getInstance();
		// Suppressed while a screen is up — EXCEPT the wheel: the
		// clock stays under the wheel's vignette so opening it has
		// no instant-cut gap (clock one frame, nothing the next,
		// wheel the frame after read as a flash).
		if (client.level == null || (HermesMod.screenOpen && !HermesMod.wheelScreenOpen())) {
			return;
		}
		int cx = graphics.guiWidth() / 2;
		int cy = graphics.guiHeight() / 2;

		// Full brightness while scrubbing, dim while the sky is ours —
		// the clock itself is the indicator. Fade handled by the clock.
		double hudAlpha = clock.hudAlpha();
		HermesConfig config = HermesConfig.get();
		if (config.clockHudEnabled && hudAlpha > 0.01 && clock.timeAllowed()) {
			// Clamp defensively: the alpha byte is built by shifting,
			// so an out-of-range hudAlpha would corrupt the colour.
			int alpha = (int) (255 * Math.min(1.0, Math.max(0.0, hudAlpha)));
			int color = (alpha << 24) | 0x00FFFFFF;
			String time = cachedTime(clock.visualTime());
			int w = client.font.width(time);
			int offsetY = config.hudOffsetY;
			// Time + pause bars are centred as one group, so a frozen
			// clock does not sit off-centre from the crosshair.
			boolean frozen = clock.frozen();
			int textX = cx - (w + (frozen ? 10 : 0)) / 2;
			int topY = cy + offsetY + clock.impactOffsetY(System.nanoTime());
			graphics.text(client.font, time, textX, topY, color);
			if (frozen) {
				int bx = textX + w + 4;
				graphics.fill(bx, topY + 1, bx + 2, topY + 8, color);
				graphics.fill(bx + 4, topY + 1, bx + 6, topY + 8, color);
			}
		}
	}

	/** Formatted HH:MM, rebuilt only when the displayed minute changes. */
	private static String cachedTime(double visualTime) {
		// Key must match formatTime's arithmetic exactly (t/1000 = hour,
		// (t%1000)*60/1000 = minute) or the HUD lags a minute flip by up
		// to a tick; a plain floor(visualTime*60/1000) key does NOT match.
		long t = Math.floorMod((long) Math.floor(visualTime), 24000L);
		long minute = (t / 1000) * 60 + (t % 1000) * 60 / 1000;
		if (minute != cachedMinute) {
			cachedMinute = minute;
			cachedTime = HermesClock.formatTime(visualTime);
		}
		return cachedTime;
	}
}
