#!/bin/bash
# Builds Hamstr for iOS. Default is an unsigned device Release app, ready to pack as an IPA.
#   tools/build_ios.sh                 device Release
#   tools/build_ios.sh simulator       simulator Debug
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MODE="${1:-device}"
VERSION="${HAMSTR_VERSION:-$(sed -n 's/^hamstr.version=//p' "$ROOT/gradle.properties")}"

"$ROOT/tools/prepare_ios.sh"
cd "$ROOT"
if [ "$MODE" = "simulator" ]; then
  SDK="iphonesimulator"
  CONFIG="Debug"
  ./gradlew --no-daemon :shared:linkDebugFrameworkIosSimulatorArm64 -Phamstr.version="$VERSION"
else
  SDK="iphoneos"
  CONFIG="Release"
  ./gradlew --no-daemon :shared:linkReleaseFrameworkIosArm64 -Phamstr.version="$VERSION"
fi

if ! command -v xcodegen >/dev/null; then
  echo "xcodegen is required (brew install xcodegen)" >&2
  exit 1
fi
(cd "$ROOT/iosApp" && xcodegen generate)

# The Xcode pre-build script would rebuild the framework; skip it by invoking xcodebuild
# after Gradle already linked, and keep the script for IDE builds.
xcodebuild \
  -project "$ROOT/iosApp/Hamstr.xcodeproj" \
  -scheme Hamstr \
  -configuration "$CONFIG" \
  -sdk "$SDK" \
  -derivedDataPath "$ROOT/iosApp/build/dd" \
  MARKETING_VERSION="$VERSION" \
  CODE_SIGNING_ALLOWED=NO \
  CODE_SIGNING_REQUIRED=NO \
  CODE_SIGN_IDENTITY="" \
  build

APP="$ROOT/iosApp/build/dd/Build/Products/${CONFIG}-${SDK}/Hamstr.app"
echo "Built $APP"
