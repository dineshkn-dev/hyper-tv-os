# Contributing

Thanks for helping. Please follow the [code of conduct](CODE_OF_CONDUCT.md).

## Reporting a bug or a TV

Open an issue with the matching template. Include the TV model, Android version and app version. Remove network names, IP addresses and anything personal from screenshots and logs.

## Making a change

1. For anything larger than a small fix, open an issue first.
2. Build with `cd hyper-tv-os && ./gradlew lintRelease assembleTv`.
3. Test on a real TV with the remote: every screen must be reachable and escapable with the D-pad and Back.
4. Keep the pull request focused, and add a screenshot or recording for visible changes.

## House rules

- Java and framework APIs only, plus Media3 for Live TV. No other third-party dependencies without a very strong reason.
- Respect the [performance rules](docs/ARCHITECTURE.md#performance-rules).
- No ads, analytics or tracking.
- Do not raise `targetSdk` (see the architecture notes).

Contributions are licensed under the [MIT license](LICENSE).
