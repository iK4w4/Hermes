# Changelog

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
