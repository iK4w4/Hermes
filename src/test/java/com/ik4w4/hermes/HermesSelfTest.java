package com.ik4w4.hermes;

import java.util.Locale;

/**
 * Plain-Java tests for the pure logic: clock arithmetic, the config parser,
 * the wheel layout and the segment selection. No Minecraft classes, no
 * launcher, no JUnit — run it with {@code java} and it exits non-zero on the
 * first failure.
 *
 * <p>Covered here: everything that can be checked without the game. Anything
 * that needs the real client (input state, screen lifecycle, rendering) is
 * out of reach for this harness and is called out in AUDIT.md.
 */
public final class HermesSelfTest {
	private static int passed;
	private static int failed;

	private HermesSelfTest() {
	}

	public static void main(String[] args) {
		clockMath();
		configParser();
		configValues();
		wheelLayout();
		segmentSelection();
		hysteresis();
		realPill();
		deadZone();
		System.out.println();
		System.out.println("passed=" + passed + " failed=" + failed);
		if (failed > 0) {
			System.exit(1);
		}
	}

	// -- clock math ---------------------------------------------------------

	private static void clockMath() {
		section("clock math");
		// formatTime: dayTime 0 = 06:00, 6000 = 12:00, 12000 = 18:00, 18000 = 00:00
		eq("format 0", "06:00", HermesClockMath.formatTime(0));
		eq("format 6000", "12:00", HermesClockMath.formatTime(6000));
		eq("format 12000", "18:00", HermesClockMath.formatTime(12000));
		eq("format 18000", "00:00", HermesClockMath.formatTime(18000));
		eq("format 23999", "05:59", HermesClockMath.formatTime(23999));
		eq("format negative", "05:59", HermesClockMath.formatTime(-1));
		eq("format beyond a day", "06:00", HermesClockMath.formatTime(24000));

		// Locale independence: %d is locale-sensitive, and a locale with its
		// own digits would render glyphs the game font cannot draw.
		Locale previous = Locale.getDefault();
		try {
			Locale.setDefault(Locale.forLanguageTag("ar-EG"));
			eq("format is locale independent", "12:00", HermesClockMath.formatTime(6000));
		} finally {
			Locale.setDefault(previous);
		}

		// minuteKey must flip on exactly the tick formatTime's minute flips.
		eq("minuteKey 0", 0L, HermesClockMath.minuteKey(0));
		eq("minuteKey 1000", 60L, HermesClockMath.minuteKey(1000));
		eq("minuteKey 999", 59L, HermesClockMath.minuteKey(999));
		eq("minuteKey 23999", 1439L, HermesClockMath.minuteKey(23999));
		same("minuteKey matches formatTime at 999/1000 boundary",
				HermesClockMath.minuteKey(999.9), HermesClockMath.minuteKey(1000.0) - 1);

		// normaliseOffset: (-12000, +12000], and -12000 becomes +12000.
		eq("normalise 0", 0.0, HermesClockMath.normaliseOffset(0));
		eq("normalise 12000", 12000.0, HermesClockMath.normaliseOffset(12000));
		eq("normalise -12000", 12000.0, HermesClockMath.normaliseOffset(-12000));
		eq("normalise 12001", -11999.0, HermesClockMath.normaliseOffset(12001));
		eq("normalise -12001", 11999.0, HermesClockMath.normaliseOffset(-12001));
		eq("normalise 36000", 12000.0, HermesClockMath.normaliseOffset(36000));
		eq("normalise -36000", 12000.0, HermesClockMath.normaliseOffset(-36000));
		eq("normalise 24000", 0.0, HermesClockMath.normaliseOffset(24000));
		// A huge offset (a long scrub) must still land in range.
		double huge = HermesClockMath.normaliseOffset(1e9);
		check("normalise huge in range", huge > -12000.0 && huge <= 12000.0);
		double negHuge = HermesClockMath.normaliseOffset(-1e9);
		check("normalise negative huge in range", negHuge > -12000.0 && negHuge <= 12000.0);

		// shortestDelta: at most half a day, one direction, exact landing.
		eq("delta 0->6000", 6000.0, HermesClockMath.shortestDelta(0, 6000));
		eq("delta 6000->0", -6000.0, HermesClockMath.shortestDelta(6000, 0));
		eq("delta 0->18000", -6000.0, HermesClockMath.shortestDelta(0, 18000));
		eq("delta 23000->1000", 2000.0, HermesClockMath.shortestDelta(23000, 1000));
		eq("delta 1000->23000", -2000.0, HermesClockMath.shortestDelta(1000, 23000));
		eq("delta same", 0.0, HermesClockMath.shortestDelta(5000, 5000));
		// Exactly half a day is a tie: either direction is half a day, and the
		// sign is whichever the modulo picks. What matters is that it lands.
		double halfDay = HermesClockMath.shortestDelta(0, 12000);
		check("delta half day is half a day", Math.abs(Math.abs(halfDay) - 12000.0) < 1e-9);
		eq("delta half day lands on target", 12000.0,
				((0 + halfDay) % 24000.0 + 24000.0) % 24000.0);
		// Every delta must be within half a day and land exactly on target.
		boolean allExact = true;
		boolean allShort = true;
		for (int from = 0; from < 24000; from += 137) {
			for (int to = 0; to < 24000; to += 211) {
				double d = HermesClockMath.shortestDelta(from, to);
				if (Math.abs(d) > 12000.0 + 1e-9) {
					allShort = false;
				}
				double landed = ((from + d) % 24000.0 + 24000.0) % 24000.0;
				if (Math.abs(landed - to) > 1e-6) {
					allExact = false;
				}
			}
		}
		check("every shortest delta is at most half a day", allShort);
		check("every shortest delta lands exactly on the target", allExact);

		// saneDuration: NaN and infinity become 0.5 s, positive values floor at 50 ms.
		eq("sane NaN", 0.5, HermesClockMath.saneDuration(Double.NaN));
		eq("sane +inf", 0.5, HermesClockMath.saneDuration(Double.POSITIVE_INFINITY));
		eq("sane -inf", 0.5, HermesClockMath.saneDuration(Double.NEGATIVE_INFINITY));
		eq("sane zero", 0.5, HermesClockMath.saneDuration(0.0));
		eq("sane negative", 0.5, HermesClockMath.saneDuration(-3.0));
		eq("sane tiny", 0.05, HermesClockMath.saneDuration(0.001));
		eq("sane normal", 1.2, HermesClockMath.saneDuration(1.2));

		// Easing endpoints are exact, so a glide lands on its target.
		eq("ease 0", 0.0, HermesClockMath.easeInOutCubic(0.0));
		eq("ease 1", 1.0, HermesClockMath.easeInOutCubic(1.0));
		eq("smoothstep 0", 0.0, HermesClockMath.smoothstep01(0.0));
		eq("smoothstep 1", 1.0, HermesClockMath.smoothstep01(1.0));

		// Pitch stays inside the sound engine's range whatever it is given.
		check("pitch forward at rest", HermesClockMath.pitchFor(1, 20, 8000) == 1.0F);
		check("pitch backward at rest", HermesClockMath.pitchFor(-1, 20, 8000) == 0.82F);
		// At full speed the factor is 0.35 * (8000 - 20) / 8000, so the pitch
		// tops out just under 1.35.
		check("pitch forward at max", Math.abs(HermesClockMath.pitchFor(1, 8000, 8000) - 1.349125F) < 1e-5);
		check("pitch rises with speed",
				HermesClockMath.pitchFor(1, 4000, 8000) > HermesClockMath.pitchFor(1, 20, 8000));
		check("backward sits lower than forward",
				HermesClockMath.pitchFor(-1, 4000, 8000) < HermesClockMath.pitchFor(1, 4000, 8000));
		check("pitch clamped low", HermesClockMath.pitchFor(-1, -1e9, 8000) >= 0.5F);
		check("pitch clamped high", HermesClockMath.pitchFor(1, 1e9, 8000) <= 2.0F);
		check("pitch survives a zero max speed", HermesClockMath.pitchFor(1, 100, 0) <= 2.0F);

		// boundaryFor never divides by zero: a spacing of 0 is floored to 1.
		eq("boundary spacing 0", 100L, HermesClockMath.boundaryFor(100.0, 0.0));
		eq("boundary spacing negative", 100L, HermesClockMath.boundaryFor(100.0, -5.0));
		eq("boundary normal", 2L, HermesClockMath.boundaryFor(1000.0, 500.0));
	}

