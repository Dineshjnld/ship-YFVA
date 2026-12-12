"""Pinned Maven artifacts for the foreground voice transport."""

from hashlib import sha256
from urllib.request import urlopen
from pathlib import Path

ARTIFACTS = {
    "org/java-websocket/Java-WebSocket/1.6.0/Java-WebSocket-1.6.0.jar": "eae29213e4f16515639c28957200f011b3967fffcada1962cf0255d24919c22f",
    "org/slf4j/slf4j-api/2.0.13/slf4j-api-2.0.13.jar": "e7c2a48e8515ba1f49fa637d57b4e2f590b3f5bd97407ac699c3aa5efb1204a9",
    "org/slf4j/slf4j-nop/2.0.13/slf4j-nop-2.0.13.jar": "8962a107b4a8bdf80b6c17e470cd3614ad3329643833ff5cf0c60c7dce9deaac",
}


def android_jars():
    cache = Path(__file__).resolve().parents[1] / ".local/android-jars"
    cache.mkdir(parents=True, exist_ok=True)
    jars = []
    for artifact, digest in ARTIFACTS.items():
        jar = cache / Path(artifact).name
        if not jar.is_file() or sha256(jar.read_bytes()).hexdigest() != digest:
            with urlopen(
                "https://repo.maven.apache.org/maven2/" + artifact, timeout=30
            ) as response:
                content = response.read()
            if sha256(content).hexdigest() != digest:
                raise ValueError("Maven artifact checksum mismatch")
            jar.write_bytes(content)
        jars.append(jar)
    return jars


def dex_compiler():
    """SDK 34's bundled D8 cannot translate the pinned SLF4J enum metadata."""
    jar = Path(__file__).resolve().parents[1] / ".local/android-jars/r8-8.7.18.jar"
    digest = "58366f77067207c39a17d469de7b05701d2877212a9c55201bcb0af43e59e903"
    if not jar.is_file() or sha256(jar.read_bytes()).hexdigest() != digest:
        url = "https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.7.18/r8-8.7.18.jar"
        with urlopen(url, timeout=60) as response:
            raw = response.read()
        if sha256(raw).hexdigest() != digest:
            raise ValueError("D8 checksum mismatch")
        jar.parent.mkdir(parents=True, exist_ok=True)
        jar.write_bytes(raw)
    return jar
