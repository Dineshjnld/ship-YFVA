"""Link one authorized USB Android app to this laptop without printing its credential."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from backend.android_engine import discover_devices, _adb
from backend.mobile import ENROLLMENT


def link(serial, install):
    if serial not in discover_devices():
        raise SystemExit("Select an authorized USB device.")
    adb = [_adb(), "-H", "127.0.0.1", "-P", "5037", "-s", serial]
    if install:
        subprocess.run(
            [*adb, "install", "-r", str(ROOT / "android/build/OmniDotSelector.apk")],
            check=True,
        )
        subprocess.run(
            [*adb, "install", "-r", str(ROOT / "android/build/OmniDot.apk")], check=True
        )
    subprocess.run(
        [*adb, "reverse", "tcp:8767", "tcp:8767"], check=True, capture_output=True
    )
    token = secrets.token_hex(32)
    # Pass the short enrollment message over ADB stdin, outside host command-line listings.
    command = (
        "am start -W -n ai.omnidot.notes/.LinkActivity --es link " + token + "\nexit\n"
    )
    result = subprocess.run(
        [*adb, "shell", "-T"],
        input=command,
        text=True,
        capture_output=True,
        timeout=20,
        check=True,
    )
    if "Status: ok" not in result.stdout or "Exception" in result.stdout:
        raise SystemExit(
            "Phone enrollment activity did not launch. Unlock the phone and install the matching APK."
        )
    ENROLLMENT.parent.mkdir(parents=True, exist_ok=True)
    temporary = ENROLLMENT.with_suffix(".tmp")
    temporary.write_text(
        json.dumps(
            {"serial": serial, "digest": hashlib.sha256(token.encode()).hexdigest()}
        ),
        encoding="utf-8",
    )
    os.replace(temporary, ENROLLMENT)
    subprocess.run(
        [*adb, "shell", "am", "start", "-n", "ai.omnidot.notes/.NotesActivity"],
        check=True,
        capture_output=True,
    )
    print("Linked the selected phone and opened OmniDot.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    parser.add_argument("--install", action="store_true")
    args = parser.parse_args()
    link(args.serial, args.install)