	// -- config parser ------------------------------------------------------

	private static void configParser() {
		section("config parser");
		eq("plain number", "8000", HermesConfigParser.readRaw("{\"a\": 8000}", "a"));
		eq("quoted number", "8000", HermesConfigParser.readRaw("{\"a\": \"8000\"}", "a"));
		eq("boolean", "true", HermesConfigParser.readRaw("{\"a\": true}", "a"));
		eq("missing key", null, HermesConfigParser.readRaw("{\"a\": 1}", "b"));
		eq("null json", null, HermesConfigParser.readRaw(null, "a"));
		eq("null key", null, HermesConfigParser.readRaw("{\"a\": 1}", null));
		eq("empty json", null, HermesConfigParser.readRaw("", "a"));

		// Truncated file: everything readable still reads, nothing throws.
		eq("truncated after value", "1", HermesConfigParser.readRaw("{\"a\": 1", "a"));
		eq("truncated mid string", "\"unterminated", HermesConfigParser.readRaw("{\"a\": \"unterminated", "a"));
		eq("truncated at brace", null, HermesConfigParser.readRaw("{", "a"));

		// Duplicate keys: the LAST top-level one wins.
		eq("duplicate keys", "2", HermesConfigParser.readRaw("{\"a\": 1, \"a\": 2}", "a"));
		eq("duplicate keys with junk between", "3",
				HermesConfigParser.readRaw("{\"a\": 1, \"b\": 9, \"a\": 3}", "a"));

		// A key mentioned inside a string value must not shadow the real one.
		eq("key inside a string value", "1",
				HermesConfigParser.readRaw("{\"note\": \"\\\"a\\\": 99\", \"a\": 1}", "a"));
		eq("key inside a plain string", "1",
				HermesConfigParser.readRaw("{\"note\": \"a: 99\", \"a\": 1}", "a"));

		// A nested object's key must not shadow a top-level one.
		eq("nested key ignored", "1",
				HermesConfigParser.readRaw("{\"outer\": {\"a\": 99}, \"a\": 1}", "a"));
		eq("nested key only", null,
				HermesConfigParser.readRaw("{\"outer\": {\"a\": 99}}", "a"));

		// THE BUG: a nested value used to truncate at the first comma and
		// leave the depth counter one brace short, so every later top-level
		// key was read at the wrong depth and silently ignored.
		eq("keys after a nested object", "2",
				HermesConfigParser.readRaw("{\"a\": {\"x\": 1}, \"b\": 2}", "b"));
		eq("keys after a nested array", "3",
				HermesConfigParser.readRaw("{\"a\": [1, 2], \"b\": 3}", "b"));
		eq("keys after a deeply nested object", "3",
				HermesConfigParser.readRaw("{\"a\": 1, \"b\": {\"c\": {\"d\": 1}}, \"e\": 3}", "e"));
		eq("nested value comes back whole", "{\"x\": 1, \"y\": 2}",
				HermesConfigParser.readRaw("{\"a\": {\"x\": 1, \"y\": 2}, \"b\": 3}", "a"));
		eq("nested array comes back whole", "[1, 2]",
				HermesConfigParser.readRaw("{\"a\": [1, 2], \"b\": 3}", "a"));
		eq("nested object with a brace in a string", "2",
				HermesConfigParser.readRaw("{\"a\": {\"x\": \"}\"}, \"b\": 2}", "b"));
		eq("nested object with an escaped quote", "2",
				HermesConfigParser.readRaw("{\"a\": {\"x\": \"\\\"}\"}, \"b\": 2}", "b"));

		// Hostile values.
		eq("NaN literal read as text", "NaN", HermesConfigParser.readRaw("{\"a\": NaN}", "a"));
		eq("Infinity literal read as text", "Infinity", HermesConfigParser.readRaw("{\"a\": Infinity}", "a"));
		eq("huge exponent read as text", "1e400", HermesConfigParser.readRaw("{\"a\": 1e400}", "a"));
		eq("unicode escape kept verbatim", "\\u0041", HermesConfigParser.readRaw("{\"a\": \"\\u0041\"}", "a"));
		eq("escaped quote in a value", "he said \\\"hi\\\"",
				HermesConfigParser.readRaw("{\"a\": \"he said \\\"hi\\\"\", \"b\": 2}", "a"));
		eq("comma inside a quoted value", "x, y",
				HermesConfigParser.readRaw("{\"a\": \"x, y\", \"b\": 2}", "a"));
		eq("trailing comma", "2", HermesConfigParser.readRaw("{\"a\": 1, \"b\": 2,}", "b"));
		eq("trailing junk after the object", "1", HermesConfigParser.readRaw("{\"a\": 1} trailing junk", "a"));
		eq("whitespace everywhere", "7",
				HermesConfigParser.readRaw("{ \n \"a\" \t : \n 7 \n , \"b\": 2 }", "a"));
		eq("key with a prefix", null, HermesConfigParser.readRaw("{\"ab\": 1}", "a"));
		eq("key as a suffix", null, HermesConfigParser.readRaw("{\"ba\": 1}", "a"));

		// readDouble / readBoolean hardening.
		eq("double NaN falls back", 5.0, HermesConfigParser.readDouble("{\"a\": NaN}", "a", 5.0));
		eq("double Infinity falls back", 5.0, HermesConfigParser.readDouble("{\"a\": Infinity}", "a", 5.0));
		eq("double -Infinity falls back", 5.0, HermesConfigParser.readDouble("{\"a\": -Infinity}", "a", 5.0));
		eq("double overflow falls back", 5.0, HermesConfigParser.readDouble("{\"a\": 1e400}", "a", 5.0));
		eq("double from a quoted number", 8000.0,
				HermesConfigParser.readDouble("{\"a\": \"8000\"}", "a", 5.0));
		eq("double from junk falls back", 5.0, HermesConfigParser.readDouble("{\"a\": \"abc\"}", "a", 5.0));
		eq("double missing falls back", 5.0, HermesConfigParser.readDouble("{}", "a", 5.0));
		eq("boolean true", true, HermesConfigParser.readBoolean("{\"a\": true}", "a", false));
		eq("boolean false", false, HermesConfigParser.readBoolean("{\"a\": false}", "a", true));
		eq("boolean junk falls back", true, HermesConfigParser.readBoolean("{\"a\": 1}", "a", true));
		eq("boolean quoted falls back", true, HermesConfigParser.readBoolean("{\"a\": \"true\"}", "a", true));
	}

