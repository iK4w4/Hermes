package com.ik4w4.hermes;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The clock's ownership rules, exercised headless.
 *
 * <p>{@link HermesClock} has no Minecraft dependencies in its state machine —
 * only its config and the frame clock — so the rules that matter can be driven
 * directly: inject a config, step frames with a controlled delta, and assert
 * who owns the offset afterwards. This is the part of the mod most likely to
 * wedge, and the part a manual test cannot reach reliably.
 */
public final class HermesClockStateTest {
	private static int passed;
	private static int failed;

	private static Class<?> clockClass;
	private static Method onFrame;
	private static Method glideToDayTime;
	private static Method glideOffsetTo;
	private static Method freezeNow;
	private static Method unfreeze;
	private static Method requestResync;
	private static Method setScrubDirection;
	private static Method releaseScrub;
	private static Method resetForNewWorld;
	private static Method armFreezeAfterGlide;
	private static Method toggleFrozen;
	private static Method offsetTicks;
	private static Method visualTime;
	private static Method frozen;
	private static Field offsetField;
	private static Field lastFrameField;
	private static Field timeAllowedField;
	private static Field frozenField;
	private static Field freezePendingField;
	private static Field freezeAfterGlideField;
	private static Field glidingField;
	private static Field resyncingField;
	private static Field scrubDirField;
	private static Object config;

	private HermesClockStateTest() {
	}

	public static void main(String[] args) throws Exception {
		prepare();
		freezeDuringGlideArmsLanding();
		freezeDuringResyncCancelsAndPins();
		glideClearsArmedFreeze();
		alreadyThereStopsCleanly();
		resyncCancelsGlide();
		scrubCancelsGlideAndDisarms();
		offsetTicksHonoursTimeAllowed();
		saneDurations();
		resetForNewWorldClearsEverything();
		noStuckStateAfterManyTransitions();
		System.out.println();
		System.out.println("passed=" + passed + " failed=" + failed);
		if (failed > 0) {
			System.exit(1);
		}
	}

	// -- setup --------------------------------------------------------------

	private static void prepare() throws Exception {
		Class<?> cfgClass = Class.forName("com.ik4w4.hermes.HermesConfig");
		Constructor<?> cfgCtor = cfgClass.getDeclaredConstructor();
		cfgCtor.setAccessible(true);
		config = cfgCtor.newInstance();
		Field instance = cfgClass.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, config);

		clockClass = Class.forName("com.ik4w4.hermes.HermesClock");
		onFrame = clockClass.getMethod("onFrame");
		glideToDayTime = clockClass.getMethod("glideToDayTime", int.class, double.class);
		glideOffsetTo = clockClass.getMethod("glideOffsetTo", double.class, double.class);
		freezeNow = clockClass.getMethod("freezeNow");
		unfreeze = clockClass.getMethod("unfreeze");
		requestResync = clockClass.getMethod("requestResync");
		setScrubDirection = clockClass.getMethod("setScrubDirection", int.class);
		releaseScrub = clockClass.getMethod("releaseScrub");
		resetForNewWorld = clockClass.getMethod("resetForNewWorld");
		armFreezeAfterGlide = clockClass.getMethod("armFreezeAfterGlide");
		toggleFrozen = clockClass.getMethod("toggleFrozen");
		offsetTicks = clockClass.getMethod("offsetTicks");
		visualTime = clockClass.getMethod("visualTime");
		frozen = clockClass.getMethod("frozen");

