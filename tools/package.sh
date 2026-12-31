#!/bin/bash
# Makes what other people install, in dist/: a disk image with the Mac app and an APK for the phone.
#
#     tools/package.sh                     the disk image; the APK is built but not signed
#     tools/package.sh --key <keystore>    both, with the APK signed by that key
#
# The password of the key comes from the Keychain of this Mac, where tools/make-key.sh left it.
# If it is not there, apksigner asks for it. See docs/decisions.md, "How it reaches other people".
set -euo pipefail

key=""
while [ $# -gt 0 ]; do
    case "$1" in
        --key) key="${2:?--key needs the path of the keystore}"; shift 2 ;;
        *) echo "usage: tools/package.sh [--key <keystore>]" >&2; exit 2 ;;
    esac
done
[ -z "$key" ] || [ -f "$key" ] || { echo "There is no keystore at $key" >&2; exit 1; }

root="$(cd "$(dirname "$0")/.." && pwd)"
dist="$root/dist"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# The version is written once for each app, and the two must agree.
mac_version="$(sed -n 's/^MARKETING_VERSION = //p' "$root/mac/Config/App.xcconfig")"
phone_version="$(sed -n 's/^ *versionName = "\(.*\)"$/\1/p' "$root/android/app/build.gradle.kts")"
if [ -z "$mac_version" ] || [ "$mac_version" != "$phone_version" ]; then
    echo "The Mac app says version '$mac_version' and the Android app says '$phone_version'." >&2
    exit 1
fi
version="$mac_version"
mkdir -p "$dist"

# The Mac app, from nothing, for the Macs of Apple and the ones of Intel.
echo "Building the Mac app…"
xcodebuild -project "$root/mac/Bridge.xcodeproj" -scheme Bridge -configuration Release \
    -destination "generic/platform=macOS" -derivedDataPath "$work/mac" build > "$work/mac.log" 2>&1 \
    || { tail -30 "$work/mac.log" >&2; exit 1; }
app="$(find "$work/mac/Build/Products/Release" -maxdepth 1 -name "*.app" | head -1)"
name="$(basename "$app" .app)"
codesign --verify --deep --strict "$app"

# The image holds the app and a way to the Applications folder, to drag one onto the other.
mkdir "$work/image"
cp -R "$app" "$work/image/"
ln -s /Applications "$work/image/Applications"
hdiutil create -quiet -volname "$name" -srcfolder "$work/image" -fs HFS+ -format UDZO -ov \
    "$dist/$name-$version.dmg"

echo "Building the Android app…"
(cd "$root/android" && ./gradlew -q :app:assembleRelease)
unsigned="$root/android/app/build/outputs/apk/release/app-release-unsigned.apk"

# Android installs nothing without a signature, and an update only over the same one.
rm -f "$dist/$name-$version.apk"
if [ -n "$key" ]; then
    sdk="${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' "$root/android/local.properties" 2>/dev/null)}"
    signer="$(ls "$sdk"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1)"
    [ -x "$signer" ] || { echo "apksigner is missing: install the build tools of the Android SDK." >&2; exit 1; }
    if BRIDGE_KEY_PASSWORD="$(security find-generic-password -s "Bridge signing key" -w 2> /dev/null)"; then
        export BRIDGE_KEY_PASSWORD
        "$signer" sign --ks "$key" --ks-pass env:BRIDGE_KEY_PASSWORD --out "$dist/$name-$version.apk" "$unsigned"
    else
        "$signer" sign --ks "$key" --out "$dist/$name-$version.apk" "$unsigned"
    fi
    rm -f "$dist/$name-$version.apk.idsig"
    echo "Signed by:"
    "$signer" verify --print-certs "$dist/$name-$version.apk" | grep "SHA-256"
else
    echo "The APK is not signed, so it is not in dist/. Pass --key <keystore> to sign it."
fi

echo
(cd "$dist" && shasum -a 256 "$name-$version".*)
