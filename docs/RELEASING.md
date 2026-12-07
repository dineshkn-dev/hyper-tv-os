# Releasing

Releases are signed on the maintainer's machine; the signing key is never committed or uploaded.

1. Bump `versionCode` and `versionName` in `hyper-tv-os/app/build.gradle`.
2. Add a section for the version to `CHANGELOG.md`.
3. Update `README.md` to match: the "New in" line, features, known limits and anything else the release changes.
4. Commit, push to `main`, and wait for CI to pass.
5. Run `scripts/release.sh`. Add paths of extra files (such as recordings) as arguments to attach them.

The script needs `hyper-tv-os/keystore.properties`:

```properties
storeFile=hyper-release.keystore
storePassword=…
keyAlias=hyper
keyPassword=…
```

It refuses to publish if the working tree is dirty or the APK is not signed with the project's certificate (SHA-256 `e33479b3518ee374c5b4a022d145af7ad2673b6c2e08778d7b2141be0948fe60`).

**Back up the keystore.** Without it, existing installs can never be updated.

Installed TVs pick a release up within about 12 hours and offer it to the user. They look for the latest release's `hyper-tv-os-<version>.apk` and `SHA256SUMS.txt`, so keep those names. Only release-signed installs can update; the debug-signed `tv` build cannot.

Set `GRADLE=gradle` to build with an installed Gradle instead of the wrapper.