	private static void configValues() {
		section("config value hardening");
		// A 0.1.0-shaped file must keep loading with the same meaning.
		String old = "{\n"
				+ "  \"maxScrubSpeed\": 8000.0,\n"
				+ "  \"spoolUpSeconds\": 0.7,\n"
				+ "  \"spoolDownSeconds\": 0.35,\n"
				+ "  \"wheelHoldDelayMs\": 120,\n"
				+ "  \"wheelOuterRadius\": 92,\n"
				+ "  \"wheelInnerRadius\": 34,\n"
				+ "  \"wheelHysteresisDegrees\": 4.0,\n"
				+ "  \"previewSeconds\": 1.2,\n"
				+ "  \"releaseBounce\": 1.0,\n"
				+ "  \"resyncSeconds\": 1.5,\n"
				+ "  \"wheelOpenMs\": 140,\n"
				+ "  \"wheelCloseMs\": 110,\n"
				+ "  \"wheelTickGapMs\": 60,\n"
				+ "  \"hudDimAlpha\": 0.85,\n"
				+ "  \"hudLingerSeconds\": 2.5,\n"
				+ "  \"hudFadeInSeconds\": 0.15,\n"
				+ "  \"hudFadeOutSeconds\": 0.4,\n"
				+ "  \"hudOffsetY\": 12,\n"
				+ "  \"scrubTickSpacing\": 500.0,\n"
				+ "  \"scrubTickGapMs\": 60,\n"
				+ "  \"soundsEnabled\": true,\n"
				+ "  \"scrubSoundsEnabled\": true,\n"
				+ "  \"scrubSoundVolume\": 0.5,\n"
				+ "  \"clockHudEnabled\": true,\n"
				+ "  \"freezeEnabled\": true\n"
				+ "}\n";
		eq("0.1.0 file: speed", 8000.0, HermesConfigParser.readDouble(old, "maxScrubSpeed", -1));
		eq("0.1.0 file: radius", 92.0, HermesConfigParser.readDouble(old, "wheelOuterRadius", -1));
		eq("0.1.0 file: freeze", true, HermesConfigParser.readBoolean(old, "freezeEnabled", false));
		eq("0.1.0 file: last key", true, HermesConfigParser.readBoolean(old, "freezeEnabled", false));

		// A file with a stray nested object must not lose the settings after it.
		String withNested = "{\"meta\": {\"a\": 1, \"b\": 2}, \"maxScrubSpeed\": 4000.0, \"freezeEnabled\": false}";
		eq("nested junk does not hide later settings", 4000.0,
				HermesConfigParser.readDouble(withNested, "maxScrubSpeed", -1));
		eq("nested junk does not hide a later boolean", false,
				HermesConfigParser.readBoolean(withNested, "freezeEnabled", true));
	}

