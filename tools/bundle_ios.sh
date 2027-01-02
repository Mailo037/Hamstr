#!/bin/bash
# Copies Python, yt-dlp and Compose resources into a built Hamstr.app.
# Xcode sets BUILT_PRODUCTS_DIR, PRODUCT_NAME, PLATFORM_NAME and CONFIGURATION.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP="${BUILT_PRODUCTS_DIR:-}/${PRODUCT_NAME:-Hamstr}.app"
if [ ! -d "$APP" ]; then
  echo "No app bundle at $APP" >&2
  exit 1
fi

if [ "${PLATFORM_NAME:-iphoneos}" = "iphonesimulator" ]; then
  SLICE="ios-arm64_x86_64-simulator"
  DYN="lib-arm64"
else
  SLICE="ios-arm64"
  DYN="lib-arm64"
fi

PYTHON_XC="$ROOT/iosApp/Frameworks/Python.xcframework"
mkdir -p "$APP/Frameworks" "$APP/python/lib/python3.13"
rm -rf "$APP/Frameworks/Python.framework"
cp -R "$PYTHON_XC/$SLICE/Python.framework" "$APP/Frameworks/Python.framework"

# Stdlib plus the slice's lib-dynload, which BeeWare keeps next to the framework.
rsync -a --delete \
  --exclude test --exclude tests --exclude idlelib --exclude tkinter --exclude turtledemo \
  "$PYTHON_XC/lib/python3.13/" "$APP/python/lib/python3.13/"
if [ -d "$PYTHON_XC/$SLICE/$DYN/python3.13/lib-dynload" ]; then
  rsync -a "$PYTHON_XC/$SLICE/$DYN/python3.13/lib-dynload/" "$APP/python/lib/python3.13/lib-dynload/"
fi

# A device loads compiled modules only from frameworks, and the sideloaders sign only those: each
# .so moves into one of its own, and a .fwork file in its old place tells Python where it went
# (what BeeWare's build/utils.sh does, which can't be used here because it signs them too).
DYNLOAD="python/lib/python3.13/lib-dynload"
rm -f "$APP/$DYNLOAD"/_test*.so "$APP/$DYNLOAD"/_ctypes_test*.so "$APP/$DYNLOAD"/xx*.so
for SO in "$APP/$DYNLOAD"/*.so; do
  [ -e "$SO" ] || { echo "No compiled Python modules in $APP/$DYNLOAD" >&2; exit 1; }
  FILE="$(basename "$SO" .so)"
  NAME="${FILE%%.*}"
  FRAMEWORK="Frameworks/$NAME.framework"
  rm -rf "$APP/$FRAMEWORK"
  mkdir -p "$APP/$FRAMEWORK"
  cp "$PYTHON_XC/build/iOS-dylib-Info-template.plist" "$APP/$FRAMEWORK/Info.plist"
  plutil -replace CFBundleExecutable -string "$NAME" "$APP/$FRAMEWORK/Info.plist"
  plutil -replace CFBundleIdentifier -string "app.hamstr.ios.python.$(echo "$NAME" | tr '_' '-')" "$APP/$FRAMEWORK/Info.plist"
  mv "$SO" "$APP/$FRAMEWORK/$NAME"
  echo "$FRAMEWORK/$NAME" > "$APP/$DYNLOAD/$FILE.fwork"
  echo "$DYNLOAD/$FILE.fwork" > "$APP/$FRAMEWORK/$NAME.origin"
done

rm -rf "$APP/yt_dlp_root"
cp -R "$ROOT/iosApp/build/yt_dlp_root" "$APP/yt_dlp_root"

# Static Shared.framework cannot carry Compose resources; they live in the app bundle.
RES_SRC="$ROOT/shared/build/generated/compose/resourceGenerator/preparedResources/commonMain/composeResources"
RES_DST="$APP/compose-resources/composeResources/app.hamstr.res.generated.resources"
if [ ! -d "$RES_SRC" ]; then
  echo "No Compose resources at $RES_SRC" >&2
  exit 1
else
  rm -rf "$APP/compose-resources"
  mkdir -p "$RES_DST"
  cp -R "$RES_SRC/." "$RES_DST/"
  # Older readers look under the package name without the generated suffix.
  mkdir -p "$APP/compose-resources/composeResources/app.hamstr.res"
  cp -R "$RES_SRC/." "$APP/compose-resources/composeResources/app.hamstr.res/"
fi