		offsetField = field("offset");
		lastFrameField = field("lastFrameNanos");
		timeAllowedField = field("timeAllowed");
		frozenField = field("frozen");
		freezePendingField = field("freezePending");
		freezeAfterGlideField = field("freezeAfterGlide");
		glidingField = field("gliding");
		resyncingField = field("resyncing");
		scrubDirField = field("scrubDir");
	}

	private static Field field(String name) throws Exception {
		Field f = clockClass.getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	private static Object newClock() throws Exception {
		Object clock = clockClass.getDeclaredConstructor().newInstance();
		// First frame only stamps the clock; the second integrates.
		onFrame.invoke(clock);
		return clock;
	}

	/** Step one frame with a controlled delta, in seconds. */
	private static void step(Object clock, double seconds) throws Exception {
		long now = System.nanoTime();
		lastFrameField.setLong(clock, now - (long) (seconds * 1_000_000_000.0));
		onFrame.invoke(clock);
	}

	/** Run frames until the predicate holds or the budget runs out. */
	private static boolean runUntil(Object clock, double seconds, Condition done) throws Exception {
		for (int i = 0; i < 400; i++) {
			step(clock, seconds);
			if (done.test()) {
				return true;
			}
		}
		return false;
	}

	private interface Condition {
		boolean test() throws Exception;
	}

	// -- the ownership rules ------------------------------------------------

	private static void freezeDuringGlideArmsLanding() throws Exception {
		section("freezeNow() during a glide arms the landing freeze");
		Object clock = newClock();
		glideToDayTime.invoke(clock, 6000, 0.4);
		check("a glide is running", (boolean) glidingField.get(clock));
		freezeNow.invoke(clock);
		check("freeze is armed, not engaged", (boolean) freezeAfterGlideField.get(clock)
				&& !(boolean) frozenField.get(clock));
		check("the glide keeps running", (boolean) glidingField.get(clock));
		boolean landed = runUntil(clock, 0.05, () -> !(boolean) glidingField.get(clock));
		check("the glide lands", landed);
		check("freeze engaged on landing", (boolean) frozenField.get(clock));
		check("the armed flag is cleared", !(boolean) freezeAfterGlideField.get(clock));
		check("the sky landed on the preset",
				Math.abs(dayTime(clock) - 6000.0) < 1.0);
	}

	private static void freezeDuringResyncCancelsAndPins() throws Exception {
		section("freezeNow() during a resync cancels it and pins now");
		Object clock = newClock();
		offsetField.setDouble(clock, 5000.0);
		requestResync.invoke(clock);
		check("a resync is running", (boolean) resyncingField.get(clock));
		step(clock, 0.05);
		double before = (double) offsetField.get(clock);
		freezeNow.invoke(clock);
		check("the resync is cancelled", !(boolean) resyncingField.get(clock));
		check("freeze is engaged", (boolean) frozenField.get(clock));
		check("the moment was pinned, not reset", Math.abs((double) offsetField.get(clock) - before) < 1.0);
		// The pin holds through later frames.
		double pinned = (double) visualTime.invoke(clock);
		step(clock, 0.1);
		step(clock, 0.1);
		check("the pin holds the visual time", Math.abs((double) visualTime.invoke(clock) - pinned) < 1.0);
	}

	private static void glideClearsArmedFreeze() throws Exception {
		section("a glide starter clears an armed freeze");
		Object clock = newClock();
		glideToDayTime.invoke(clock, 6000, 0.4);
		freezeNow.invoke(clock);
		check("armed", (boolean) freezeAfterGlideField.get(clock));
		// A second glide (the Real pill, or another preset) must not inherit it.
		glideOffsetTo.invoke(clock, 0.0, 0.4);
		check("the new glide cleared the armed freeze", !(boolean) freezeAfterGlideField.get(clock));
		boolean landed = runUntil(clock, 0.05, () -> !(boolean) glidingField.get(clock));
		check("the glide lands", landed);
		check("no freeze was engaged by the stale arm", !(boolean) frozenField.get(clock));
		check("the sky is home", Math.abs((double) offsetField.get(clock)) < 0.5);
	}

	private static void alreadyThereStopsCleanly() throws Exception {
		section("already-there / already-home stop cleanly");
		Object clock = newClock();
		// Already at Noon: the glide is a no-op, but the arm still engages.
		double now = dayTime(clock);
		glideToDayTime.invoke(clock, (int) Math.round(now), 0.4);
		check("no glide started", !(boolean) glidingField.get(clock));
		armFreezeAfterGlide.invoke(clock);
		check("the freeze engaged at once", (boolean) frozenField.get(clock));

		// Already home: glideOffsetTo(0) is an arrival, not a no-op.
		Object clock2 = newClock();
		offsetField.setDouble(clock2, 0.0);
		glideOffsetTo.invoke(clock2, 0.0, 0.4);
		check("no glide started when already home", !(boolean) glidingField.get(clock2));
		check("already home leaves the sky flowing", !(boolean) frozenField.get(clock2));

		// Mid-glide retarget onto the current position stops the glide.
		Object clock3 = newClock();
		glideToDayTime.invoke(clock3, 6000, 1.0);
		step(clock3, 0.05);
		check("gliding", (boolean) glidingField.get(clock3));
		double here = dayTime(clock3);
		glideToDayTime.invoke(clock3, (int) Math.round(here), 1.0);
		check("retarget onto the current time stops the glide", !(boolean) glidingField.get(clock3));
		check("the armed freeze was cleared", !(boolean) freezeAfterGlideField.get(clock3));
	}

	private static void resyncCancelsGlide() throws Exception {
		section("requestResync() cancels a running glide");
		Object clock = newClock();
		glideToDayTime.invoke(clock, 6000, 1.0);
		step(clock, 0.05);
		check("gliding", (boolean) glidingField.get(clock));
		requestResync.invoke(clock);
		check("the glide is cancelled", !(boolean) glidingField.get(clock));
		check("the resync took over", (boolean) resyncingField.get(clock));
		boolean landed = runUntil(clock, 0.05, () -> !(boolean) resyncingField.get(clock));
		check("the resync lands", landed);
		check("the sky is home", Math.abs((double) offsetField.get(clock)) < 0.5);
		check("resync unfreezes", !(boolean) frozenField.get(clock));
	}

	private static void scrubCancelsGlideAndDisarms() throws Exception {
		section("starting a scrub cancels a glide and disarms the landing freeze");
		Object clock = newClock();
		glideToDayTime.invoke(clock, 6000, 1.0);
		freezeNow.invoke(clock);
		check("gliding with an armed freeze",
				(boolean) glidingField.get(clock) && (boolean) freezeAfterGlideField.get(clock));
		setScrubDirection.invoke(clock, 1);
		check("the glide is cancelled", !(boolean) glidingField.get(clock));
		check("the armed freeze is disarmed", !(boolean) freezeAfterGlideField.get(clock));
		check("the scrub owns the sky", (int) scrubDirField.get(clock) == 1);
		check("no freeze is engaged", !(boolean) frozenField.get(clock));

		// A scrub release with the freeze setting on arms freeze-after-settle,
		// which engages once the spring lands.
		Object clock2 = newClock();
		setScrubDirection.invoke(clock2, 1);
		step(clock2, 0.05);
		step(clock2, 0.05);
		setScrubDirection.invoke(clock2, 0);
		releaseScrub.invoke(clock2);
		check("freeze is pending after release", (boolean) freezePendingField.get(clock2));
		boolean settled = runUntil(clock2, 0.05, () -> (boolean) frozenField.get(clock2));
		check("freeze engages once the spring settles", settled);
		check("the pending flag is cleared", !(boolean) freezePendingField.get(clock2));
	}

	private static void offsetTicksHonoursTimeAllowed() throws Exception {
		section("offsetTicks() returns 0 while visual time is not allowed");
		Object clock = newClock();
		offsetField.setDouble(clock, 4000.0);
		check("allowed: the offset is reported", offsetTicks.invoke(clock).equals(4000L));
		timeAllowedField.setBoolean(clock, false);
		check("not allowed: zero", offsetTicks.invoke(clock).equals(0L));
		// And a scrub direction is refused outright.
		setScrubDirection.invoke(clock, 1);
		check("not allowed: no scrub starts", (int) scrubDirField.get(clock) == 0);
		// A glide is refused too.
		glideToDayTime.invoke(clock, 6000, 0.4);
		check("not allowed: no glide starts", !(boolean) glidingField.get(clock));
		timeAllowedField.setBoolean(clock, true);
	}

	private static void saneDurations() throws Exception {
		section("durations pass through saneDuration()");
		// NaN and infinity must not wedge a glide: t stays NaN and nothing lands.
		for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY,
				Double.NEGATIVE_INFINITY, 0.0, -1.0}) {
			Object clock = newClock();
			glideToDayTime.invoke(clock, 6000, bad);
			boolean landed = runUntil(clock, 0.05, () -> !(boolean) glidingField.get(clock));
			check("a glide with duration " + bad + " still lands", landed);
		}
		// A resync with a hostile duration must land too.
		Object clock = newClock();
		offsetField.setDouble(clock, 5000.0);
		requestResync.invoke(clock);
		boolean landed = runUntil(clock, 0.05, () -> !(boolean) resyncingField.get(clock));
		check("the resync lands", landed);
	}

	private static void resetForNewWorldClearsEverything() throws Exception {
		section("resetForNewWorld() clears every owner");
		Object clock = newClock();
		glideToDayTime.invoke(clock, 6000, 1.0);
		freezeNow.invoke(clock);
		step(clock, 0.05);
		resetForNewWorld.invoke(clock);
		check("offset is zero", (double) offsetField.get(clock) == 0.0);
		check("not gliding", !(boolean) glidingField.get(clock));
		check("not resyncing", !(boolean) resyncingField.get(clock));
		check("not frozen", !(boolean) frozenField.get(clock));
		check("no armed freeze", !(boolean) freezeAfterGlideField.get(clock));
		check("no pending freeze", !(boolean) freezePendingField.get(clock));
		check("no scrub direction", (int) scrubDirField.get(clock) == 0);
		// And the clock still runs after the reset.
		step(clock, 0.05);
		check("the clock keeps running", Double.isFinite((double) visualTime.invoke(clock)));
	}

	private static void noStuckStateAfterManyTransitions() throws Exception {
		section("no stuck state after many owner transitions");
		Object clock = newClock();
		// Hammer the owners in a hostile order; the clock must always end up
		// in a state where a fresh glide can still land.
		for (int i = 0; i < 40; i++) {
			switch (i % 8) {
				case 0 -> glideToDayTime.invoke(clock, (i * 613) % 24000, 0.2);
				case 1 -> freezeNow.invoke(clock);
				case 2 -> setScrubDirection.invoke(clock, (i % 3) - 1);
				case 3 -> requestResync.invoke(clock);
				case 4 -> armFreezeAfterGlide.invoke(clock);
				case 5 -> unfreeze.invoke(clock);
				case 6 -> releaseScrub.invoke(clock);
				default -> toggleFrozen.invoke(clock);
			}
			step(clock, 0.05);
		}
		// Clear the scrub so the clock is free to glide again.
		setScrubDirection.invoke(clock, 0);
		unfreeze.invoke(clock);
		runUntil(clock, 0.05, () -> !(boolean) glidingField.get(clock)
				&& !(boolean) resyncingField.get(clock));
		glideToDayTime.invoke(clock, 12000, 0.4);
		boolean landed = runUntil(clock, 0.05, () -> !(boolean) glidingField.get(clock));
		check("a fresh glide still lands after the hammering", landed);
		check("and lands on the preset", Math.abs(dayTime(clock) - 12000.0) < 1.0);
		check("the offset stays normalised",
				Math.abs((double) offsetField.get(clock)) <= 12000.0);
	}

	// -- helpers ------------------------------------------------------------

	private static double dayTime(Object clock) throws Exception {
		double v = (double) visualTime.invoke(clock);
		return ((v % 24000.0) + 24000.0) % 24000.0;
	}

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
}