	// -- wheel layout -------------------------------------------------------

	private static void wheelLayout() {
		section("wheel layout");
		HermesWheelGeometry.Layout normal = HermesWheelGeometry.layout(854, 480, 92, 34);
		eq("centred x", 427, normal.cx());
		eq("outer radius honoured", 92.0, normal.outer());
		eq("inner radius honoured", 34.0, normal.inner());
		check("wheel + gap + pill centred vertically",
				Math.abs((normal.cy() - normal.outer())
						- (480 - (HermesWheelGeometry.pillTop(normal) + HermesWheelGeometry.PILL_H))) < 1.5);
		check("pill is on screen", HermesWheelGeometry.pillTop(normal)
				+ HermesWheelGeometry.PILL_H <= 480);

		// A small window shrinks the wheel to fit instead of running off it.
		HermesWheelGeometry.Layout small = HermesWheelGeometry.layout(320, 200, 92, 34);
		check("small window shrinks the wheel", small.outer() < 92.0);
		check("small window keeps the wheel on screen", small.cy() - small.outer() >= -1);
		check("small window keeps the pill on screen",
				HermesWheelGeometry.pillTop(small) + HermesWheelGeometry.PILL_H <= 200);
		check("small window keeps the inner radius inside the rim",
				small.inner() <= Math.max(8.0, small.outer() - 12.0));

		// The centre can never swallow the ring, whatever the config says.
		HermesWheelGeometry.Layout inverted = HermesWheelGeometry.layout(854, 480, 40, 48);
		check("centre never swallows the ring", inverted.inner() <= inverted.outer() - 12.0 + 1e-9);
		check("segment band survives", inverted.outer() - inverted.inner() >= 12.0 - 1e-9);

		// A tiny window must still produce a usable, finite layout.
		HermesWheelGeometry.Layout tiny = HermesWheelGeometry.layout(120, 90, 92, 34);
		check("tiny window outer is finite and positive",
				Double.isFinite(tiny.outer()) && tiny.outer() > 0.0);
		check("tiny window inner is finite and positive",
				Double.isFinite(tiny.inner()) && tiny.inner() > 0.0);
		check("tiny window inner stays inside the rim", tiny.inner() <= tiny.outer());

		// A zero or negative configured radius must not produce a NaN.
		HermesWheelGeometry.Layout zero = HermesWheelGeometry.layout(854, 480, 0, 0);
		check("zero radius is finite", Double.isFinite(zero.outer()) && Double.isFinite(zero.inner()));
		check("zero radius still has a ring", zero.outer() > zero.inner());
	}

