<div align="center">

<img src="docs/logo.png" width="96" alt="BusView logo" />

# BusView

**The independent, map-first alternative to the official Infobus app and the infobus.kz website — live buses for Kazakhstan, Russia and Ukraine, with honest arrivals at *your* stop.**

[![Latest release](https://img.shields.io/github/v/release/amblesoul/BusView?label=Download&style=flat-square)](https://github.com/amblesoul/BusView/releases/latest)
![Android 5.0+](https://img.shields.io/badge/Android-5.0%2B-3DDC84?style=flat-square)
![~700 KB](https://img.shields.io/badge/size-~400%20KB-0D1B2A?style=flat-square)
![No ads · no account](https://img.shields.io/badge/no%20ads%20·%20no%20account-5F7A63?style=flat-square)

[⬇ **Download the APK**](https://github.com/amblesoul/BusView/releases/latest) · [Website](https://amblesoul.github.io/BusView/) · [Report a bug](https://github.com/amblesoul/BusView/issues/new/choose)

</div>

<img src="docs/home.png" width="270" alt="Home: live buses on the map, favorites in the sheet" /> <img src="docs/arcade.png" width="270" alt="Arcade hub with eleven mini games" /> <img src="docs/game-sudoku.png" width="270" alt="Sudoku in the arcade" />

---

## BusView is an alternative to Infobus

BusView is an **independent, unofficial alternative** to the official *Infobus* Android app and the [infobus.kz](https://infobus.kz) website. It uses the same public live-data feed, rebuilt as a map-first app: the bus you care about first, arrivals you can trust, nothing you didn't ask for. It is not affiliated with KazInterSoft, the operator of Infobus.

### Where it works

BusView shows buses for every city the Infobus feed covers:

| Country | Cities |
|---|---|
| 🇰🇿 Kazakhstan | 13 cities — Astana, Kokshetau, Aktobe, Kostanay, Semey, Taldykorgan, Petropavl, Ridder, Shchuchinsk, Kulsary, Ayagoz, Abay region, Yeskeldy district |
| 🇷🇺 Russia | Apatity-Kirovsk |
| 🇺🇦 Ukraine | Kremenchuk |

Pick your country and city at the top of the home screen. More cities appear automatically as the feed adds them.

## Why BusView exists

I'm a student in Kokshetau and I take the bus every day. The official app works, but it felt old and never showed me the things I actually needed — *is that bus coming toward me or has it already passed my stop?* — in a way I could read at a glance. So I built BusView for myself and my friends: the map first, the bus you care about one tap away, honest answers about arrivals, and nothing you didn't ask for.

## What it does

- **Map first.** Pick routes from the list and their live buses appear at once, drawn as top-down buses facing their direction of travel. Pan, pinch and fling; streets keep rendering down to house numbers.
- **Honest arrivals.** Every live bus is *arriving*, *passed* or *looks offline* relative to the stop nearest to **you** — read from the bus's GPS heading and the server's own direction flag, never from a guess. Your position is always on the map with a dashed walking line to your stop.
- **Favorites, with control.** ★ marks a route as a favorite; **On map** decides whether its buses show; ✕ Clear removes everything at once.
- **Tap any stop** for the routes serving it, the next arrivals and the buses near it right now.
- **Trip planner.** Pick two stops; BusView finds the bus, or suggests nearby alternatives when there is no direct one.
- **Know the crowd.** Passenger fill as a percentage with a face emoji, speed, and an off-route warning when a bus seems to have left its line.
- **Stop names in English.** English mode transliterates Cyrillic stop names; Русский and Қазақша keep the originals.
- **Light, dark or system theme**, Material You colors on Android 12+, and a small arcade (tap the logo 7 times): Snake, 2048, Flappy, Minesweeper, Sudoku, Tic-Tac-Toe, Pairs, Dots & Boxes, Bricks and an endless driving game — each with Easy, Medium and Hard.
- **Updates in one tap.** When a new version is out the app downloads it itself and hands over to Android's installer. Crash reports reach the developer automatically; bug reports and feature requests land as GitHub issues with your phone's details already filled in.
- **~700 KB total.** No frameworks, no native code, no ad SDKs — small enough to download over mobile data without thinking about it. Compare with the official app at ~16 MB.

## How to use it

1. **Install** the APK (Android asks once to allow installs from your browser or file manager). Open it — your city is detected, here Kokshetau.
2. **Choose routes.** Tap **All Buses**, then a route to put its buses on the map (tap again to take it off). Tap **★** to keep it under **Favorites**.
3. **Read the map.** Buses show their route number; the blue dot is you; the dashed line points to the stop nearest you.
4. **Tap a bus** to see where it is, how full it is, whether it's coming to your stop and how many stops away it is. **View all stops** opens the full stop list with live arrivals at the stop nearest you.
5. **Pull the bottom card**: drag down to shrink it to half, then to just its handle; drag up to bring it back. The card's eye button hides a route from the map without removing it from your favorites.
6. **Trip** plans a ride between two stops; **Settings ⚙** (top right) has appearance, language, updates and feedback; **ⓘ** tells you who made this.

## Who made it

**Azaan** — a medical student 🩺 doing an internship at [Shokan Ualikhanov Kokshetau University](https://shokan.edu.kz/en/), Kazakhstan. Built for friends & fellow students.

<div align="center"><img src="docs/about.png" width="270" alt="About screen" /></div>

<img src="docs/amblesoul-favicon.png" width="18" style="border-radius:4px;vertical-align:middle"> **[amblesoul.com](https://amblesoul.com/)** · [YouTube](https://youtube.com/@amblesoul) · [Instagram](https://www.instagram.com/amble.soul) · [LinkedIn](https://www.linkedin.com/in/dr-azaan/)

## How it's built

BusView has **no libraries and no frameworks** — plain Java against the Android platform (minSdk 21, targetSdk 35), built with `javac`, `d8` and `aapt2` on a phone. That is why it is ~700 KB and runs on any Android 5.0+ device, on any chipset (Snapdragon, MediaTek, Exynos, Unisoc…): the bytecode is architecture-independent and there is nothing native.

| Piece | What it is |
|---|---|
| UI | Hand-built Material 3 widgets (cards, chips, bottom sheet with four snap states, custom swipe pager) — no AndroidX, no Compose |
| Fonts | DM Serif Display (titles) and Poppins (UI), bundled with the app under the SIL Open Font License |
| Map | A custom slippy-map view (Web Mercator, pinch/fling/double-tap, animated bus markers) over Esri Light/Dark Gray canvas tiles with OpenStreetMap as a fallback |
| Live data | The public infobus.kz JSON API (routes, stops, GPS positions every 5 s, per-stop arrival predictions) |
| Reports & updates | A Cloudflare Worker (free plan) files bug reports and crashes as GitHub issues, and a static GitHub Pages site serves the update manifest |
| Release pipeline | `scripts/build-apk.sh` and `scripts/release.sh` build, sign and publish straight from the phone |

The source code is kept in a private repository; this page is the official download and feedback hub.

## Compatibility

Android 5.0 (Lollipop) and newer — any manufacturer, any chipset (Snapdragon, MediaTek, Exynos, Unisoc…), with or without Google services. **Live bus data needs the internet**; the arcade games work offline, and map tiles you've already visited stay cached.

## Privacy

Your position never leaves your phone. Bus positions come from the operator; reports and crash reports send only what you type plus the phone model, Android version and app version, so bugs can be fixed without a back-and-forth. See [Settings ▸ About](https://amblesoul.github.io/BusView/) for the full list.

## Credits

- **Live data**: [Infobus](https://infobus.kz) by KazInterSoft — bus positions, routes, stops and arrival predictions.
- **Map tiles**: © Esri (Light/Dark Gray Canvas) and © OpenStreetMap contributors.
- **Fonts**: DM Serif Display and Poppins, SIL Open Font License 1.1.
- **Built with** the Android SDK and Cloudflare Workers; icons are Material Symbols.
- **Built on a phone**: designed, coded, tested and published entirely on Android Harness (an agentic coding environment that ships Android apps from the device), together with GLM (Z.ai) — GLM 5.3 Flash and GLM 5.4.

BusView is an independent client and is not affiliated with KazInterSoft.

## Report a bug or suggest a feature

In the app: **Settings ⚙ ▸ Report a bug / Suggest a feature** — the report lands in [Issues](https://github.com/amblesoul/BusView/issues) with your phone's details attached. Crashes file themselves on the next launch. You can also open an issue here directly.
