<div align="center">

<img src="docs/icon.png" width="96" alt="Hyper Home TV icon">

# Hyper Home TV

**A fast, cinematic, privacy-minded launcher for Android TV.**

<p>
  <a href="../../releases/latest"><img src="https://img.shields.io/github/v/release/dineshkn-dev/hyper-home-tv?label=release&style=flat&color=5B9DFF" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-8A94AA?style=flat" alt="MIT license"></a>
  <img src="https://img.shields.io/badge/platform-Android%20TV%208.0%2B-3DDC84?style=flat&logo=android&logoColor=white" alt="Android TV 8.0+">
  <img src="https://img.shields.io/badge/ads-none-success?style=flat" alt="No ads">
  <img src="https://img.shields.io/badge/tracking-none-success?style=flat" alt="No tracking">
</p>

<p>
  <a href="#features">Features</a> ·
  <a href="#install-on-your-tv">Install</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#build-from-source">Build</a>
</p>

</div>

---

Stock TV launchers are billboards: ads, sponsored rows and recommendations you never asked for. Hyper Home TV is the opposite. The thing you're focused on fills the screen, your apps and unfinished shows sit underneath, and everything is driven by the remote.

No account. No ads. No tracking. No analytics.

## Features

- **Cinematic Home**: full-screen artwork follows focus, with Continue Watching (optional) and your pinned apps
- **Home, Apps and Search as tabs**: they switch in place under a frosted top bar
- **App library**: a dock of favourites above a grid of everything else, with optional labels
- **Search**: an on-demand QWERTY keyboard, plus voice search through the TV's speech service
- **App options**: hold OK to open, move, pin, inspect or uninstall
- **Wi-Fi menu**: see nearby networks and switch between them from the top bar
- **At a glance**: weather and air quality, and a calendar, as dropdowns
- **Memory optimizer**: closes background apps, with a full-screen animation
- **Hyper News**: an ambient news screensaver
- **Settings**: only the launcher's own preferences, in a two-pane layout
- **Performance monitor**: the launcher's processor and memory use, live, with the TV's heat status

## Install on your TV

**1. Download** the signed APK from the [latest release](../../releases/latest).

**2. Enable** unknown sources on the TV: `Settings → Security → Install unknown apps`.

**3. Install** — either sideload via a file manager, or over ADB:

```sh
adb connect <tv-ip>:5555
adb -s <tv-ip>:5555 install hyper-launcher.apk
```

**4. Make it home** — system `Settings → Apps → Default apps → Home app`, or:

```sh
adb -s <tv-ip>:5555 shell cmd package set-home-activity dev.hyper.launcher/.HomeActivity
```

**Rollback** — re-enable your stock launcher any time (TCL/Google TV example):

```sh
adb -s <tv-ip>:5555 shell pm enable com.google.android.apps.tv.launcherx
adb -s <tv-ip>:5555 shell cmd package set-home-activity com.google.android.apps.tv.launcherx
```

> Requires Android TV / Google TV, Android 8.0+ (minSdk 26). Tested on a TCL Google TV (Realtek).

## Privacy

No telemetry, crash reporting, analytics SDKs, ads or sign-in. The app uses the network for:

| Feature | What is contacted |
|---|---|
| Weather (can be turned off) | [ipwho.is](https://ipwho.is) for an approximate location, then [Open-Meteo](https://open-meteo.com) |
| Hyper News screensaver | RSS feeds and images from the news publishers |
| Continue Watching artwork | Whatever image address the source app provides |
| Voice search | Handled by the TV's speech service, which may recognize on the device or online |

| Permission | Why it's needed |
|---|---|
| `INTERNET` | The network features above |
| `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` | Network status and details |
| `ACCESS_FINE_LOCATION` | Required by Android to read Wi-Fi names |
| `CHANGE_WIFI_STATE` | Joining a network from the Wi-Fi menu |
| `RECORD_AUDIO` | Voice search, asked the first time you use the microphone |
| `READ_TV_LISTINGS` | The Continue Watching row |
| `WRITE_SETTINGS` | Changing the screensaver start delay |
| `REQUEST_DELETE_PACKAGES` | Uninstall from the app menu |
| `KILL_BACKGROUND_PROCESSES` / `QUERY_ALL_PACKAGES` | The memory optimizer |

## Build from source

The app deliberately targets Android 9 (API 28), which is what allows it to switch Wi-Fi directly. It is meant to be sideloaded.

```sh
cd hyper-launcher
gradle assembleTv         # optimized, debug-signed → app/build/outputs/apk/tv/
```

Use this variant on a TV: `assembleDebug` builds run noticeably slower. For a signed release, put a `keystore.properties` next to `settings.gradle`:

```properties
storeFile=hyper-release.keystore
storePassword=…
keyAlias=hyper
keyPassword=…
```

then `gradle assembleRelease`. Pure Java and framework APIs, with no third-party dependencies.

## Companion tool: `web/`

An ADB dashboard (one `python3` file, no dependencies) that lists the packages on the TV, tagged remove / optional / critical, with device info and live focus. It can also disable, enable, uninstall and restore packages. It does not check where those requests come from, so run it only while you need it.

```sh
python3 web/server.py <tv-ip>:5555   # → http://localhost:8787
```

## Contributing

Issues and PRs welcome. The codebase is intentionally simple — plain Java views, no frameworks — so keep dependencies at zero unless there's a very good reason.

## License

[MIT](LICENSE) © Dinesh K N
