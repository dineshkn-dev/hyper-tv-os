# Architecture

Java and Android framework APIs, plus Media3 for Live TV playback. Views are built in code. All paths are under `hyper-tv-os/app/src/main/java/dev/hyper/launcher/`.

| Area | Main classes |
|---|---|
| Home screen, tabs and D-pad routing | `HomeActivity`, `HomeTopBar`, `HomeRow`, `HeroPanel`, `Backdrop`, `Tab` |
| Apps | `AppsTab`, `AppDock`, `AppCatalog`, `PinnedApps`, `AppActions`, `AppMover` |
| Search | `SearchTab`, `SearchKeyboard`, `VoiceInput` |
| Wi-Fi | `WifiPanel` |
| Weather | `weather/`: repository, forecast model, `SkyView`, `ForecastStrip` |
| Eco dashboard | `eco/`: `UsageRepository`, `Carbon` (every assumption and its source), views |
| Settings and performance | `LauncherSettingsActivity`, `PerformancePage`, `PerformanceSampler` |
| Self-update and first-launch setup | `update/`, `SetupActivity` |
| Cameras | `cameras/`: encrypted settings, a small RTSP client feeding the hardware decoder |
| Live TV | `livetv/`: `LiveTvActivity` (player and remote), `Tuner` (source failover), `ChannelStore`, `ChannelListPanel` |
| Screensaver | `ambient/` (data, domain, UI) |
| Shared views | `ui/` |

## Performance rules

Many TVs are limited by how many pixels they can fill, and have little memory.

- No live blur and no full-screen translucent layers. Bake bitmaps once and reuse them.
- The weather sky paints on its own half-resolution surface, paced by the display's refresh.
- Animations stop when nothing is happening or the screen is not visible.
- Judge performance on a real TV with the `tv` build: `adb shell dumpsys gfxinfo dev.hyper.launcher`.

## Target SDK

`targetSdk` follows the latest Android release. Apps targeting 10 or newer cannot switch Wi-Fi, so the launcher shows the connection and hands over to the TV's settings.
