# hyper-tv-os

## Projects

- `hyper-tv-os/` — Android TV launcher app (`dev.hyper.launcher`). Java and framework APIs only. Media3 (Live TV playback) is the only third-party dependency allowed.
- `web/` — ADB package dashboard (can disable/uninstall packages). Run: `python3 web/server.py <tv-ip>:5555` or `TV_ADDR=<tv-ip>:5555 python3 web/server.py` (serves :8787).

## Build & deploy hyper-tv-os

```sh
cd hyper-tv-os
JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home \
ANDROID_HOME=/opt/homebrew/share/android-commandlinetools \
gradle assembleTv        # optimised, debug-signed; use this on the TV (assembleDebug lags)

TV=<your-tv-ip>:5555          # e.g. TV=192.168.1.50:5555
adb connect "$TV"
adb -s "$TV" install -r app/build/outputs/apk/tv/app-tv.apk
adb -s "$TV" shell am start -n dev.hyper.launcher/.HomeActivity
adb -s "$TV" exec-out screencap -p > /tmp/shot.png   # verify visually
```

- A TV that should self-update holds a release-signed install: put `assembleRelease` on it, since the `tv` build cannot install over it (and uninstalling erases settings).
- On this dev machine, SDK root is Homebrew's cmdline-tools dir, NOT ~/Library/Android/sdk.
- Gradle 9.9.3 (brew) + AGP 9.5.3 + platform 37.2 + JDK 25 (`openjdk@25`).
- To make it the default home: `adb -s "$TV" shell pm disable-user com.google.android.apps.tv.launcherx` (or equivalent stock launcher) then `cmd package set-home-activity dev.hyper.launcher/.HomeActivity`.
- Rollback on a TCL/Google TV: `pm enable com.google.android.apps.tv.launcherx com.google.android.tungsten.setupwraith && pm set-home-activity com.google.android.apps.tv.launcherx`

## Live TV channels

The app plays the bundled list `hyper-tv-os/app/src/main/assets/channels.json`. Rebuild it with `python3 tools/livetv/build_channels.py` (needs the network and a logged in `gh`). It tests every stream, keeps the working ones and writes `tools/livetv/report.txt`. Run its tests with `python3 -m unittest discover -s tools/livetv`.

## Releasing

See `docs/RELEASING.md`. Every release also updates `README.md`. Never commit the keystore or `keystore.properties`.

## TV cleanup reference

- `web/server.py` ships a curated INFO table classifying TCL/Google TV packages as remove / optional / critical — useful for debloating any TCL Realtek-based TV.
- AirPlay kept (`com.tcl.airplay2`, `com.realtek.airplay2`); SMS/call-log/contacts AppOps denied.
