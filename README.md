<div align="center">

<img src="docs/icon.png" width="96" alt="Hyper TV OS icon">

# Hyper TV OS

**A fast, cinematic, ad-free launcher for Android TV and Google TV.**

[![Latest release](https://img.shields.io/github/v/release/dineshkn-dev/hyper-tv-os?style=flat&color=5B9DFF)](https://github.com/dineshkn-dev/hyper-tv-os/releases/latest)
[![CI](https://github.com/dineshkn-dev/hyper-tv-os/actions/workflows/ci.yml/badge.svg)](https://github.com/dineshkn-dev/hyper-tv-os/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-8A94AA?style=flat)](LICENSE)
![Android TV 8.0+](https://img.shields.io/badge/Android%20TV-8.0%2B-3DDC84?style=flat&logo=android&logoColor=white)
![No ads, no analytics](https://img.shields.io/badge/ads%20%C2%B7%20analytics-none-success?style=flat)

[**Download**](https://github.com/dineshkn-dev/hyper-tv-os/releases/latest) ·
[Install guide](docs/INSTALL.md) ·
[Privacy](docs/PRIVACY.md) ·
[Build](#build-from-source) ·
[Changelog](CHANGELOG.md)

<img src="docs/media/tour.gif" width="800" alt="Moving through Home, Apps and Search with a TV remote">

</div>

**New in 2.10:** Live TV with Tamil, Telugu, Kannada and Hindi music channels, from a button in the top bar. See [Live TV](#live-tv).

**In 2.9:** built for current Android, a Wi-Fi dropdown showing your connection, and updates without a confirmation on Android 12 and newer. See the [changelog](CHANGELOG.md).

Stock TV launchers are billboards. Hyper TV OS shows your apps and unfinished shows, and nothing you didn't ask for: no sponsored rows, no account, no tracking. It is plain Java on Android framework APIs. The only third-party library is Media3, which plays Live TV, and the download is about 4 MB.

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

## Setup and updates

| First-launch setup | Update ready |
|:---:|:---:|
| ![One screen listing every permission](docs/screenshots/setup.jpg) | ![Update prompt with release notes](docs/screenshots/update-prompt.jpg) |
| **Weather location and TV settings** | **Updates and shortcuts** |
| ![Home screen settings with weather location](docs/screenshots/home-settings.jpg) | ![System settings with update options](docs/screenshots/system.jpg) |

When the TV wakes, an update is checked for, downloaded and installed with each step on screen:

<div align="center">
<img src="docs/media/update.gif" width="640" alt="Checking, downloading and installing an update after the TV wakes">
</div>

<sub>Captured on a Xiaomi TV running Android 11, with the optional install helper switched on.</sub>

## In motion

| Living weather | Eco dashboard | Optimizer |
|:---:|:---:|:---:|
| <img src="docs/media/weather.gif" width="270" alt="Weather skies changing"> | <img src="docs/media/eco.gif" width="270" alt="Rotating globe on the Eco dashboard"> | <img src="docs/media/optimizer.gif" width="270" alt="Optimizer animation"> |

Full-quality recordings are attached to the [2.1.0](https://github.com/dineshkn-dev/hyper-tv-os/releases/tag/v2.1.0) release, and the update recording to [2.5.0](https://github.com/dineshkn-dev/hyper-tv-os/releases/tag/v2.5.0).

<sub>The screenshots under Screenshots and these recordings were captured on a TCL Google TV. The city name and screen-time figures are sample data.</sub>

## Features

| | |
|---|---|
| **Cinematic Home** | Full-screen artwork follows focus, prepared ahead so it changes quickly, above your pinned apps and an optional Continue Watching row |
| **Self-updates** | New releases are downloaded and checksum-verified. A banner appears while you watch; on power-on or wake they install with progress shown |
| **Setup screen** | Every permission on one screen at first launch, also under Settings, System, Permissions |
| **Apps** | A dock of favourites over a grid of everything else; hold OK to open, move, pin, inspect or uninstall |
| **Search** | An on-demand QWERTY keyboard, plus voice search through the TV's speech service |
| **Weather** | Hourly and weekly forecast and air quality over an animated sky, shown on Home as soon as it draws; choose your town if the automatic guess is wrong |
| **TV settings** | One shortcut from the launcher's Settings to the TV's own |
| **Wi-Fi menu** | Name, signal, band, speed and addresses of the current connection, with a shortcut to the TV's Wi-Fi settings |
| **Cameras** | Live view of your home recorder, up to eight at a time or full screen, with sound from one camera, one press from the top bar |
| **Live TV** | Tamil, Telugu, Kannada and Hindi music channels from openly published lists, with favourites and a channel list over the video |
| **Eco dashboard** | Screen time by day and app, with an estimate of the electricity and CO₂ behind it |
| **Optimizer** | Closes background apps |
| **Hyper News** | An ambient news screensaver |
| **Performance monitor** | The launcher's own processor and memory use, live, with the TV's heat status |

## Install

1. Download `hyper-tv-os-<version>.apk` from the [latest release](https://github.com/dineshkn-dev/hyper-tv-os/releases/latest).
2. Turn on network debugging on the TV, then install from your computer:

```sh
adb connect <tv-ip>:5555
adb -s <tv-ip>:5555 install -r hyper-tv-os-<version>.apk
adb -s <tv-ip>:5555 shell cmd package set-home-activity dev.hyper.launcher/.HomeActivity
```

On many Google TV devices the stock launcher also has to be disabled. The [install guide](docs/INSTALL.md) covers that, **how to undo it**, sideloading without a computer, and troubleshooting.

## Updates

Hyper TV OS checks this repository's releases about every 12 hours, and when the TV starts or wakes. Only release builds update themselves. You can be reminded tomorrow, skip a version, or turn checks off.

On Android 12 and newer, Hyper updates itself without asking. On older versions Android asks you to confirm each install; to skip that, switch on **Hyper updates** under the TV's *Device Preferences → Accessibility* (menu names vary). This optional accessibility service listens only to Android's package installer and presses Install only just after Hyper has started its own update.

With it on, the TV also lands on Hyper's Home when it wakes, whatever was showing before. Switch that off under **Settings, Home screen, Open Home**. Without the helper, Android doesn't reliably let an app do this.

## Cameras

Press the camera button in the top bar. The first time, it asks for your recorder's address, a view-only username and its password; after that it opens the live view directly. The grid uses each camera's light sub stream and full screen uses its main stream; a camera whose main stream fails falls back to its sub stream. **Main streams in the grid** under **Settings, System, Cameras** is sharper but heavy on the TV and the recorder. In the live view, OK shows one camera full screen, holding OK on a camera turns its sound on or off (one camera at a time), and the **Settings** button at the top right, or the Menu key, opens setup. **Settings, System, Cameras** can hide the button or edit and remove the recorder. While the live view is open, the app keeps the screen on and holds off the screensaver, and a frozen picture reconnects by itself. A sleep timer or automatic power-off set in the TV's own settings can still switch it off. There is no PIN, so anyone using the TV can open the cameras.

On the recorder:

- Enable RTSP (usually port 554) with digest authentication.
- Create a user that is only allowed to watch live video.
- Set the video streams, at least the sub stream, to H.264 and turn off Smart Codec / H.264+.
- For a quick start, set the I-frame interval to one or two seconds.

- Works with recorders that offer RTSP with digest sign-in at CP Plus / Dahua or Hikvision-style addresses, in H.264 (H.265 is passed to the TV's decoder but is untested). Sound plays for G.711 and AAC streams; each stream needs audio switched on at the recorder.
- Only addresses on your own network, or a private VPN, are accepted. Video is not encrypted in transit, so don't forward the recorder's ports on your router.
- Live view works with a real CP Plus recorder; most testing used the stand-in in [`scripts/fake_dvr.py`](scripts/fake_dvr.py). Main streams in the grid, long unattended viewing and H.265 are not yet verified.

## Live TV

Press the TV button in the top bar. It opens on the last channel you watched.

| Button | What it does |
|---|---|
| Up, Down, CH+ and CH- | Change channel |
| OK | Open the channel list, or try again when a channel is not available |
| Hold OK | Add or remove a favourite, in the list or while watching |
| Left, Right (in the list) | Switch between Favourites, Tamil, Telugu, Kannada and Hindi Music |
| Number keys | Jump to a channel |
| Back | Close the list, then leave Live TV |

The channels are streams run by third parties, found in public lists and bundled with the app. They can stop working or change at any time, and this project does not control them. Some of them are only offered over plain http, which is not encrypted.

## Compatibility and known limits

- Android TV / Google TV on Android 8.0 or newer. Tested on two devices: a TCL Google TV running Android 14 and a Xiaomi TV running Android 11. Reports from other TVs are very welcome.
- Updating without a confirmation has been verified on the TCL Google TV (Android 14), and with the helper on the Xiaomi TV (Android 11) after waking from standby. On the TCL with the helper off, Home did not reopen after the update: the TV blocked the app's restart and showed the app behind it.
- Voice search transcription has had little real-world testing.
- The app is meant to be sideloaded and is not published on Google Play. Camera access on Android 17 has not been tested on a device.
- Live TV streams are run by third parties. Some do not play, a few have sound without picture, and most have not been watched on a TV.
- Eco figures are estimates built from assumptions you can read in the app, not meter readings. Prices are shown in rupees.

## Privacy

No telemetry, crash reporting, analytics, ads or sign-in. The network is used for update checks (GitHub), weather ([ipwho.is](https://ipwho.is) for an approximate location, then [Open-Meteo](https://open-meteo.com)), the news screensaver, artwork supplied by your apps, Live TV streams and channel logos from third-party hosts, your camera recorder on your own network or VPN, and your TV's speech service. Every permission is explained in [PRIVACY.md](docs/PRIVACY.md).

## Build from source

Needs JDK 25 and the Android SDK (platform 37.2).

```sh
cd hyper-tv-os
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
