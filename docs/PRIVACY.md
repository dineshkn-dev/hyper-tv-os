# Privacy

Hyper TV OS has no telemetry, analytics, crash reporting, advertising or accounts. The project runs no server.

## Network use

| Feature | What is contacted | What they can see |
|---|---|---|
| Weather (can be turned off) | [ipwho.is](https://ipwho.is), then [Open-Meteo](https://open-meteo.com) | Your IP address, and the approximate coordinates derived from it. If you choose a town, Open-Meteo receives the name you type and its coordinates, and ipwho.is is not used |
| Hyper News screensaver | RSS feeds and images from publishers such as BBC, The Hindu, The Verge and TechCrunch | Your IP address and the requests |
| Continue Watching artwork | The image address supplied by the app that added the item; for JioHotstar a larger size of the same image is requested | Your IP address and the request |
| Live TV, only while it is open | The third-party hosts of the channel you select and of the channel logos shown. Some use plain http | Your IP address and the requests. Over plain http, others on the network path can also see what is requested |
| Update check (can be turned off) | GitHub | Your IP address and the requests |
| Voice search | The speech service installed on the TV, which may work on the device or online | Governed by that service's own policy |

## Data kept on the TV

Pinned apps and preferences, your Live TV favourites and last channel, the last forecast, and, if you allow usage access, daily screen-time totals for the last seven days. Android backup is disabled for the app. Uninstalling removes it all.

## Cameras

If you set up cameras, the recorder's address and username are stored on the TV, and its password is encrypted with a key held in Android's keystore. They stay across restarts and updates until you remove the recorder, clear the app's data or uninstall it. The TV connects only to that recorder, on your own network, and only while the Cameras screen or its setup is open. "Find on this network" tries the video port (554) on the other addresses of your local network. Nothing is recorded or sent anywhere else.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | The network features above |
| `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | Network status and details |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Android requires it to read the Wi-Fi name. The app does not read your GPS position |
| `UPDATE_PACKAGES_WITHOUT_USER_ACTION` | Installing the app's own updates without a confirmation, on Android 12 and newer |
| `ACCESS_LOCAL_NETWORK` | Reaching your camera recorder, on Android 17 and newer |
| `RECORD_AUDIO` | Voice search, requested on first use |
| `READ_TV_LISTINGS` | The Continue Watching row |
| `PACKAGE_USAGE_STATS` | The Eco dashboard, only if you allow it |
| `WRITE_SETTINGS` | Changing the screensaver start delay |
| `REQUEST_INSTALL_PACKAGES` | Installing updates of this app, after you allow it and confirm |
| Accessibility service (optional, off by default) | Pressing Install for this app's own updates, and pressing Home when the TV wakes (can be switched off). It receives events from Android's package installer only |
| `REQUEST_DELETE_PACKAGES` | Uninstall from the app menu (Android still asks you to confirm) |
| `KILL_BACKGROUND_PROCESSES`, `QUERY_ALL_PACKAGES` | The optimizer and app list |
