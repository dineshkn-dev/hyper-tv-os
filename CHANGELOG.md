# Changelog

All notable changes are listed here. The format follows [Keep a Changelog](https://keepachangelog.com), and versions follow [Semantic Versioning](https://semver.org).

## [Unreleased]

## [2.10.0] - 2026-12-29

### Added
- Live TV: Tamil, Telugu, Kannada and Hindi music channels, opened from a button in the top bar. Up and Down change channel, OK opens the channel list, holding OK keeps a favourite and number keys jump to a channel

### Changed
- The app now includes its first third-party library, Media3, to play Live TV. The download grows from under 1 MB to about 4 MB
- Plain http connections are allowed, because some Live TV streams are not offered over https

## [2.9.1] - 2026-12-10

### Fixed
- Home no longer freezes after the TV wakes: on some TCL TVs the system stops drawing Home's window while the buttons still register. Home now notices that it has stopped drawing and rebuilds its window

## [2.9.0] - 2026-12-07

### Changed
- The app now targets Android 17 (API 37), built with the current Android tools, so Play Protect no longer blocks it as built for an older Android
- The Wi-Fi button shows the current connection (name, signal, band, speed and addresses) with a button to the TV's Wi-Fi settings
- On Android 12 and newer, updates are installed without a confirmation. The optional helper is still what opens Home on wake

### Removed
- Switching networks and entering Wi-Fi passwords inside the launcher: Android allows that only to apps built for Android 9 or older

## [2.8.2] - 2026-12-07

### Fixed
- Home shows the weather as soon as it draws: after the TV has been off for a while, the saved forecast for the present hour fills in until a fresh reading arrives, instead of the word "Weather"

## [2.8.1] - 2026-12-06

### Fixed
- Cameras no longer fight over the TV's video memory: decoders and connections start one at a time, the grid uses the light sub streams (full screen uses the main stream), and "Connecting" or "can't decode" shows only after repeated failures
- Decoders are sized from the stream itself, a camera that loses its place in the recorder's data finds it again instead of restarting, and a quick reconnect no longer flashes "Connecting"
- "HD camera grid" is now "Main streams in the grid", off by default
- Camera restarts are written to the TV's log (tag HyperCam) with the reason

## [2.8.0] - 2026-12-06

### Added
- A 6-camera choice, shown three by two; 7 or 8 cameras show four by two
- Live view stays closer to live: a camera that falls behind skips ahead to the newest key frame, the newest picture is shown instead of queued ones, and the connection keeps a smaller backlog
- Camera sound: hold OK on a camera to hear it, one at a time, for G.711 and AAC streams

### Changed
- Camera setup is opened from a Settings button at the top right of the live view (the Menu key still works); holding OK now controls sound

## [2.7.1] - 2026-12-04

### Changed
- Camera pictures no longer carry the app's own camera number or HD/SD label, which covered part of the view

## [2.7.0] - 2026-12-04

### Added
- With the optional helper on, waking or starting the TV lands on Home; a Home screen switch turns this off

## [2.6.0] - 2026-12-04

### Added
- Cameras: live view of a CP Plus, Dahua or Hikvision-style recorder on your own network, four at a time or full screen, opened straight from a camera button in the top bar. The password is encrypted on the TV, and addresses outside your network are refused
- A guided camera setup page, and Settings, System switches for hiding the camera button and editing or removing the recorder
- Saved recorder details are kept across restarts and updates
- Optional HD camera grid using the main streams, falling back per camera to the sub stream; each picture is labelled HD or SD
- The live view keeps the screen on, and reconnects a camera whose picture freezes

## [2.5.1] - 2026-12-04

### Fixed
- Home reopens straight after Hyper updates itself, instead of leaving whatever the TV had behind it, such as Live TV with no signal

## [2.5.0] - 2026-12-04

### Changed
- Faster returns to Home: the app list is kept until a package actually changes, Continue Watching updates as apps report progress, and its backgrounds are fetched ahead
- A forecast more than six hours old is no longer shown as current

### Fixed
- Full-screen artwork for JioHotstar titles is fetched at 720p instead of stretching the card image
- Backgrounds change much sooner: neighbouring titles are prepared ahead and recent ones kept ready
- First launch asks for every permission on one setup screen, also reachable from Settings
- The Wi-Fi menu asks for the location permission Android needs to show network names
- The top bar no longer shifts as the clock ticks

### Added
- Optional install helper: an accessibility service, off by default, that confirms Android's dialog for this app's own updates behind a progress screen

## [2.4.0] - 2026-12-04

### Changed
- When the TV starts or wakes, updates are checked for and installed with each step shown on screen. Android may still ask you to confirm
- While the TV is on, an available update appears as a banner on Home instead of a pop-up

## [2.3.0] - 2026-12-04

### Added
- Choose your own town for weather and air quality when the automatic location is wrong
- A TV settings shortcut in the Settings sidebar

## [2.2.0] - 2026-12-04

### Added
- In-app updates: new releases are found and downloaded in the background, shown with their notes, and installed only after you confirm. You can be reminded tomorrow, skip a version, or turn checks off in Settings

## [2.1.0] - 2026-12-03

A complete redesign, under a new name.

### Added
- Cinematic Home with Home, Apps and Search as tabs under a frosted top bar
- App library with a dock of favourites, optional labels, and moving apps in place
- Search with an on-screen QWERTY keyboard and voice input
- Wi-Fi menu for switching networks
- Full-screen weather page with an animated sky, hourly and weekly forecast and air quality
- Eco dashboard: screen time with an electricity and CO₂ estimate
- New optimizer animation, two-pane Settings and a live performance monitor

### Changed
- Renamed from Hyper Home TV to Hyper TV OS. The application ID is unchanged, so 1.0.0 installs upgrade in place
- Smoother focus movement and lighter rendering throughout
- The optimizer no longer allocates memory to force other apps out

### Removed
- The companion cat and the live system strip from 1.0

### Fixed
- Many D-pad navigation and focus problems
- The `web/` dashboard now rejects requests coming from other websites

## [1.0.0] - 2026-10-19

First public release.

[2.1.0]: https://github.com/dineshkn-dev/hyper-tv-os/releases/tag/v2.1.0
[1.0.0]: https://github.com/dineshkn-dev/hyper-tv-os/releases/tag/v1.0.0
