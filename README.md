<p align="center">
  <img src="src/main/resources/assets/hermes/icon.png" width="120" alt="Hermes icon">
</p>

<h1 align="center">Hermes</h1>

<p align="center">
  Your sky, in your hand.<br>
  Change the time of day on your screen only.<br>
  The server keeps real time, and nobody else sees your sky.
</p>

<p align="center">
  <a href="https://github.com/iK4w4/Hermes/releases"><img src="https://img.shields.io/github/v/release/iK4w4/Hermes" alt="Release"></a>
  <img src="https://img.shields.io/badge/platform-Minecraft_26.3_·_Fabric-333" alt="Platform">
  <img src="https://img.shields.io/badge/built_with-Java_25_·_Fabric-007ec6" alt="Built with">
  <img src="https://img.shields.io/badge/download_size-~0.1_MB-brightgreen" alt="Download size">
  <img src="https://img.shields.io/badge/license-CC0_1.0-333" alt="License">
</p>

<p align="center">
  <a href="https://www.youtube.com/@iK4w4"><img src="https://img.shields.io/badge/YouTube-@iK4w4-FF0000?logo=youtube&logoColor=white" alt="YouTube"></a>
  <a href="https://t.me/iK4w4"><img src="https://img.shields.io/badge/Telegram-@iK4w4-26A5E4?logo=telegram&logoColor=white" alt="Telegram"></a>
  <a href="https://t.me/AskKawaBot"><img src="https://img.shields.io/badge/Telegram_Bot-@AskKawaBot-26A5E4?logo=telegram&logoColor=white" alt="Telegram Bot"></a>
</p>

## Download

Get the jar from [Modrinth](https://modrinth.com/user/iK4w4) or from the
[Releases](https://github.com/iK4w4/Hermes/releases) page, and put it in
your mods folder. You also need Fabric API.

I made this because I like how the game looks at sunset and I do not
like waiting for it.

## Features

| | |
|---|---|
| **Sky wheel** | Hold middle mouse, pick Sunrise, Noon, Sunset or Midnight, let go and the sky glides there and lands exact |
| **Scrub time** | Hold the up or down arrow and time runs. The longer you hold, the faster it goes, and it settles when you let go instead of snapping |
| **Freeze** | Any time you set can be frozen. It stays put until you unfreeze it or resync |
| **Real Sky** | One button under the wheel hands the sky back to the server |
| **Clock** | A small clock by the crosshair shows the time you are looking at while you change it, then fades away |
| **Pick block** | A quick middle click still picks blocks. Tap is pick, hold is wheel |
| **Safe middle** | Let go in the middle of the wheel and nothing changes, so opening it by accident costs nothing |
| **Settings** | Type /hermes. Speeds, wheel size, sounds and the clock, and every setting explains itself on hover |
| **Client only** | No packets and no world changes. The server does not need the mod and cannot see it |

## Keys

| Key | What it does |
| --- | --- |
| Up arrow, hold | Time forward |
| Down arrow, hold | Time backward |
| Middle mouse, hold | Open the wheel |
| Freeze and Resync | Unbound. Set them in Controls if you want them |

All keys live in Controls, under HERMES. Bind the wheel to a keyboard
key and it opens the moment you press it.

## Install

You need Minecraft 26.3, Java 25, Fabric Loader 0.20.1 or newer, and
Fabric API. Put the jar in the mods folder. That is the whole install.

Works in singleplayer and on servers. OpenGL and Vulkan both work.
Sodium is fine. ModMenu is optional and adds a settings button.

## Honest limits

Use one visual time mod at a time. Two of them will both try to move
your sky and they will fight.

Some shader packs read the server clock for their own day and night
effects. Those effects stay on server time. Your sky still follows
Hermes.

Distant Horizons and Voxy light their far terrain from the real clock,
so at dawn and dusk the distance can look a step behind your sky.
Bobby follows Hermes.

## Build from source

You need JDK 25.

```bash
./gradlew build
```

The jar lands in `build/libs/`.

## Credits

Created by **iK4w4** —
[GitHub](https://github.com/iK4w4) ·
[YouTube](https://www.youtube.com/@iK4w4) ·
Telegram [@AskKawaBot](https://t.me/AskKawaBot)

## License

CC0 1.0 — see [LICENSE](LICENSE). Do what you want with it.
