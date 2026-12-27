<p align="center">
  <img src="docs/banner.png" alt="Hermes — changes the time of day on your screen only" width="100%">
</p>

<h1 align="center">Hermes — Time Control for Minecraft</h1>

<p align="center">
  <strong>Your sky, in your hand.</strong><br>
  Scrub the time of day, pick Sunrise, Noon, Sunset or Midnight from a wheel, and freeze the moment.<br>
  Hermes changes your screen only. The server keeps real time, and nobody else sees your sky.
</p>

<p align="center">
  <a href="https://www.curseforge.com/minecraft/mc-mods/hermes-time"><img align="absmiddle" src="https://badgen.net/badge/CurseForge/Hermes%200.2.0/F16436?icon=curseforge" alt="CurseForge"></a>
  <a href="https://github.com/iK4w4/Hermes/releases"><img align="absmiddle" src="https://badgen.net/badge/GitHub/Releases/181717?icon=github" alt="GitHub Releases"></a>
  <img align="absmiddle" src="https://badgen.net/badge/Minecraft/26.3%20%C2%B7%20Fabric/333" alt="Minecraft 26.3 Fabric">
  <img align="absmiddle" src="https://badgen.net/badge/Java/25/007ec6" alt="Java 25">
  <img align="absmiddle" src="https://badgen.net/badge/jar%20size/115%20KB/22c55e" alt="Jar size">
  <img align="absmiddle" src="https://badgen.net/badge/license/CC0%201.0/333" alt="CC0 1.0">
</p>

<p align="center">
  <a href="https://t.me/AskKawaBot"><img align="absmiddle" src="https://badgen.net/badge/Support/%40AskKawaBot/26A5E4?icon=telegram" alt="Support"></a>
  <a href="https://www.youtube.com/@iK4w4"><img align="absmiddle" src="https://badgen.net/badge/YouTube/%40iK4w4/FF0000?icon=youtube" alt="YouTube"></a>
  <a href="https://github.com/iK4w4"><img align="absmiddle" src="https://badgen.net/badge/GitHub/%40iK4w4/181717?icon=github" alt="GitHub"></a>
</p>

> [!NOTE]
> Hermes is a Fabric mod. It sends nothing to the server, changes nothing in the world, and works in singleplayer and on servers. The server does not need the mod.

## Get Hermes

| Place | Version | Status |
| --- | --- | --- |
| [CurseForge](https://www.curseforge.com/minecraft/mc-mods/hermes-time) | **0.2.0** | Live |
| [GitHub Releases](https://github.com/iK4w4/Hermes/releases/tag/0.2.0) | **0.2.0** | Live |
| Modrinth | — | In review |

Put the jar in your `mods` folder. You also need Fabric API.

## Features

| | |
| --- | --- |
| **Sky wheel** | Hold middle mouse, pick Sunrise, Noon, Sunset or Midnight, let go and the sky glides there and lands exact |
| **Scrub time** | Hold the up or down arrow and time runs. The longer you hold, the faster it goes, and it settles when you let go instead of snapping |
| **Freeze** | Any time you set can be frozen. It stays put until you unfreeze it or resync |
| **Real Sky** | One button under the wheel hands the sky back to the server |
| **Clock** | A small clock by the crosshair shows the time you are looking at while you change it, then fades away |
| **Pick block** | A quick middle click still picks blocks. Tap is pick, hold is wheel |
| **Safe middle** | Let go in the middle of the wheel and nothing changes, so opening it by accident costs nothing |
| **Settings** | Type `/hermes`. Speeds, wheel size, sounds and the clock, and every setting explains itself on hover |
| **Screen only** | No packets and no world changes. The server does not need the mod |

## Keys

| Key | What it does |
| --- | --- |
| Up arrow, hold | Time forward |
| Down arrow, hold | Time backward |
| Middle mouse, hold | Open the wheel |
| Freeze and Resync | Unbound. Set them in Controls if you want them |

All keys live in Controls, under HERMES. Bind the wheel to a keyboard key and it opens the moment you press it. `/hermes freeze` and `/hermes resync` work too.

## Install

| Need | Version |
| --- | --- |
| Minecraft | 26.3 |
| Java | 25 |
| Fabric Loader | 0.20.1 or newer |
| Fabric API | Required |
| ModMenu | Optional, adds a settings button |

Put the jar in the mods folder. That is the whole install. OpenGL and Vulkan both work. Sodium is fine.

## Versions

| Hermes | Minecraft | Loader | Notes |
| --- | --- | --- | --- |
| **0.2.0** | 26.3 | Fabric | Current, on CurseForge and GitHub |

See [CHANGELOG.md](CHANGELOG.md) for what changed.

## Honest limits

Use one visual time mod at a time. Two of them will both try to move your sky and they will fight.

Some shader packs read the server clock for their own day and night effects. Those effects stay on server time. Your sky still follows Hermes.

Distant Horizons and Voxy light their far terrain from the real clock, so at dawn and dusk the distance can look a step behind your sky. Bobby follows Hermes.

## Build from source

You need JDK 25.

```bash
./gradlew build
```

The jar lands in `build/libs/`.

## Support

Questions or bugs: [@AskKawaBot on Telegram](https://t.me/AskKawaBot), or open an issue here.

## Credits

Created by **iK4w4** — [GitHub](https://github.com/iK4w4) · [YouTube](https://www.youtube.com/@iK4w4) · [Telegram](https://t.me/AskKawaBot)

## License

CC0 1.0 — see [LICENSE](LICENSE). Do what you want with it.