	// -- segment selection --------------------------------------------------

	private static void segmentSelection() {
		section("segment selection");
		HermesWheelGeometry.Layout l = HermesWheelGeometry.layout(854, 480, 92, 34);
		int cx = l.cx();
		int cy = l.cy();
		double far = 300.0; // well outside the rim: distance must not matter

		// Sunset right (0 deg), Midnight bottom (90), Sunrise left (180), Noon top (270).
		eq("right is Sunset", 0, at(l, cx + far, cy));
		eq("bottom is Midnight", 1, at(l, cx, cy + far));
		eq("left is Sunrise", 2, at(l, cx - far, cy));
		eq("top is Noon", 3, at(l, cx, cy - far));

		// Direction, not distance: a flick of any length selects the same segment.
		eq("near right is Sunset", 0, at(l, cx + l.outer() * 0.8, cy));
		eq("far right is Sunset", 0, at(l, cx + 5000, cy));
		eq("diagonal right-down is Midnight", 1, at(l, cx + 200, cy + 200));
		eq("diagonal left-up is Noon", 3, at(l, cx - 200, cy - 200));

		// No outer-radius rejection: outside the rim still selects.
		check("outside the rim still selects",
				at(l, cx + far, cy) != HermesWheelGeometry.DEAD
						&& at(l, cx + far, cy) != HermesWheelGeometry.NONE);

		// Time not allowed (fixed-time dimension): nothing is selectable.
		eq("not allowed is NONE", HermesWheelGeometry.NONE,
				HermesWheelGeometry.segmentAt(l, cx + far, cy, -1, false, 4.0));
	}

