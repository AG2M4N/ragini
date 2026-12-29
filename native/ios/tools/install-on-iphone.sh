#!/usr/bin/env bash
# Puts the app on an iPhone that is paired with this Mac (cable or Wi-Fi),
# signed with your own Apple development identity. Works with a free
# "Personal Team"; those sign-ins last 7 days, after which run this again.
#
#   native/ios/tools/install-on-iphone.sh              latest build from GitHub
#   native/ios/tools/install-on-iphone.sh path/to.zip  a downloaded build
#   native/ios/tools/install-on-iphone.sh Ragini.app   an unpacked build
#
# The app itself is built by the "Native · iOS" workflow (its unsigned
# "ragini-ios-native-device" artifact); this script only signs and installs
# it, so it does not need Xcode's iOS platform component. Needs: Xcode with
# your Apple ID signed in, the GitHub CLI (gh) for the first form, and the
# iPhone unlocked with Developer Mode on.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
ios="$(cd "$here/.." && pwd)"
bundle_id="in.ragini.mobile"
profiles="$HOME/Library/Developer/Xcode/UserData/Provisioning Profiles"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# ── the build ────────────────────────────────────────────────────────────────
source="${1:-}"
if [ -z "$source" ]; then
  branch="$(git -C "$ios" rev-parse --abbrev-ref HEAD)"
  cd "$ios"   # so gh knows which repository
  run="$(gh run list --workflow "Native · iOS" --branch "$branch" --status success \
          --limit 1 --json databaseId --jq '.[0].databaseId')"
  [ -n "$run" ] || { echo "No successful \"Native · iOS\" run on $branch yet." >&2; exit 1; }
  echo "Downloading the build from run $run ($branch)…"
  gh run download "$run" -n ragini-ios-native-device -D "$work/dl"
  source="$(ls "$work"/dl/*.zip | head -n 1)"
fi
case "$source" in
  *.zip) unzip -q "$source" -d "$work/app"; app="$(ls -d "$work"/app/*.app | head -n 1)" ;;
  *.app) cp -R "$source" "$work/"; app="$work/$(basename "$source")" ;;
  *) echo "Give a .zip or .app" >&2; exit 2 ;;
esac

# ── your signing identity and a profile for this app ─────────────────────────
identity="$(security find-identity -v -p codesigning | awk '/Apple Development/ {print $2; exit}')"
[ -n "$identity" ] || { echo "No \"Apple Development\" identity: sign in to Xcode → Settings → Accounts." >&2; exit 1; }
team="$(security find-certificate -c "Apple Development" -p | openssl x509 -noout -subject \
        | sed -n 's/.*OU *= *\([A-Z0-9]\{10\}\).*/\1/p')"

find_profile() {
  local f name expires
  for f in "$profiles"/*; do
    [ -f "$f" ] || continue
    security cms -D -i "$f" > "$work/p.plist" 2>/dev/null || continue
    name="$(plutil -extract Name raw "$work/p.plist" 2>/dev/null || true)"
    [ "$name" = "iOS Team Provisioning Profile: $bundle_id" ] || continue
    expires="$(plutil -extract ExpirationDate raw "$work/p.plist")"
    [ "$(date -j -u -f '%Y-%m-%dT%H:%M:%SZ' "$expires" +%s)" -gt "$(date +%s)" ] || continue
    echo "$f"; return 0
  done
  return 1
}

if ! profile="$(find_profile)"; then
  # Xcode creates the profile while it prepares a build. The build itself may
  # then fail (for example without the iOS platform component); that is fine.
  echo "Asking Xcode for a signing profile…"
  (cd "$ios" && xcodegen generate > /dev/null &&
     xcodebuild -project Ragini.xcodeproj -target Ragini -configuration Debug -sdk iphoneos \
       -allowProvisioningUpdates DEVELOPMENT_TEAM="$team" CODE_SIGN_STYLE=Automatic \
       SYMROOT="$work/sym" OBJROOT="$work/obj" build > "$work/xcodebuild.log" 2>&1) || true
  profile="$(find_profile)" || {
    echo "Xcode did not create a profile for $bundle_id. Open native/ios in Xcode once and" >&2
    echo "choose your team under Signing & Capabilities, then run this again." >&2
    exit 1
  }
fi

# ── sign ─────────────────────────────────────────────────────────────────────
security cms -D -i "$profile" > "$work/profile.plist"
/usr/libexec/PlistBuddy -x -c 'Print :Entitlements' "$work/profile.plist" > "$work/entitlements.plist"
cp "$profile" "$app/embedded.mobileprovision"
if [ -d "$app/Frameworks" ]; then
  find "$app/Frameworks" -maxdepth 1 \( -name '*.framework' -o -name '*.dylib' \) \
    -exec codesign -f -s "$identity" {} \;
fi
codesign -f -s "$identity" --entitlements "$work/entitlements.plist" --generate-entitlement-der "$app"
codesign --verify --deep --strict "$app"

# ── install and open ─────────────────────────────────────────────────────────
device="${RAGINI_DEVICE:-}"
if [ -z "$device" ]; then
  xcrun devicectl list devices --json-output "$work/devices.json" > /dev/null
  device="$(jq -r '[.result.devices[] | select(.hardwareProperties.deviceType == "iPhone"
                    and .connectionProperties.pairingState == "paired")][0].identifier // empty' "$work/devices.json")"
fi
[ -n "$device" ] || { echo "No paired iPhone found. Unlock it and connect it (cable or same Wi-Fi)." >&2; exit 1; }

echo "Installing on the iPhone…"
xcrun devicectl device install app --device "$device" "$app"
xcrun devicectl device process launch --device "$device" "$bundle_id" ||
  echo "Installed, but could not open it: unlock the iPhone and tap the app."
echo "Done. Version $(plutil -extract CFBundleShortVersionString raw "$app/Info.plist") is on the iPhone."
