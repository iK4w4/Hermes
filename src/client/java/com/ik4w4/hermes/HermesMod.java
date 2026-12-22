package com.ik4w4.hermes;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.lwjgl.sdl.SDLMouse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HermesMod implements ClientModInitializer {
	/** Transition-only logging: silent per frame; a scrub, wheel open or
	 * resync leaves one line in latest.log. */
	private static final Logger LOGGER = LoggerFactory.getLogger("hermes");

	public static final HermesClock CLOCK = new HermesClock();

	public static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath("hermes", "hermes"));

	/** True while any screen is open; Minecraft no longer exposes its screen field. */
	public static boolean screenOpen;
	/** The currently open screen (null if none); tracked the same way. */
	public static net.minecraft.client.gui.screens.Screen currentScreen;

	private static KeyMapping scrubForwardKey;
	private static KeyMapping scrubBackKey;
	private static KeyMapping resyncKey;
	private static KeyMapping configKey;
	private static KeyMapping freezeKey;
	private static KeyMapping wheelKey;

	/** Last scrub direction seen by onFrame, for start/end logging. */
	private static int lastScrubDir;

	// Wheel key: ONE state machine, polled once per client tick in
	// the END_CLIENT_TICK handler, one clock, no other writers. It
	// reads the wheel KeyMapping's
	// held state (default middle mouse, rebindable) for holds and
	// releases, and the mapping's queued clicks for press edges —
	// edges are events, so a tap shorter than a frame gap still
	// registers (polling held state alone lost those).
	//
	// IDLE --press--> PRESSED --release before the hold delay--> the
	// deferred pick fires on release (only if this press really
	// deferred a pick — see pressCanPick); PRESSED --held past the
	// delay--> WHEEL (pick dead, wheel opens from the tick); WHEEL or
	// SPENT --release--> IDLE. A press that meets a screen mid-way is
	// SPENT: it can never fire a pick into or out of a screen. A press
	// already held when the world becomes active (it began during a
	// screen — the old code missed its rising edge and the hold was
	// dead until a fresh press) is adopted as PRESSED from the first
	// frame it is seen, so holding through a closing screen still
	// opens the wheel; it just can never produce a pick.
	private static final int MB_IDLE = 0;
	private static final int MB_PRESSED = 1;
	private static final int MB_WHEEL = 2;
	private static final int MB_SPENT = 3;
	private static int middleState = MB_IDLE;
	private static long middlePressNanos;
	private static boolean middlePrev;
	private static boolean pressCanPick;
	/** This continuous hold already opened a wheel once: it must not
	 * adopt or re-promote after that wheel is dismissed (Esc) — one
	 * hold, one wheel. Cleared when the hold ends. */
	private static boolean pressOpenedWheel;
	private static net.minecraft.client.multiplayer.ClientLevel lastLevel;
	private static boolean pendingWheelOpen;
	/** Scratch buffers for SDL_GetMouseState (the coordinates are
	 * unused; the button mask is the point). Allocated once. */
	private static final java.nio.FloatBuffer MOUSE_STATE_X = org.lwjgl.BufferUtils.createFloatBuffer(1);
	private static final java.nio.FloatBuffer MOUSE_STATE_Y = org.lwjgl.BufferUtils.createFloatBuffer(1);

	private static HermesWheelScreen activeWheel;

	@Override
	public void onInitializeClient() {
		HermesConfig.get(); // load (or create with defaults) config/hermes.json
		HermesCommand.register(); // /hermes — opens the settings screen
		scrubForwardKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hermes.scrub_forward", InputConstants.KEY_UP, CATEGORY));
		scrubBackKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hermes.scrub_back", InputConstants.KEY_DOWN, CATEGORY));
		resyncKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hermes.resync", InputConstants.UNKNOWN.getValue(), CATEGORY));
		configKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hermes.config", InputConstants.UNKNOWN.getValue(), CATEGORY));
		freezeKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hermes.freeze", InputConstants.UNKNOWN.getValue(), CATEGORY));
		// The wheel key is a real, rebindable control like every other
		// Hermes action (Controls → Hermes → Open Sky Wheel), default
		// middle mouse. The state machine polls this mapping's held
		// state, so ANY bound key or button drives it — and rebinding
		// it off the middle button hands pick-block back to vanilla
		// untouched (see deferPickIfNeeded).
		wheelKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hermes.wheel", InputConstants.Type.MOUSE, 2, CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.level != lastLevel) {
				// New world, dimension or server: start from the real sky.
				lastLevel = client.level;
				CLOCK.resetForNewWorld();
				if (activeWheel != null && currentScreen == activeWheel) {
					// Discard, don't cancel: the clock was just reset
					// for the new world; the wheel ends at once, no
					// close animation on a world that is gone.
					activeWheel.discardQuietly();
					client.gui.setScreen(null);
				}
				activeWheel = null;
				pendingWheelOpen = false;
				middleState = MB_IDLE;
				// A scrub in flight when the world changed must not leave
				// lastScrubDir set: the next frame would read the drop to 0
				// as a real release, arm freeze-after-settle on the freshly
				// reset clock, and freeze the NEW world's sky at real time.
				lastScrubDir = 0;
				// The physical truth, not a forced false: the release
				// edge is read off this, and a hold carried through
				// the load must not produce a phantom release (its
				// pick, if any, was never deferred in this world).
				middlePrev = wheelKeyDown();
				pressOpenedWheel = false;
				pressCanPick = false;
				// Clicks queued during the load belong to the old
				// world (or the loading screen): drain them here so
				// the same tick's poll cannot mistake a carried hold
				// for a fresh in-world press with a pick owed.
				if (wheelKey != null) {
					while (wheelKey.consumeClick()) {
						// discarded
					}
				}
			}
			if (client.level != null) {
				CLOCK.onLevelTick(client.level);
			}
			if (screenOpen) {
				pendingWheelOpen = false;
			}
			// The one-shot keys act only in-world with no screen up:
			// unguarded, a Freeze press on the title screen flipped
			// clock state and logged a toggle that the next world
			// load silently discarded, and clicks queued behind an
			// open screen could fire mid-conversation.
			boolean keysLive = !screenOpen && client.level != null && client.player != null;
			while (configKey.consumeClick()) {
				if (keysLive && !screenOpen) {
					client.gui.setScreen(new HermesConfigScreen(currentScreen));
				}
			}
			while (resyncKey.consumeClick()) {
				if (keysLive && !screenOpen) {
					LOGGER.info("HERMES resync requested, offset was {} ticks", CLOCK.offsetTicks());
					CLOCK.requestResync();
				}
			}
			while (freezeKey.consumeClick()) {
				if (keysLive && !screenOpen) {
					LOGGER.info("HERMES freeze toggled: {}", CLOCK.toggleFrozen());
				}
			}
			// The wheel-key state machine lives HERE, in the tick,
			// with the other keys — the same place vanilla's own key
			// handling runs, so its timing is vanilla's timing. It
			// used to be polled from the render frame; that split
			// (edges in one cadence, opens in another) is gone.
			// keysLive is a snapshot from BEFORE the loops above, and
			// the config loop can open the settings screen mid-tick —
			// the loops re-check the live flag, and the poll must
			// too, or a deferred pick fires into the screen that
			// just opened (the machine's rule: a press that meets a
			// screen is spent, never fired).
			pollWheelButton(client, keysLive && !screenOpen);
			// Open the wheel from the tick, not the render frame: setScreen
			// during renderFrame is unsafe, and the tick is where input
			// state is settled. gui.setScreen, NOT setScreenAndShow:
			// the latter forces a whole extra frame synchronously
			// inside the tick (a documented 26.3 open/close flicker —
			// the new screen renders nested inside the current frame,
			// then again on schedule). The plain setter lets the next
			// scheduled frame present the wheel, once.
			if (pendingWheelOpen && client.level != null && !screenOpen) {
				pendingWheelOpen = false;
				activeWheel = new HermesWheelScreen(CLOCK);
				LOGGER.info("HERMES wheel opened");
				client.gui.setScreen(activeWheel);
			}
			// (The wheel closes ITSELF from its own tick when its
			// close animation finishes — no close handshake here.)
			// A wheel replaced by another screen without a level change
			// (the death screen is the concrete case) is gone for good:
			// drop the reference instead of polling a dead screen's
			// close flag every tick until the next wheel opens.
			if (activeWheel != null && currentScreen != activeWheel && !pendingWheelOpen) {
				activeWheel = null;
			}
		});

		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR,
				Identifier.fromNamespaceAndPath("hermes", "clock_hud"),
				(graphics, deltaTracker) -> HermesHud.render(graphics, CLOCK));
		LOGGER.info("HERMES ready: hold Up/Down arrows to scrub time, hold the wheel key (default middle mouse) for the wheel, Resync key to hand the sky back");
	}

	/** True while the wheel is the open screen (including its
	 * close animation): the HUD clock stays up under it, so the
	 * open has no instant-cut gap. */
	public static boolean wheelScreenOpen() {
		return activeWheel != null && currentScreen == activeWheel;
	}

	/**
	 * The wheel key's PHYSICAL held state, whatever it is bound to.
	 *
	 * <p>Never {@code KeyMapping.isDown()}: {@code Gui.setScreen}
	 * calls {@code KeyMapping.releaseAll()} (verified in the 26.3
	 * jar bytecode) — the mapping forgets every hold the instant
	 * ANY screen opens, while the finger is still down. A hold
	 * check built on the mapping therefore reads "released"
	 * inside the very screen the hold opened. Combined with an
	 * instant-open binding and a backstop that trusted it, the
	 * wheel closed on its first tick, the machine reset as if the
	 * press had ended, and the still-held key's repeat events
	 * opened it again — the open/close strobe. SDL keyboard state
	 * and the MouseHandler's button fields are the hardware
	 * truth; no screen open touches them, so this reads true from
	 * the first tick to the real release.
	 */
	public static boolean wheelKeyDown() {
		return keyMappingDown(wheelKey);
	}

	/**
	 * A binding's PHYSICAL held state, whatever it is bound to. Shared by
	 * the wheel key and the two scrub keys: {@code Gui.setScreen} calls
	 * {@code KeyMapping.releaseAll()}, so {@code KeyMapping.isDown()} reads
	 * "released" for the rest of any hold that opens a screen — an arrow
	 * held through a screen change (the wheel, the settings screen, a
	 * disconnect) came back as a fresh press and scrubbed again from zero.
	 *
	 * <p>SDL keyboard state and the MouseHandler's button fields are the
	 * hardware truth; no screen open touches them.
	 */
	private static boolean keyMappingDown(KeyMapping mapping) {
		if (mapping == null) {
			return false;
		}
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
		if (bound.getType() == InputConstants.Type.KEYBOARD
				&& bound.getValue() >= 0 && bound.getValue() < 512) {
			// 26.3 keyboard values are SDL scancodes; isKeyDown
			// reads SDL_GetKeyboardState directly. The 512 bound
			// is SDL's scancode count: the callee indexes its
			// state buffer unchecked, so an out-of-range value
			// (no real binding produces one) must never reach it.
			return InputConstants.isKeyDown(bound.getValue());
		}
		if (bound.getType() == InputConstants.Type.MOUSE) {
			// The MouseHandler's button fields are set by the
			// button callback itself and survive screen opens
			// (releaseMouse does not clear them — verified).
			var mouse = Minecraft.getInstance().mouseHandler;
			return switch (bound.getValue()) {
				case 0 -> mouse.isLeftPressed();
				case 1 -> mouse.isRightPressed();
				case 2 -> mouse.isMiddlePressed();
				case 3, 4 -> (SDLMouse.SDL_GetMouseState(MOUSE_STATE_X, MOUSE_STATE_Y)
						& (1 << bound.getValue())) != 0;
				default -> mapping.isDown();
			};
		}
		return mapping.isDown();
	}

	/** True while the wheel key is bound to the middle mouse button —
	 * the only binding under which middle presses are also picks, and
	 * therefore the only one the pick deferral may touch. */
	public static boolean wheelKeyIsMiddleMouse() {
		if (wheelKey == null) {
			return false;
		}
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(wheelKey);
		return bound.getType() == InputConstants.Type.MOUSE && bound.getValue() == 2;
	}

	/** True when pick-block itself is also bound to the middle
	 * button — the deferral exists only while the wheel key and the
	 * pick key are the SAME physical button. If the player rebinds
	 * pick elsewhere, a middle press defers nothing, so it must
	 * also re-fire nothing. */
	private static boolean pickSharesMiddleButton(Minecraft client) {
		if (!wheelKeyIsMiddleMouse()) {
			return false;
		}
		InputConstants.Key pick = KeyMappingHelper.getBoundKeyOf(client.options.keyPickItem);
		return pick.getType() == InputConstants.Type.MOUSE && pick.getValue() == 2;
	}

	/** True if this mouse release is the wheel key letting go,
	 * whatever it is bound to (KeyMapping's own matching, so any
	 * rebind works). */
	public static boolean isWheelKeyMouseRelease(net.minecraft.client.input.MouseButtonEvent event) {
		return wheelKey != null && wheelKey.matchesMouse(event);
	}

	/** True if this keyboard release is the wheel key letting go,
	 * whatever it is bound to. */
	public static boolean isWheelKeyKeyboardRelease(net.minecraft.client.input.KeyEvent event) {
		return wheelKey != null && wheelKey.matches(event);
	}

	/**
	 * Called from the pick hook (MinecraftMixin) at the head of vanilla
	 * pick block. Returns true when this pick belongs to the current
	 * undecided middle press and must wait for the tap/hold verdict.
	 * Keyboard-triggered picks (middle not down) are never deferred,
	 * and a press the state machine has already decided (wheel or
	 * spent) never defers again.
	 */
	public static boolean deferPickIfNeeded() {
		Minecraft client = Minecraft.getInstance();
		if (screenOpen || client.level == null || client.player == null) {
			return false;
		}
		// Only a middle-mouse wheel binding shares a button with pick
		// block — and only while pick-block itself still lives on
		// that button. Otherwise middle clicks are pure vanilla:
		// never deferred, never touched.
		if (!pickSharesMiddleButton(client)) {
			return false;
		}
		if (!client.mouseHandler.isMiddlePressed()) {
			return false;
		}
		if (middleState == MB_IDLE) {
			// The tick met this press before the frame poll did: seed
			// the machine here so both paths agree on one press, one
			// timestamp. Vanilla itself delivered this pick, so the
			// press provably began in-world: it may fire on release.
			middleState = MB_PRESSED;
			middlePressNanos = System.nanoTime();
			middlePrev = true;
			pressCanPick = true;
			pressOpenedWheel = false;
		}
		return middleState == MB_PRESSED;
	}

	/** Screen state, driven by GuiMixin. */
	public static void onScreenChanged(Screen screen) {
		screenOpen = screen != null;
		currentScreen = screen;
	}

	/** Called once per frame from MinecraftMixin on renderFrame
	 * (client thread). (Hermes opens its screens with
	 * gui.setScreen, never setScreenAndShow, so its own opens no
	 * longer force a re-entrant frame inside the tick; another
	 * mod's setScreenAndShow could still re-enter here — it
	 * touches only the clock and the sounds, never the wheel
	 * machine, so the re-entry is harmless.) */
	public static void onFrame() {
		Minecraft client = Minecraft.getInstance();
		int dir = 0;
		boolean fwd = keyMappingDown(scrubForwardKey);
		boolean back = keyMappingDown(scrubBackKey);
		if (client.level == null || client.player == null || screenOpen) {
			// A scrub ended by a screen opening mid-hold settles
			// exactly like a release — freeze-after-settle included —
			// instead of stopping dead with no freeze.
			if (lastScrubDir != 0) {
				LOGGER.info("HERMES scrub end offset={} ticks visual={}", CLOCK.offsetTicks(),
						HermesClock.formatTime(CLOCK.visualTime()));
				CLOCK.releaseScrub();
				lastScrubDir = 0;
			}
			CLOCK.setScrubDirection(0);
		} else {
			if (fwd) {
				dir += 1;
			}
			if (back) {
				dir -= 1;
			}
			if (dir != lastScrubDir) {
				if (dir != 0) {
					if (lastScrubDir != 0) {
						// A direct flip (+1 straight to -1): the old
						// scrub ended too — log it, or the record
						// shows two starts and no end.
						LOGGER.info("HERMES scrub end offset={} ticks visual={}", CLOCK.offsetTicks(),
								HermesClock.formatTime(CLOCK.visualTime()));
					}
					LOGGER.info("HERMES scrub start dir={} timeAllowed={}", dir, CLOCK.timeAllowed());
				} else {
					LOGGER.info("HERMES scrub end offset={} ticks visual={}", CLOCK.offsetTicks(),
							HermesClock.formatTime(CLOCK.visualTime()));
					CLOCK.releaseScrub();
				}
				lastScrubDir = dir;
			}
			CLOCK.setScrubDirection(dir);
		}
		CLOCK.onFrame();
		if (client.level == null || client.player == null || screenOpen) {
			// The sound gets the same release the clock got: tick
			// it with no direction and it plays the settle blip
			// once, at the moment the scrub actually ends, then
			// stays quiet. (Calling silence() here instead left
			// the falling edge unseen, and the blip fired late —
			// on the first frame after the screen closed.)
			HermesScrubSound.tick(client, 0, CLOCK);
		} else {
			HermesScrubSound.tick(client, dir, CLOCK);
		}
		double impact = CLOCK.consumeImpact();
		if (impact > 0.0) {
			HermesScrubSound.impact(client, impact);
		}
	}

	/** Fire the deferred vanilla pick-block, once. */
	private static void firePick(Minecraft client) {
		if (client.level != null && client.player != null
				&& client instanceof com.ik4w4.hermes.mixin.MinecraftAccessor accessor) {
			accessor.hermes$pickBlockOrEntity();
		}
	}

	/**
	 * The wheel-key state machine, polled once per client tick —
	 * the same cadence and the same handler as vanilla's own key
	 * handling (and as this mod's other keys), so a deferred pick
	 * re-fires on vanilla's own timing path. This is the only
	 * place that reads the key and drives the machine (the pick
	 * hook may also SEED a press — see deferPickIfNeeded — but it
	 * never promotes or releases one).
	 *
	 * <p>Not active (a screen is open, or no world): an undecided press
	 * is spent — it can never fire afterwards — and the machine resets
	 * once the key is up, so a press that began in a menu can never
	 * leak a pick into the world.
	 */
	private static void pollWheelButton(Minecraft client, boolean active) {
		boolean down = wheelKeyDown();
		long now = System.nanoTime();
		// Press EDGES are events, not poll state: Minecraft queues one
		// click per physical press on the mapping, however long the
		// frame gap. Drain the queue every poll — while inactive the
		// clicks are discarded (a menu click must never seed later);
		// while active they are the seed signal. Polling isDown()
		// alone missed whole taps that lived and died between frames
		// — at the low frame rates of a fresh world, the first
		// presses after joining simply never registered.
		int clicks = 0;
		if (wheelKey != null) {
			while (wheelKey.consumeClick()) {
				clicks++;
			}
		}
		if (!active) {
			if (middleState == MB_PRESSED || middleState == MB_WHEEL) {
				// A wheel whose open a screen beat to the punch is just
				// as spent as an undecided press.
				middleState = MB_SPENT;
				pendingWheelOpen = false;
			}
			if (!down) {
				middleState = MB_IDLE;
				pendingWheelOpen = false;
				pressCanPick = false;
				pressOpenedWheel = false;
			}
			middlePrev = down;
			return;
		}
		if (down && middleState == MB_SPENT && !pressOpenedWheel) {
			// The screen this press met has closed again mid-hold:
			// adopt it (hold-only, never a pick) instead of leaving
			// the hold dead until release — the same adoption the
			// IDLE seed below performs for menu-born presses. But a
			// hold that already opened a wheel and had it dismissed
			// (Esc) is NOT adopted: one hold, one wheel, or Esc
			// would be undone by the wheel reopening under the
			// still-held key.
			middleState = MB_PRESSED;
			middlePressNanos = now;
			pressCanPick = false;
		}
		if (down && middleState == MB_WHEEL && activeWheel == null && !pendingWheelOpen) {
			// Promoted, but the open was discarded in the frame→tick
			// gap and no screen ever showed: demote to an adopted
			// press so the still-held key can promote again cleanly.
			// If a wheel DID show for this hold, it was dismissed —
			// the press is spent instead (see above).
			middleState = pressOpenedWheel ? MB_SPENT : MB_PRESSED;
			middlePressNanos = now;
			pressCanPick = false;
		}
		// A whole tap that lived and died between two polls owes
		// nothing here: vanilla's own key handling runs BEFORE this
		// tick handler, with the button already up, so the pick was
		// never deferred — it fired there, once. (An earlier build
		// fired it again in this spot and double-picked every fast
		// tap.) The clicks were drained above precisely so they
		// cannot seed a later press.
		boolean seededNow = false;
		if (down && middleState == MB_IDLE) {
			// Seed on SIGHT: a press that began while a screen was up
			// (the wheel's own close animation included) has no
			// rising edge left by the time the world is active. What
			// separates a fresh in-world press from an adopted one is
			// the queued click: a fresh press queued one (and vanilla
			// queued the pick click with it, which the mixin
			// deferred — the re-fire is owed); an adopted press
			// queued none and can open the wheel on a hold but can
			// never fire a pick.
			middleState = MB_PRESSED;
			middlePressNanos = now;
			pressCanPick = clicks > 0 && pickSharesMiddleButton(client);
			pressOpenedWheel = false;
			seededNow = true;
			if (!wheelKeyIsMiddleMouse()) {
				// INSTANT BINDINGS: the hold delay exists for one
				// reason only — middle mouse shares its press with
				// pick-block, and the delay is how a tap stays a
				// pick. Any other key shares its press with
				// nothing, so waiting would be pure lag: promote
				// on sight, this same poll, and the tick below
				// opens the wheel in this same tick.
				middleState = MB_WHEEL;
				pendingWheelOpen = true;
				pressOpenedWheel = true;
			}
		}
		if (down && !seededNow && middleState == MB_PRESSED
				&& (!wheelKeyIsMiddleMouse()
						|| now - middlePressNanos >= HermesConfig.get().wheelHoldDelayMs * 1_000_000L)) {
			// A genuine hold: the pick is dead for this press and the
			// tick opens the wheel. (Instant bindings reach this
			// branch only via an adopted press — one that began
			// behind a screen — and promote on the first poll too.)
			middleState = MB_WHEEL;
			pendingWheelOpen = true;
			pressOpenedWheel = true;
		}
		if (!down && middlePrev) {
			if (middleState == MB_PRESSED && pressCanPick) {
				// A tap: still MB_PRESSED at release means the press
				// never promoted to the wheel — that state IS the tap
				// verdict (a wall-clock test raced the promotion at
				// very small hold delays and could eat the pick).
				// Fire the deferred pick NOW, this tick — the same
				// vanilla method, unchanged, from the same handler
				// vanilla's own key handling runs in.
				firePick(client);
			}
			middleState = MB_IDLE;
			pendingWheelOpen = false;
			pressCanPick = false;
			pressOpenedWheel = false;
		}
		middlePrev = down;
	}
}