	private static int at(HermesWheelGeometry.Layout l, double x, double y) {
		return HermesWheelGeometry.segmentAt(l, x, y, -1, true, 4.0);
	}

	private static void hysteresis() {
		section("segment hysteresis");
		HermesWheelGeometry.Layout l = HermesWheelGeometry.layout(854, 480, 92, 34);
		int cx = l.cx();
		int cy = l.cy();
		double r = 200.0;

		// Sitting just past the diagonal, with Sunset selected: the switch to
		// Midnight waits until the aim is past the boundary by the margin.
		double boundary = 45.0;
		double justPast = boundary + 1.0;
		double wellPast = boundary + 8.0;
		eq("no switch inside the margin", 0,
				HermesWheelGeometry.segmentAt(l, cx + r * Math.cos(Math.toRadians(justPast)),
						cy + r * Math.sin(Math.toRadians(justPast)), 0, true, 4.0));
		eq("switch past the margin", 1,
				HermesWheelGeometry.segmentAt(l, cx + r * Math.cos(Math.toRadians(wellPast)),
						cy + r * Math.sin(Math.toRadians(wellPast)), 0, true, 4.0));
		// Hysteresis 0 means switch immediately past the boundary.
		eq("zero hysteresis switches at once", 1,
				HermesWheelGeometry.segmentAt(l, cx + r * Math.cos(Math.toRadians(justPast)),
						cy + r * Math.sin(Math.toRadians(justPast)), 0, true, 0.0));

		// The same rule on the other side (Sunset -> Noon, counter-clockwise).
		double otherSide = -45.0 - 1.0;
		eq("no switch inside the margin (other side)", 0,
				HermesWheelGeometry.segmentAt(l, cx + r * Math.cos(Math.toRadians(otherSide)),
						cy + r * Math.sin(Math.toRadians(otherSide)), 0, true, 4.0));
		double otherWellPast = -45.0 - 8.0;
		eq("switch past the margin (other side)", 3,
				HermesWheelGeometry.segmentAt(l, cx + r * Math.cos(Math.toRadians(otherWellPast)),
						cy + r * Math.sin(Math.toRadians(otherWellPast)), 0, true, 4.0));

		// A teleport across the wheel switches at once (no hysteresis drag).
		eq("teleport switches at once", 3,
				HermesWheelGeometry.segmentAt(l, cx, cy - r, 0, true, 4.0));

		// Angular helpers.
		eq("angular distance 0..90", 90.0, HermesWheelGeometry.angularDistance(0, 90));
		eq("angular distance wraps", 10.0, HermesWheelGeometry.angularDistance(355, 5));
		eq("angular delta clockwise", 1.0, HermesWheelGeometry.angularDelta(0, 1));
		eq("angular delta counter", -1.0, HermesWheelGeometry.angularDelta(0, 3));
		eq("angular delta opposite", 0.0, HermesWheelGeometry.angularDelta(0, 2));
		check("beyond clockwise", HermesWheelGeometry.angleIsBeyond(50, 45, 1.0));
		check("not beyond clockwise", !HermesWheelGeometry.angleIsBeyond(40, 45, 1.0));
		check("beyond counter", HermesWheelGeometry.angleIsBeyond(-50, -45, -1.0));
	}

