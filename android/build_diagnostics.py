"""Build the separate mic-free network probe; run the normal APK build once first."""
from build import OUTPUT, ROOT, build
from android_jars import android_jars

if __name__ == "__main__":
    key = OUTPUT / "local-debug.p12"
    if not key.is_file():
        raise SystemExit("Run android/build.py first to create the local signing key.")
    build(ROOT / "diagnostics/src/main", OUTPUT / "OmniDotDiagnostics.apk", key, android_jars())
