#!/usr/bin/env bash
# Builds, verifies and publishes a signed release. See docs/RELEASING.md.
set -euo pipefail
cd "$(dirname "$0")/.."
CERT=e33479b3518ee374c5b4a022d145af7ad2673b6c2e08778d7b2141be0948fe60
: "${ANDROID_HOME:?set ANDROID_HOME to your Android SDK}"

[ -z "$(git status --porcelain)" ] || { echo "Working tree is not clean."; exit 1; }
git fetch -q origin main
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "HEAD differs from origin/main."; exit 1; }

version=$(sed -n 's/.*versionName "\(.*\)".*/\1/p' hyper-tv-os/app/build.gradle)
notes=$(awk -v v="## [$version]" 'index($0, v)==1 {on=1; next} /^## \[/ {on=0} on' CHANGELOG.md)
[ -n "$notes" ] || { echo "CHANGELOG.md has no section for $version."; exit 1; }

(cd hyper-tv-os && "${GRADLE:-./gradlew}" clean lintRelease assembleRelease)

signer=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort | tail -1)
out=$(mktemp -d)
apk="$out/hyper-tv-os-$version.apk"
cp hyper-tv-os/app/build/outputs/apk/release/app-release.apk "$apk"
"$signer" verify --print-certs "$apk" | grep -qi "$CERT" || { echo "Wrong signing certificate."; exit 1; }
(cd "$out" && shasum -a 256 "$(basename "$apk")" > SHA256SUMS.txt)

gh release create "v$version" "$apk" "$out/SHA256SUMS.txt" "$@" \
    --target "$(git rev-parse HEAD)" --title "Hyper TV OS $version" --notes "$notes" --latest