	private static void realPill() {
		section("Real pill hitbox");
		HermesWheelGeometry.Layout l = HermesWheelGeometry.layout(854, 480, 92, 34);
		int cx = l.cx();
		int top = HermesWheelGeometry.pillTop(l);

		// Inside the pill box.
		eq("pill centre is Real", HermesWheelGeometry.REAL,
				HermesWheelGeometry.segmentAt(l, cx, top + 10, -1, true, 4.0));
		eq("pill left edge is Real", HermesWheelGeometry.REAL,
				HermesWheelGeometry.segmentAt(l, cx - 58, top + 10, -1, true, 4.0));
		eq("pill right edge is Real", HermesWheelGeometry.REAL,
				HermesWheelGeometry.segmentAt(l, cx + 57, top + 10, -1, true, 4.0));

		// The small margin around the box.
		eq("margin above the pill is Real", HermesWheelGeometry.REAL,
				HermesWheelGeometry.segmentAt(l, cx, top - 3, -1, true, 4.0));
		eq("margin left of the pill is Real", HermesWheelGeometry.REAL,
				HermesWheelGeometry.segmentAt(l, cx - 62, top + 10, -1, true, 4.0));

		// The short capped overshoot below the pill.
		eq("overshoot below the pill is Real", HermesWheelGeometry.REAL,
				HermesWheelGeometry.segmentAt(l, cx, top + HermesWheelGeometry.PILL_H + 5, -1, true, 4.0));

		// Below the overshoot the angle decides again: a down-left flick for
		// Midnight must never confirm Real.
		int belowOvershoot = top + HermesWheelGeometry.PILL_H + 40;
		int downLeft = HermesWheelGeometry.segmentAt(l, cx - 40, belowOvershoot, -1, true, 4.0);
		check("below the overshoot the angle decides again", downLeft != HermesWheelGeometry.REAL);
		eq("below the overshoot, down-left is Midnight", 1, downLeft);

		// Stickiness: while Real is already selected the box is wider (pad 10
		// instead of 6), so a point in that extra margin is Real only then.
		int edge = cx - 66;
		check("Real is sticky at its edge",
				HermesWheelGeometry.segmentAt(l, edge, top + 10, HermesWheelGeometry.REAL, true, 4.0)
						== HermesWheelGeometry.REAL);
		check("Real is not sticky when something else is selected",
				HermesWheelGeometry.segmentAt(l, edge, top + 10, 0, true, 4.0)
						!= HermesWheelGeometry.REAL);
	}

	private static void deadZone() {
		section("centre dead zone");
		HermesWheelGeometry.Layout l = HermesWheelGeometry.layout(854, 480, 92, 34);
		int cx = l.cx();
		int cy = l.cy();
		// The cursor starts in the centre: opening the wheel can never select.
		eq("centre is DEAD", HermesWheelGeometry.DEAD,
				HermesWheelGeometry.segmentAt(l, cx, cy, -1, true, 4.0));
		eq("just inside the inner radius is DEAD", HermesWheelGeometry.DEAD,
				HermesWheelGeometry.segmentAt(l, cx + l.inner() - 1, cy, -1, true, 4.0));
		eq("just outside the inner radius selects", 0,
				HermesWheelGeometry.segmentAt(l, cx + l.inner() + 1, cy, -1, true, 4.0));
		// The dead zone wins even when a segment is already selected.
		eq("centre is DEAD with a segment selected", HermesWheelGeometry.DEAD,
				HermesWheelGeometry.segmentAt(l, cx, cy, 0, true, 4.0));
		// And the pill must never reach up into the centre.
		check("pill is below the wheel",
				HermesWheelGeometry.pillTop(l) > l.cy() + l.outer());
	}

	// -- assertions ---------------------------------------------------------

	private static void section(String name) {
		System.out.println();
		System.out.println("== " + name);
	}

	private static void check(String label, boolean ok) {
		if (ok) {
			passed++;
			System.out.println("  PASS  " + label);
		} else {
			failed++;
			System.out.println("  FAIL  " + label);
		}
	}

	private static void eq(String label, Object expected, Object actual) {
		boolean ok = expected == null ? actual == null : expected.equals(actual);
		if (ok) {
			passed++;
			System.out.println("  PASS  " + label);
		} else {
			failed++;
			System.out.println("  FAIL  " + label + " — expected [" + expected + "] got [" + actual + "]");
		}
	}

	private static void eq(String label, double expected, double actual) {
		boolean ok = Math.abs(expected - actual) < 1e-9;
		if (ok) {
			passed++;
			System.out.println("  PASS  " + label);
		} else {
			failed++;
			System.out.println("  FAIL  " + label + " — expected [" + expected + "] got [" + actual + "]");
		}
	}

	private static void same(String label, long a, long b) {
		check(label, a == b);
	}
}
