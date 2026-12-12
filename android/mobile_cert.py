"""Create one host-specific TLS certificate. Only its public certificate enters the APK."""

import os
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]
DIR = ROOT / ".local/mobile"
CERT = DIR / "bridge.crt"
KEY = DIR / "bridge.key"


def ensure_certificate():
    DIR.mkdir(parents=True, exist_ok=True)
    if CERT.is_file() and KEY.is_file():
        return
    if CERT.exists() or KEY.exists():
        raise RuntimeError(
            "Incomplete mobile TLS keypair; recover both files or provision a new pair."
        )
    openssl = shutil.which("openssl") or str(
        Path(os.environ.get("ProgramFiles", "C:/Program Files"))
        / "Git/usr/bin/openssl.exe"
    )
    subprocess.run(
        [
            openssl,
            "req",
            "-x509",
            "-newkey",
            "rsa:2048",
            "-nodes",
            "-days",
            "365",
            "-subj",
            "/CN=OmniDot USB bridge",
            "-addext",
            "subjectAltName=DNS:localhost,IP:127.0.0.1",
            "-addext",
            "basicConstraints=critical,CA:TRUE",
            "-addext",
            "extendedKeyUsage=serverAuth",
            "-keyout",
            str(KEY),
            "-out",
            str(CERT),
        ],
        check=True,
        capture_output=True,
    )
    KEY.chmod(0o600)
