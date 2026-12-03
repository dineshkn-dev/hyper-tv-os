<div align="center">

<img src="docs/icon.png" width="96" alt="Hyper Home TV icon">

# Hyper Home TV

**A fast, cinematic, ad-free launcher for Android TV and Google TV.**

[![Latest release](https://img.shields.io/github/v/release/dineshkn-dev/hyper-home-tv?style=flat&color=5B9DFF)](https://github.com/dineshkn-dev/hyper-home-tv/releases/latest)
[![CI](https://github.com/dineshkn-dev/hyper-home-tv/actions/workflows/ci.yml/badge.svg)](https://github.com/dineshkn-dev/hyper-home-tv/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-8A94AA?style=flat)](LICENSE)
![Android TV 8.0+](https://img.shields.io/badge/Android%20TV-8.0%2B-3DDC84?style=flat&logo=android&logoColor=white)
![No ads, no analytics](https://img.shields.io/badge/ads%20%C2%B7%20analytics-none-success?style=flat)

[**Download**](https://github.com/dineshkn-dev/hyper-home-tv/releases/latest) ·
[Install guide](docs/INSTALL.md) ·
[Privacy](docs/PRIVACY.md) ·
[Build](#build-from-source) ·
[Changelog](CHANGELOG.md)

<img src="docs/media/tour.gif" width="800" alt="Moving through Home, Apps and Search with a TV remote">

</div>

Stock TV launchers are billboards. Hyper Home TV shows your apps and unfinished shows, and nothing you didn't ask for: no sponsored rows, no account, no tracking. It is plain Java on Android framework APIs, with **no third-party libraries**, and the download is under 1 MB.

## Screenshots

| Home | Apps |
|:---:|:---:|
| ![Home](docs/screenshots/home.jpg) | ![App library with a dock of favourites](docs/screenshots/apps.jpg) |
| **Search** | **Weather** |
| ![Search with the on-screen keyboard](docs/screenshots/search.jpg) | ![Full-screen weather](docs/screenshots/weather.jpg) |
| **Eco dashboard** | **Memory optimizer** |
| ![Eco dashboard](docs/screenshots/eco.jpg) | ![Memory optimizer](docs/screenshots/optimizer.jpg) |
| **Settings** | **Performance monitor** |
| ![Settings](docs/screenshots/settings.jpg) | ![Live performance monitor](docs/screenshots/performance.jpg) |
| **App menu** | **Calendar** |
| ![App options](docs/screenshots/app-menu.jpg) | ![Calendar dropdown](docs/screenshots/calendar.jpg) |

## In motion

| Living weather | Eco dashboard | Optimizer |
|:---:|:---:|:---:|
| <img src="docs/media/weather.gif" width="270" alt="Weather skies changing"> | <img src="docs/media/eco.gif" width="270" alt="Rotating globe on the Eco dashboard"> | <img src="docs/media/optimizer.gif" width="270" alt="Optimizer animation"> |

Full-quality recordings are attached to the [latest release](https://github.com/dineshkn-dev/hyper-home-tv/releases/latest).

<sub>Captured on a TCL Google TV. The city name and screen-time figures are sample data.</sub>

## Features

| | |
|---|---|
| **Cinematic Home** | Full-screen artwork follows focus, above your pinned apps and an optional Continue Watching row |
| **Apps** | A dock of favourites over a grid of everything else; hold OK to open, move, pin, inspect or uninstall |
| **Search** | An on-demand QWERTY keyboard, plus voice search through the TV's speech service |
| **Weather** | Hourly and weekly forecast and air quality over an animated sky |
| **Wi-Fi menu** | See nearby networks and switch between them from the top bar |
| **Eco dashboard** | Screen time by day and app, with an estimate of the electricity and CO₂ behind it |
| **Optimizer** | Closes background apps |
| **Hyper News** | An ambient news screensaver |
| **Performance monitor** | The launcher's own processor and memory use, live, with the TV's heat status |

## Install

1. Download `hyper-home-tv-<version>.apk` from the [latest release](https://github.com/dineshkn-dev/hyper-home-tv/releases/latest).
2. Turn on network debugging on the TV, then install from your computer:

```sh
adb connect <tv-ip>:5555
adb -s <tv-ip>:5555 install -r hyper-home-tv-<version>.apk
adb -s <tv-ip>:5555 shell cmd package set-home-activity dev.hyper.launcher/.HomeActivity
```

On many Google TV devices the stock launcher also has to be disabled. The [install guide](docs/INSTALL.md) covers that, **how to undo it**, sideloading without a computer, and troubleshooting.

## Compatibility and known limits

- Android TV / Google TV on Android 8.0 or newer. Developed and tested on one device: a TCL Google TV running Android 14. Reports from other TVs are very welcome.
- Switching Wi-Fi networks and recovering from a wrong password have had little real-world testing, as has voice search transcription.
- The app targets API 28 on purpose, because newer targets are not allowed to switch Wi-Fi. It is meant to be sideloaded and is not suitable for Google Play.
- Eco figures are estimates built from assumptions you can read in the app, not meter readings. Prices are shown in rupees.

## Privacy

No telemetry, crash reporting, analytics, ads or sign-in. The network is used for weather ([ipwho.is](https://ipwho.is) for an approximate location, then [Open-Meteo](https://open-meteo.com)), the news screensaver, artwork supplied by your apps, and your TV's speech service. Every permission is explained in [PRIVACY.md](docs/PRIVACY.md).

## Build from source

Needs JDK 17 and the Android SDK (platform 34).

```sh
cd hyper-launcher
./gradlew assembleTv      # optimized, debug-signed: app/build/outputs/apk/tv/
```

Use the `tv` variant on a television; `assembleDebug` runs noticeably slower. See [ARCHITECTURE.md](docs/ARCHITECTURE.md) for the code layout and [RELEASING.md](docs/RELEASING.md) for signed releases.

## Companion tool

[`web/`](web) is a one-file Python dashboard that lists the packages on your TV over ADB, tags them remove / optional / critical, and can disable, enable, uninstall or restore them. It listens on your computer only.

```sh
python3 web/server.py <tv-ip>:5555     # then open http://localhost:8787
```

Disabling system packages can break a TV. Read each note first.

## Contributing

Bug reports, device reports and pull requests are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md). Security issues go through [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE) © Dinesh K N

<sub>An independent project, not affiliated with or endorsed by Google, TCL, Apple or any app maker. App names and icons shown in screenshots belong to their owners.</sub>
