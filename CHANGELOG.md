# Changelog

## What's different since 0.1.0

### Added

- `/hermes freeze` and `/hermes resync` commands, so the two actions whose keys ship unbound are reachable without visiting Controls first.
- A plain-Java self-test suite (`src/test/java`) covering the clock arithmetic, the config parser, the wheel layout, the segment selection and the clock's ownership rules.

### Changed

- The clock arithmetic, the wheel geometry and the config parser now live in their own pure classes (`HermesClockMath`, `HermesWheelGeometry`, `HermesConfigParser`) with no Minecraft or file dependencies, so they can be unit tested and cannot drift apart from the drawing.
- The wheel's segment angles are one table shared by the drawing and the hit test, so a drawn segment and a selectable segment can no longer disagree.
- The HUD and the wheel share one minute-key calculation with `formatTime`, so the cached clock text flips on the same tick the displayed minute does.
- The settings screen shrinks its two columns and its tabs to fit a narrow window instead of overflowing at a high GUI scale.
- The README's icon reference now points at the icon that actually ships.

### Fixed

- The config parser truncated a nested object or array value at its first comma and left the brace-depth counter one short, so every top-level setting after a nested value was read at the wrong depth and silently ignored; nested values are now consumed whole, string- and escape-aware.
- A scrub held through a screen change (the wheel, the settings screen, a disconnect) read as released because `Gui.setScreen` calls `KeyMapping.releaseAll()`; the scrub keys now read the physical key state, the same way the wheel key already did.
- A scrub in flight when the world changed left the scrub direction set, so the next frame read the drop to zero as a real release and froze the new world's sky at real time.
- Pressing `)` cancelled the sky wheel: the Esc check compared the GLFW keycode against the SDL scancode, and 41 is the ASCII code for `)`.
- Dragging a settings slider applied its change twice, because the slider overrode `setValue` on top of the base class's own `applyValue` call.
- The HUD clock used a locale-sensitive number format, so a locale with its own digits could render glyphs the game font cannot draw.

## 0.1.0 — first release

**Hermes** — your sky, in your hand. A client-only time lens for
Minecraft 26.3 (Fabric): it changes the time of day *on your screen
only*. The server, other players, mob spawning, redstone and every
gameplay clock keep the real time; only what you see changes.

- **Sky wheel** — hold the wheel key (default: middle mouse,
  rebindable) and a radial wheel appears around your crosshair:
  Sunrise, Noon, Sunset and Midnight on the sun's path, plus a
  **Real Sky** pill that hands the sky back. The centre is a dead
  zone — opening the wheel can never change the sky. The wheel reads
  the DIRECTION you push the mouse from the centre — push right
  for Sunset, however far you go. Release to confirm; release in
  the centre, or press Esc, to cancel without changing anything.
- **Time scrubbing** — hold ↑ / ↓ to race the sun and moon across
  the sky, with a smooth spool-up, a one-sided spring settle when
  you let go, and a soft landing sound with a small screen kick on
  hard stops.
- **Freeze** — a set time stays put (on by default): the frozen
  moment is re-pinned against the real clock every frame, so the
  sky holds still while the world plays on. Toggle it with the
  Freeze Time key or in Settings.
- **Clock HUD** — a small HH:MM readout with pause bars while
  frozen. It shows while you interact, lingers a few seconds,
  then fades away.
- **Sounds** — subtle UI ticks, confirms and scrub wind, all
  mutable and adjustable in Settings.
- **Settings** — `/hermes`, the Mod Menu entry, or the Open
  Settings key: four tabs (Scrub, Wheel, Look, Sound) covering
  speeds, sizes, freeze, the clock HUD and volumes.
  Middle-click pick-block still works: a quick tap picks, a hold
  opens the wheel.

**Client-side only, by construction.** Hermes sends nothing,
changes nothing on the server, and registers no network channels;
the clock item and F3 keep showing the real time.
