#!/bin/bash
# Puts Python, yt-dlp and the Kotlin framework where the iOS app build expects them.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="${HAMSTR_IOS_CACHE:-$ROOT/iosApp/build/cache}"
mkdir -p "$CACHE" "$ROOT/iosApp/Frameworks"

PYTHON_URL="https://github.com/beeware/Python-Apple-support/releases/download/3.13-b20/Python-3.13-iOS-support.b20.tar.gz"
YTDLP_URL="https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp"

if [ ! -d "$ROOT/iosApp/Frameworks/Python.xcframework" ]; then
  curl -fsSL -o "$CACHE/python.tgz" "$PYTHON_URL"
  tar -xzf "$CACHE/python.tgz" -C "$ROOT/iosApp/Frameworks"
fi

if [ ! -f "$CACHE/yt-dlp" ]; then
  curl -fsSL -o "$CACHE/yt-dlp" "$YTDLP_URL"
fi

# yt-dlp's release file is a zipapp: unpack the package the embedded interpreter imports.
rm -rf "$ROOT/iosApp/build/yt_dlp_root"
mkdir -p "$ROOT/iosApp/build/yt_dlp_root"
python3 - "$CACHE/yt-dlp" "$ROOT/iosApp/build/yt_dlp_root" << 'PY'
import sys, zipfile, pathlib
src, dest = sys.argv[1], pathlib.Path(sys.argv[2])
with zipfile.ZipFile(src) as z:
    z.extractall(dest)
print("unpacked", dest)
PY
