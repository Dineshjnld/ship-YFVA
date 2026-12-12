"""Build and verify OmniDot and its isolated ADB result-selector APK."""

import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

from android_jars import android_jars, dex_compiler
from mobile_cert import ensure_certificate, CERT

ROOT = Path(__file__).resolve().parent
SDK = Path(
    os.environ.get("ANDROID_HOME")
    or os.environ.get("ANDROID_SDK_ROOT")
    or Path(os.environ.get("LOCALAPPDATA", str(Path.home()))) / "Android/Sdk"
)
JAR = SDK / "platforms/android-34/android.jar"
TOOLS = SDK / "build-tools/34.0.0"
OUTPUT = ROOT / "build"
EXE = ".exe" if os.name == "nt" else ""
SCRIPT = ".bat" if os.name == "nt" else ""


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)


def build(source, destination, signing_key, libraries=()):
    with tempfile.TemporaryDirectory() as directory:
        work = Path(directory)
        classes = work / "classes"
        classes.mkdir()
        resource_args = []
        if (source / "res").is_dir():
            ensure_certificate()
            shutil.copytree(source / "res", work / "res")
            (work / "res/raw").mkdir(exist_ok=True)
            shutil.copyfile(CERT, work / "res/raw/omnidot_bridge.crt")
            run(
                TOOLS / ("aapt2" + EXE),
                "compile",
                "--dir",
                work / "res",
                "-o",
                work / "res.zip",
            )
            resource_args = [work / "res.zip"]
        run(
            TOOLS / ("aapt2" + EXE),
            "link",
            "-I",
            JAR,
            "--manifest",
            source / "AndroidManifest.xml",
            "--java",
            work,
            "-o",
            work / "app.apk",
            *resource_args,
        )
        sources = [*(source / "java").rglob("*.java"), *work.rglob("R.java")]
        run(
            "javac",
            "-encoding",
            "UTF-8",
            "-source",
            "8",
            "-target",
            "8",
            "-classpath",
            os.pathsep.join(map(str, [JAR, *libraries])),
            "-d",
            classes,
            *sources,
        )
        run(
            "java",
            "-cp",
            dex_compiler(),
            "com.android.tools.r8.D8",
            "--lib",
            JAR,
            "--min-api",
            "26",
            "--output",
            work,
            *classes.rglob("*.class"),
            *libraries,
        )
        with zipfile.ZipFile(work / "app.apk", "a") as apk:
            for dex in work.glob("classes*.dex"):
                apk.write(dex, dex.name)
            for lib in libraries:
                with zipfile.ZipFile(lib) as archive:
                    for entry in archive.namelist():
                        if (
                            entry
                            == "META-INF/services/org.slf4j.spi.SLF4JServiceProvider"
                        ):
                            apk.writestr(entry, archive.read(entry))
                        if (
                            entry.startswith("META-INF/")
                            and Path(entry)
                            .name.upper()
                            .startswith(("LICENSE", "NOTICE"))
                            and not entry.endswith("/")
                        ):
                            apk.writestr(
                                "assets/licenses/" + lib.stem + "/" + Path(entry).name,
                                archive.read(entry),
                            )
        run(
            TOOLS / ("zipalign" + EXE),
            "-f",
            "4",
            work / "app.apk",
            work / "aligned.apk",
        )
        run(
            TOOLS / ("apksigner" + SCRIPT),
            "sign",
            "--ks",
            signing_key,
            "--ks-pass",
            "pass:android",
            "--out",
            work / "signed.apk",
            work / "aligned.apk",
        )
        run(TOOLS / ("apksigner" + SCRIPT), "verify", work / "signed.apk")
        shutil.copyfile(work / "signed.apk", destination)
    print(destination)


def main():
    OUTPUT.mkdir(exist_ok=True)
    key = OUTPUT / "local-debug.p12"
    if not key.exists():
        run(
            "keytool",
            "-genkeypair",
            "-keystore",
            key,
            "-storepass",
            "android",
            "-keypass",
            "android",
            "-alias",
            "debug",
            "-keyalg",
            "RSA",
            "-validity",
            "3650",
            "-dname",
            "CN=OmniDot Local Debug",
        )
    build(ROOT / "selector/src/main", OUTPUT / "OmniDotSelector.apk", key)
    build(ROOT / "app/src/main", OUTPUT / "OmniDot.apk", key, android_jars())
    shutil.copyfile(OUTPUT / "OmniDot.apk", OUTPUT / "omnidot-notes.apk")


if __name__ == "__main__":
    main()
