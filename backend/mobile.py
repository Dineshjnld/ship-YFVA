"""Private TLS-only Android entry point. A pinned app uses its own enrollment key."""

from hashlib import sha256
import json
from pathlib import Path
import secrets
from http.cookies import SimpleCookie
from starlette.responses import PlainTextResponse

from .main import ROOT, app

ENROLLMENT = ROOT / ".local/mobile/enrollment.json"


async def mobile(scope, receive, send):
    if scope["type"] == "lifespan":
        return await app(scope, receive, send)
    if scope["type"] != "http":
        return
    path = scope["path"]
    headers = dict(scope["headers"])
    cookie = SimpleCookie()
    try:
        cookie.load(headers.get(b"cookie", b"").decode("ascii"))
        token = cookie["__Host-omnidot"].value
        enrolled = json.loads(ENROLLMENT.read_text(encoding="utf-8"))
        valid = scope.get("scheme") == "https" and secrets.compare_digest(
            sha256(token.encode()).hexdigest(), enrolled["digest"]
        )
    except (KeyError, ValueError, UnicodeError, OSError):
        valid = False
    if not valid or path.startswith("/tools/"):
        return await PlainTextResponse(
            "Link the phone to this laptop to use the live console.", status_code=403
        )(scope, receive, send)
    origin = headers.get(b"origin")
    if origin and origin != b"https://localhost:8767":
        return await PlainTextResponse("Origin denied.", status_code=403)(
            scope, receive, send
        )
    scope["omnidot_mobile_serial"] = enrolled["serial"]
    return await app(scope, receive, send)
