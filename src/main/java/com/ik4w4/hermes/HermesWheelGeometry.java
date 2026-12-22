package com.ik4w4.hermes;

/**
 * The sky wheel's geometry and hit-testing, with no Minecraft types and no
 * screen state: one source of truth for what is drawn and what is selected.
 *
 * <p>Angles are screen-space degrees (0 = right, clockwise, y down) — the
 * same convention the drawing uses, so what is drawn and what is tested are
 * one geometry.
 */
public final class HermesWheelGeometry {
	/** The Real pill's size and its gap below the wheel. */
	public static final int PILL_W = 116;
	public static final int PILL_H = 20;
	public static final int PILL_GAP = 14;

	/**
	 * The sun's path, in screen degrees: Sunset right (0), Midnight bottom
	 * (90), Sunrise left (180), Noon top (270). The segment enum indexes this
	 * table, so the drawn angle and the tested angle cannot drift apart.
	 */
	public static final double[] SEGMENT_ANGLES = {0.0, 90.0, 180.0, 270.0};

	/** No selection: visual time is not allowed in this dimension. */
	public static final int NONE = -2;
	/** The centre: the dead zone. */
	public static final int DEAD = -1;
	/** The Real Sky pill below the wheel. */
	public static final int REAL = 4;

	/** The wheel's geometry for one screen size. */
	public record Layout(int cx, int cy, double outer, double inner) {
	}

	private HermesWheelGeometry() {
	}

	/**
	 * The wheel's layout for a screen of {@code width} x {@code height}. The
	 * whole composition (wheel + gap + pill) is centred as one unit, the
	 * radius shrinks to fit a small screen, and the centre can never swallow
	 * the ring.
	 */
	public static Layout layout(int width, int height, double outerWanted, double innerWanted) {
		double outerW = Math.max(1.0, outerWanted);
		double availH = height - (PILL_GAP + PILL_H + 8);
		double outer = Math.min(outerW, Math.min(width / 2.0 - 4.0, availH / 2.0));
		outer = Math.max(24.0, outer);
		double inner = innerWanted * (outer / outerW);
		// The two radii are clamped independently in config, so a legal pair
		// (wheel 40, centre 48) would put the centre OUTSIDE the rim: the
		// segment annulus vanishes and nothing can ever be selected.
		inner = Math.min(inner, Math.max(8.0, outer - 12.0));
		double totalH = 2.0 * outer + PILL_GAP + PILL_H;
		int cx = width / 2;
		int cy = (int) Math.round((height - totalH) / 2.0 + outer);
		return new Layout(cx, cy, outer, inner);
	}

	/** The Real pill's top edge for the given layout. */
	public static int pillTop(Layout layout) {
		return layout.cy() + (int) Math.round(layout.outer()) + PILL_GAP;
	}

	/**
	 * The selection at a cursor position.
	 *
	 * <p>Selection is DIRECTION, not position: the cursor starts at the wheel's
	 * centre, so the direction the player pushes the mouse IS the choice, and
	 * distance never selects and never cancels. Only the centre is dead, and
	 * the Real pill owns its box plus a small margin and a short capped
	 * overshoot below it — below that the angle decides again, so a down-left
	 * flick for Midnight cannot confirm Real by crossing the pill's column.
	 */
	public static int segmentAt(Layout layout, double mouseX, double mouseY,
			int selected, boolean allowed, double hysteresisDegrees) {
		if (!allowed) {
			return NONE;
		}
		int cx = layout.cx();
		int cy = layout.cy();
		double inner = layout.inner();
		int top = pillTop(layout);
		// The box is wider while Real is already selected (stickiness), so
		// jitter on its edge cannot flicker the selection.
		int pad = selected == REAL ? 10 : 6;
		int below = selected == REAL ? PILL_H + 16 : PILL_H + 10;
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
		if (candidate == selected || selected < 0 || selected == REAL) {
			return candidate;
		}
		// Hysteresis: only switch when the mouse is past the diagonal
		// boundary between the current segment and the candidate by the
		// configured margin.
		double boundary = SEGMENT_ANGLES[selected] + 45.0;
		if (candidate == (selected + 3) % 4) {
			boundary = SEGMENT_ANGLES[selected] - 45.0;
		}
		double past = angularDistance(boundary, angle);
		double dir = angularDelta(selected, candidate);
		if (dir == 0.0) {
			return candidate; // mouse teleported across the wheel: switch at once
		}
		if (dir > 0 && past >= hysteresisDegrees && angleIsBeyond(angle, boundary, 1.0)) {
			return candidate;
		}
		if (dir < 0 && past >= hysteresisDegrees && angleIsBeyond(angle, boundary, -1.0)) {
			return candidate;
		}
		return selected;
	}

	/** Smallest absolute angular distance between two angles, in degrees. */
	public static double angularDistance(double a, double b) {
		double d = (b - a) % 360.0;
		if (d > 180.0) {
			d -= 360.0;
		} else if (d < -180.0) {
			d += 360.0;
		}
		return Math.abs(d);
	}

	/** +1 if candidate is the next segment clockwise from current, -1 if counter. */
	public static double angularDelta(int current, int candidate) {
		if (candidate == (current + 1) % 4) {
			return 1.0;
		}
		if (candidate == (current + 3) % 4) {
			return -1.0;
		}
		return 0.0; // jumped (mouse teleported): switch immediately
	}

	/** True when angle lies past boundary in the given rotational direction. */
	public static boolean angleIsBeyond(double angle, double boundary, double direction) {
		double d = (angle - boundary) % 360.0;
		if (d > 180.0) {
			d -= 360.0;
		} else if (d < -180.0) {
			d += 360.0;
		}
		return direction > 0 ? d > 0.0 : d < 0.0;
	}
}
