"""Fails when the release APK contains debug-only code. Run after assembleRelease."""

import sys
import zipfile
from pathlib import Path

APK = Path(__file__).resolve().parent.parent / "app/build/outputs/apk/release/app-release.apk"
DEBUG_ONLY = [b"WavFeedRecorder", b"debug/feed.wav"]

with zipfile.ZipFile(APK) as apk:
    code = b"".join(apk.read(name) for name in apk.namelist() if name.endswith(".dex"))
found = [marker.decode() for marker in DEBUG_ONLY if marker in code]
if found:
    sys.exit(f"{APK.name} contains debug-only code: {', '.join(found)}")
print(f"{APK.name} has no debug-only code")
