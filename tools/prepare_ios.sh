#!/bin/bash
# Puts Python, yt-dlp and the Kotlin framework where the iOS app build expects them.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="${HAMSTR_IOS_CACHE:-$ROOT/iosApp/build/cache}"
mkdir -p "$CACHE" "$ROOT/iosApp/Frameworks"

PYTHON_URL="https://github.com/beeware/Python-Apple-support/releases/download/3.13-b20/Python-3.13-iOS-support.b20.tar.gz"
YTDLP_URL="https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp"

PYTHON_SHA="817b564fc4cc89be39ae1b165c8e1840efcbbfa3dfdd4e66dc2937319ce229a5"
YTDLP_SHA="64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf"
# Root certificates for Python's HTTPS: iOS doesn't let it read the system's.
CERTIFI_URL="https://files.pythonhosted.org/packages/6d/39/5eec3296860b94ac20bb8ed807725b88f6adfab3f343df592afd975f5f86/certifi-2026.11.20-py3-none-any.whl"
CERTIFI_SHA="7422df25243767b9877031a2248cb14d09ddac9beee846f4cef3d5c9191d488f"

# fetch <url> <sha256> <file>: downloads it unless it is there already; only the expected file is kept.
fetch() {
  if [ -f "$3" ] && echo "$2  $3" | shasum -a 256 -c - >/dev/null 2>&1; then return; fi
  curl -fsSL --retry 3 -o "$3.part" "$1"
  if ! echo "$2  $3.part" | shasum -a 256 -c - >/dev/null; then
    echo "$1 is not the expected file" >&2
    exit 1
  fi
  mv "$3.part" "$3"
}

if [ ! -d "$ROOT/iosApp/Frameworks/Python.xcframework" ]; then
  fetch "$PYTHON_URL" "$PYTHON_SHA" "$CACHE/python.tgz"
  tar -xzf "$CACHE/python.tgz" -C "$ROOT/iosApp/Frameworks"
fi
fetch "$YTDLP_URL" "$YTDLP_SHA" "$CACHE/yt-dlp"
fetch "$CERTIFI_URL" "$CERTIFI_SHA" "$CACHE/certifi.whl"

# yt-dlp's release file is a zipapp, certifi a wheel: unpack the packages the embedded interpreter imports.
rm -rf "$ROOT/iosApp/build/yt_dlp_root"
mkdir -p "$ROOT/iosApp/build/yt_dlp_root"
python3 - "$ROOT/iosApp/build/yt_dlp_root" "$CACHE/yt-dlp" "$CACHE/certifi.whl" << 'PY'
import sys, zipfile, pathlib
dest = pathlib.Path(sys.argv[1])
for src in sys.argv[2:]:
    with zipfile.ZipFile(src) as z:
        z.extractall(dest)
print("unpacked", dest)
PY
