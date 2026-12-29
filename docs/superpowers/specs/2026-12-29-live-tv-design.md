# Live TV design (approved 2026-12-29)

## Intent
A TV-style Live TV screen in the launcher for Tamil, Telugu and Kannada channels, plus Hindi music channels, built from openly published M3U lists.

## Behaviour
- Entry: a Live TV tile on Home. Opens full screen on the last channel watched.
- Up/Down: previous or next channel. OK: channel list over the video. Left/Right in the list: switch group (Tamil, Telugu, Kannada, Hindi Music, Favourites). Long-press OK: toggle favourite. Back: close the list, then exit.
- Each change shows a banner with number, name and logo. A dead stream says so and the remote keeps working.

## Channels
- Merge public lists, remove duplicates, test every stream for real video. Dead ones are left out and listed in a report.
- No leaked logins, stolen tokens or identifiable pirate restreams.

## Approaches
- Media3 ExoPlayer (chosen): strong live playback; first third-party dependency, larger APK.
- Android MediaPlayer: no dependency, weaker on live streams.
- Testing both first: slower.

## Left to the builder
Where the list is stored and refreshed, and screen styling (follow the existing launcher).
