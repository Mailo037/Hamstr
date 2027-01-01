#!/bin/bash
# Packs the unsigned device build into an IPA that AltStore, SideStore and Sideloadly can sign.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
VERSION="${HAMSTR_VERSION:-$(sed -n 's/^hamstr.version=//p' "$ROOT/gradle.properties")}"
APP="$ROOT/iosApp/build/dd/Build/Products/Release-iphoneos/Hamstr.app"
OUT="${1:-$ROOT/dist/Hamstr-$VERSION-ios.ipa}"
# zip runs from a staging folder, so a relative path would miss the caller's directory.
case "$OUT" in
  /*) ;;
  *) OUT="$PWD/$OUT" ;;
esac

if [ ! -d "$APP" ]; then
  echo "No device build at $APP. Run tools/build_ios.sh first." >&2
  exit 1
fi

STAGE="$(mktemp -d)"
mkdir -p "$STAGE/Payload" "$(dirname "$OUT")"
cp -R "$APP" "$STAGE/Payload/Hamstr.app"
# Sideloaders re-sign; an empty signature folder would only get in the way.
rm -rf "$STAGE/Payload/Hamstr.app/_CodeSignature"
(cd "$STAGE" && zip -qry "$OUT" Payload)
rm -rf "$STAGE"
echo "Packed $OUT"
