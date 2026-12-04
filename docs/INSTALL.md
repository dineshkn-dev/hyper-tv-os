# Installing Hyper TV OS

## Before you start

- An Android TV or Google TV on Android 8.0 or newer.
- On the TV: `Settings → System → About`, press OK on **Android TV OS build** seven times, then turn on **USB / network debugging** under Developer options.
- On your computer: [Android platform tools](https://developer.android.com/tools/releases/platform-tools) (`adb`).

## Install over the network

```sh
adb connect <tv-ip>:5555          # accept the prompt on the TV
adb -s <tv-ip>:5555 install -r hyper-tv-os-<version>.apk
adb -s <tv-ip>:5555 shell am start -n dev.hyper.launcher/.HomeActivity
```

## Install without a computer

Copy the APK to a USB drive or send it with a file-transfer app, allow **Install unknown apps** for your file manager, and open the file.

## Make it the home screen

```sh
adb -s <tv-ip>:5555 shell cmd package set-home-activity dev.hyper.launcher/.HomeActivity
```

If the Home button still opens the stock launcher (common on Google TV), disable it. Check that Hyper TV OS opens correctly **first**.

```sh
# TCL / Google TV
adb -s <tv-ip>:5555 shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
adb -s <tv-ip>:5555 shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
adb -s <tv-ip>:5555 shell cmd package set-home-activity dev.hyper.launcher/.HomeActivity
```

## Go back to the stock launcher

```sh
adb -s <tv-ip>:5555 shell pm enable com.google.android.apps.tv.launcherx
adb -s <tv-ip>:5555 shell pm enable com.google.android.tungsten.setupwraith
adb -s <tv-ip>:5555 shell cmd package set-home-activity com.google.android.apps.tv.launcherx
```

Do this **before** uninstalling Hyper TV OS.

## Optional permissions

| For | How |
|---|---|
| Updates | Allow installs from Hyper TV OS on the setup screen |
| Updates without a confirmation (optional) | Switch on **Hyper updates** in the TV's Accessibility settings |
| Eco dashboard | Allow usage access when the dashboard asks, or `adb shell appops set dev.hyper.launcher GET_USAGE_STATS allow` |
| Wi-Fi names | Allow location when the Wi-Fi menu asks |
| Voice search | Allow the microphone the first time you use it |
| Screensaver delay setting | `adb shell appops set dev.hyper.launcher WRITE_SETTINGS allow` |

## Troubleshooting

| Problem | Try |
|---|---|
| `unauthorized` | `adb disconnect`, connect again and accept the prompt on the TV |
| `No route to host` although the TV is on | `adb kill-server && adb start-server`, then connect |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | A build signed with a different key is installed (for example one you built yourself). Restore the stock launcher, uninstall, then install again. Pins and settings are reset |
