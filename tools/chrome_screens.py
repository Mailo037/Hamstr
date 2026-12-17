"""Screenshots the Chrome extension's popup and YouTube MP4 picker for the release picture.

    python tools/chrome_screens.py [--out build/screens]

Needs Node with Playwright installed and a Playwright Chromium (the test machine
has both outside the repo). The extension is loaded from a copy in a temp folder,
so Chromium's generated files never land in chrome/. Writes chrome_popup.png and
chrome_video.png; python tools/render_release.py <out> builds the panel from them.
"""
import argparse
import glob
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parent.parent

JS = r"""
const fs = require('fs')
const os = require('os')
const path = require('path')
const crypto = require('crypto')
const { chromium } = require('playwright')

const extDir = process.env.HAMSTR_EXT_DIR
const outDir = process.env.HAMSTR_CHROME_SHOTS
const exe = process.env.HAMSTR_CHROME_EXE || undefined
// The unpacked extension's id comes from the key in its manifest.
const key = JSON.parse(fs.readFileSync(path.join(extDir, 'manifest.json'), 'utf8')).key
const digest = crypto.createHash('sha256').update(Buffer.from(key, 'base64')).digest()
const id = [...digest.subarray(0, 16)].map(b => String.fromCharCode(97 + (b >> 4)) + String.fromCharCode(97 + (b & 15))).join('')

;(async () => {
  const ctx = await chromium.launchPersistentContext('', {
    executablePath: exe,
    headless: true,
    args: ['--disable-extensions-except=' + extDir, '--load-extension=' + extDir]
  })
  try {
    fs.mkdirSync(outDir, { recursive: true })
    const popup = await ctx.newPage()
    await popup.setViewportSize({ width: 420, height: 760 })
    await popup.goto(`chrome-extension://${id}/popup.html`)
    await popup.fill('#link', 'https://youtu.be/aqz-KE-bpKQ')
    await popup.locator('body').screenshot({ path: path.join(outDir, 'chrome_popup.png') })

    const picker = await ctx.newPage()
    await picker.setViewportSize({ width: 600, height: 700 })
    await picker.goto(`chrome-extension://${id}/video.html#aqz-KE-bpKQ`)
    await picker.waitForSelector('#save:visible', { timeout: 35000 })
    await picker.locator('body').screenshot({ path: path.join(outDir, 'chrome_video.png') })
    console.log('ok')
  } finally {
    await ctx.close()
  }
})().catch(err => { console.error(err.message); process.exitCode = 1 })
"""


def chromium_exe():
    found = sorted(glob.glob(os.path.expandvars(
        r"%LOCALAPPDATA%/ms-playwright/chromium-*/chrome-win64/chrome.exe")))
    return found[-1] if found else ""


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=str(ROOT / "build/screens"))
    args = ap.parse_args()
    out = pathlib.Path(args.out).resolve()
    tmp = pathlib.Path(tempfile.mkdtemp(prefix="hamstr-chrome-"))
    try:
        ext = tmp / "chrome"
        shutil.copytree(ROOT / "chrome", ext, ignore=shutil.ignore_patterns("_metadata"))
        env = {**os.environ, "HAMSTR_EXT_DIR": str(ext), "HAMSTR_CHROME_SHOTS": str(out),
               "HAMSTR_CHROME_EXE": chromium_exe()}
        result = subprocess.run(["node"], input=JS, text=True, env=env, cwd=ROOT)
        if result.returncode:
            sys.exit("no screenshots: is Node with Playwright and a Chromium installed? (see the docstring)")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    main()
