"""Single-owner, expiring device lease. Run one ASGI worker only."""

from collections import deque
from contextlib import contextmanager
from contextvars import ContextVar
import asyncio
import hashlib
import json
import os
import secrets
import sqlite3
import threading
import time
from pathlib import Path
from typing import Literal, get_args

from fastapi import FastAPI, HTTPException, Request
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, ConfigDict, Field, ValidationError

from . import android_engine as android
from . import fallback, preferences

ROOT = Path(__file__).resolve().parents[1]
app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
public = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
lock = threading.RLock()
device_lock = threading.Lock()
model_lock = threading.Lock()
Action = Literal[
    "search_linkedin",
    "search_jobs",
    "search_youtube",
    "create_note",
    "open_linkedin",
    "open_youtube",
    "open_notes",
    "open_result",
    "scroll_down",
    "scroll_up",
    "tap_visible",
    "open_app",
]
actions = get_args(Action)
SEARCH = frozenset(("search_linkedin", "search_jobs", "search_youtube"))
OPEN_APP = frozenset(("open_linkedin", "open_youtube", "open_notes"))
SCROLL = {"scroll_down", "scroll_up"}
TAPS = {"tap_visible", "open_result"}
HANDS_FREE = SEARCH | OPEN_APP | SCROLL | {"open_app"}
mobile_serial = ContextVar("omnidot_mobile_serial", default=None)
clock = time.monotonic


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class Conversation(Strict):
    conversation_id: str = Field(
        min_length=1, max_length=128, pattern=r"^[a-zA-Z0-9_-]+$"
    )


class Pair(Conversation):
    pairing_code: str = Field(pattern=r"^[0-9]{8}$")


class Proposal(Conversation):
    action: Action
    query: str = Field(default="", max_length=180)
    location: str = Field(default="", max_length=300)
    request_id: str = Field(min_length=1, max_length=100)


class Lookup(Conversation):
    task_id: str | None = Field(default=None, max_length=100)


class LocalRequest(Strict):
    command: str = Field(min_length=1, max_length=240)
    query: str = Field(min_length=1, max_length=120)
    location: str = Field(default="", max_length=300)
    request_id: str = Field(min_length=1, max_length=100)


class Serial(Strict):
    serial: str = Field(min_length=1, max_length=128)


class ResumeContext(Strict):
    topic: str = Field(min_length=1, max_length=120)
    text: str = Field(min_length=1, max_length=600)


class ResumeTopic(Strict):
    topic: str = Field(min_length=1, max_length=120)


class HandsFree(Strict):
    enabled: bool


class SessionToggle(Conversation):
    enabled: bool


class SessionDecision(Conversation):
    task_id: str = Field(min_length=1, max_length=100)


class Decision(Strict):
    id: str = Field(min_length=1, max_length=100)


class Lease:
    def __init__(self):
        self.device = self.session = self.code = self.topic = None
        self.expiry = self.code_expiry = 0.0
        self.generation = secrets.token_hex(16)
        self.stopped = False
        self.topic_source = None
        self.shared_context = None
        self.apps = {}
        self.hands_free = False
        self.observation = None
        self.tasks = {}
        self.requests = {}
        self.fallback_count = 0


lease = Lease()
requests = {"operator": deque(), "webhook": deque(), "pair": deque()}


@contextmanager
def database():
    path = Path(os.environ.get("OMNIDOT_DB", str(ROOT / ".local" / "audit.db")))
    path.parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(path)
    try:
        with conn:
            conn.execute("CREATE TABLE IF NOT EXISTS audit (at INTEGER, message TEXT)")
            yield conn
    finally:
        conn.close()


def event(message):
    with database() as conn:
        conn.execute(
            "INSERT INTO audit VALUES (?,?)", (int(time.time() * 1000), message)
        )
        conn.execute(
            "DELETE FROM audit WHERE rowid <= (SELECT max(rowid)-200 FROM audit) OR at < ?",
            (int((time.time() - 86400) * 1000),),
        )


def stop():
    android.revoke_packages()
    lease.apps.clear()
    lease.stopped = True
    lease.hands_free = False
    lease.shared_context = None
    lease.observation = None
    lease.code = lease.topic = lease.topic_source = None
    for task in lease.tasks.values():
        if task["status"] in ("pending", "running"):
            task["status"] = "cancelled"


def refresh():
    bound_serial = mobile_serial.get()
    if (
        bound_serial
        and lease.device
        and lease.device != bound_serial
        and clock() < lease.expiry
    ):
        raise HTTPException(403, "Another device owns the active lease")
    if lease.device and clock() >= lease.expiry:
        stop()
        lease.__init__()
    if clock() >= lease.code_expiry:
        lease.code = None
    for task in lease.tasks.values():
        if task["status"] == "pending" and clock() >= task["deadline"]:
            task["status"] = "expired"


def limit(name, maximum):
    window = requests[name]
    now = clock()
    while window and now - window[0] >= 60:
        window.popleft()
    if len(window) >= maximum:
        raise HTTPException(429, "Request limit reached")
    window.append(now)


async def payload(req, channel):
    header, var = {
        "operator": ("x-operator-key", "OMNIDOT_OPERATOR_KEY"),
        "webhook": ("x-omnidot-key", "OMNIDOT_WEBHOOK_KEY"),
    }[channel]
    bound = req.scope.get("omnidot_mobile_serial")
    mobile_serial.set(bound)
    if bound and channel != "operator":
        raise HTTPException(403, "Mobile operator endpoint required")
    secret = "native-console" if bound else os.environ.get(var, "")
    if (not bound and len(secret) < 32) or not secrets.compare_digest(
        req.headers.get(header, "").encode(), secret.encode()
    ):
        raise HTTPException(401, "Authentication required")
    with lock:
        limit(channel, 240)
    if req.method == "GET":
        return {}
    raw = bytearray()
    async for chunk in req.stream():
        raw.extend(chunk)
        if len(raw) > 4096:
            raise HTTPException(413, "Request too large")
    try:
        return json.loads(raw)
    except (ValueError, UnicodeError):
        raise HTTPException(400, "Expected JSON")


def parse(schema, data):
    try:
        return schema.model_validate(data)
    except ValidationError:
        raise HTTPException(422, "Invalid fields for this operation")


def view(t):
    return {key: t[key] for key in ("id", "action", "status", "evidence", "latency_ms")}


def run(task, serial):
    started = clock()

    def cancelled():
        with lock:
            refresh()
            return (
                lease.tasks.get(task["id"]) is not task
                or task["status"] != "running"
                or clock() - started > 60
            )

    with device_lock:
        if cancelled():
            with lock:
                if task["status"] == "running":
                    task["status"] = "expired"
            return
        try:
            result = android.execute(
                serial, task["action"], task["query"], task["location"], cancelled
            )
        except Exception:
            result = {"status": "failed", "evidence": "Device execution unavailable"}
        with lock:
            refresh()
            if lease.tasks.get(task["id"]) is not task or task["status"] != "running":
                return
            status = result.get("status")
            status = (
                status if status in ("verified", "blocked", "cancelled") else "failed"
            )
            if status == "verified" and (
                not result.get("evidence") or clock() - started > 60
            ):
                status = "failed"
            task.update(
                status=status,
                evidence=result.get("evidence", "")
                if status != "failed"
                else "Outcome could not be verified",
                latency_ms=round((clock() - started) * 1000),
            )
            if status == "verified" and task["action"] in SEARCH:
                lease.topic = task["query"]
                lease.topic_source = "VERIFIED_TOOL_METADATA"
            event(task["action"] + " - " + status)


@public.post("/tools/{name}")
@app.post("/tools/{name}")
async def tool(name: str, request: Request):
    return await handle_tool(name, await payload(request, "webhook"))


@app.post("/operator/voice/{name}")
async def browser_tool(name: str, request: Request):
    data = await payload(request, "operator")
    controls = {
        "end_session": Conversation,
        "set_hands_free": SessionToggle,
        "approve_task": SessionDecision,
        "deny_task": SessionDecision,
    }
    if name in controls:
        args = parse(controls[name], data)
        with lock:
            refresh()
            if args.conversation_id != lease.session or lease.stopped:
                raise HTTPException(403, "Session changed")
            if name == "end_session":
                stop()
                event("Voice session ended")
                return {"status": "stopped"}
            if name == "set_hands_free":
                set_hands_free(args.enabled)
            else:
                decide(args.task_id, "approve" if name == "approve_task" else "deny")
            return {"status": "ok"}
    return await handle_tool(name, data)


async def handle_tool(name: str, data):
    schemas = {
        "pair_session": Pair,
        "execute_android_task": Proposal,
        "request_user_approval": Proposal,
        "cancel_task": Lookup,
        "get_task_status": Lookup,
        "get_screen_context": Conversation,
        "list_supported_apps": Conversation,
    }
    if name not in schemas:
        event("Tool blocked: operation outside allowlist")
        raise HTTPException(404)
    if name == "get_screen_context":
        return await observe(parse(Conversation, data).conversation_id)
    with lock:
        refresh()
        try:
            args = parse(schemas[name], data)
        except HTTPException:
            event("Tool blocked: invalid operation or arguments")
            raise
        if name == "pair_session":
            limit("pair", 6)
            if not lease.code or not secrets.compare_digest(
                lease.code, args.pairing_code
            ):
                raise HTTPException(403, "Invalid or expired pairing code")
            lease.session, lease.code = args.conversation_id, None
            event("Voice session paired")
            return {"status": "paired"}
        if lease.stopped or args.conversation_id != lease.session:
            raise HTTPException(403, "Pair an active session")
        if name == "list_supported_apps":
            return {
                "actions": actions,
                "approved_apps": list(lease.apps.values()),
                **(
                    {"saved_context": lease.shared_context}
                    if lease.shared_context
                    else {}
                ),
            }
        if name in ("cancel_task", "get_task_status"):
            task = (
                lease.tasks.get(args.task_id)
                if args.task_id
                else next(reversed(lease.tasks.values()), None)
            )
            if not task:
                raise HTTPException(404, "No matching task")
            if name == "cancel_task" and task["status"] in ("running", "pending"):
                task["status"] = "cancelled"
                event("Task cancelled by caller")
            return view(task)
        if args.action not in SCROLL or args.request_id in lease.requests:
            return propose(args)
        generation = lease.generation
        previous = tuple(lease.tasks)
    screen = await observe(args.conversation_id)
    with lock:
        refresh()
        if (
            lease.stopped
            or generation != lease.generation
            or previous != tuple(lease.tasks)
        ):
            raise HTTPException(409, "Session or task changed")
        return propose(args, screen)


def read_device(generation, operation, *args):
    # Android runs one selector instrumentation at a time. Never interrupt an
    # in-flight click with a dashboard refresh.
    if not device_lock.acquire(timeout=1.5):
        raise android.DeviceError("Device is busy")
    try:
        with lock:
            refresh()
            if lease.stopped or lease.generation != generation:
                raise HTTPException(409, "Session changed")
        return operation(*args)
    finally:
        device_lock.release()


async def observe(conversation_id=None):
    with lock:
        refresh()
        if (
            not lease.device
            or lease.stopped
            or (conversation_id is not None and conversation_id != lease.session)
        ):
            raise HTTPException(403, "Select and pair an active device")
        serial, generation = lease.device, lease.generation
    try:
        observation = await asyncio.to_thread(
            read_device,
            generation,
            android.screen_context,
            serial,
            [*android.PACKAGES.values(), *lease.apps],
        )
    except android.Blocked:
        event("Observation blocked: private or out-of-scope screen")
        raise HTTPException(403, "Current application outside session permissions")
    except android.DeviceError:
        raise HTTPException(409, "Screen observation unavailable")
    with lock:
        refresh()
        if lease.stopped or lease.generation != generation:
            raise HTTPException(403, "Session changed")
        lease.observation = (clock(), observation)
        return observation


def start_task(task):
    task["status"] = "running"
    threading.Thread(target=run, args=(task, lease.device), daemon=True).start()


def propose(args, scroll_screen=None):
    digest = hashlib.sha256(args.model_dump_json().encode()).digest()
    if args.request_id in lease.requests:
        prior, tid = lease.requests[args.request_id]
        if prior != digest:
            raise HTTPException(409, "Request ID already used")
        return view(lease.tasks[tid])
    if len(lease.tasks) >= 100:
        raise HTTPException(429, "Session task budget reached")
    query = args.query.strip()
    if args.action in SEARCH:
        query = query or lease.topic
    location = args.location
    target_label = ""
    if args.action in SCROLL:
        if query or location or not scroll_screen:
            raise HTTPException(422, "Scroll accepts no arguments")
        location = scroll_screen["revision"]
    elif args.action == "open_app":
        matching = [
            label
            for label in lease.apps.values()
            if label.casefold() == query.casefold()
        ]
        if len(matching) != 1 or location:
            raise HTTPException(403, "Allow this app from the floating controls first")
        query = matching[0]
    elif args.action in OPEN_APP:
        if query or args.location:
            raise HTTPException(422, "App switches do not accept arguments")
    elif args.action in TAPS:
        if not lease.observation:
            raise HTTPException(409, "Observe the current search results first")
        observed_at, screen = lease.observation
        section = "controls" if args.action == "tap_visible" else "targets"
        ordinals = {
            str(target["ordinal"]): target for target in screen.get(section, [])
        }
        target_label = ordinals.get(query, {}).get("label", "")
        if (
            clock() - observed_at >= 90
            or args.location != screen["revision"]
            or query not in ordinals
        ):
            raise HTTPException(409, "Result or screen changed. Observe again.")
    elif not query or (
        args.action in ("create_note", "search_jobs") and not args.location.strip()
    ):
        raise HTTPException(422, "Clarify the requested text or location")
    if args.action in ("search_linkedin", "search_youtube") and args.location:
        raise HTTPException(422, "Unexpected location for this search")
    for old in lease.tasks.values():
        if old["status"] in ("pending", "running"):
            old["status"] = "cancelled"
    tid = secrets.token_hex(12)
    task = dict(
        id=tid,
        action=args.action,
        query=query,
        location=location,
        target_label=target_label,
        status="pending",
        deadline=(observed_at + 90 if args.action in TAPS else clock() + 90),
        evidence="",
        latency_ms=None,
    )
    lease.tasks[tid] = task
    lease.requests[args.request_id] = digest, tid
    if lease.hands_free and lease.session and args.action in HANDS_FREE:
        task["hands_free"] = True
        event(args.action + " - authorized by hands-free session")
        start_task(task)
    else:
        event(args.action + " - approval requested")
    return view(task)


def set_hands_free(enabled):
    if not lease.session or lease.stopped:
        raise HTTPException(409, "Pair a conversation first")
    lease.hands_free = enabled
    if not enabled:
        for active in lease.tasks.values():
            if active.get("hands_free") and active["status"] == "running":
                active["status"] = "cancelled"
    event(
        "Hands-free app opening and search enabled"
        if enabled
        else "Hands-free access revoked"
    )


def decide(task_id, name):
    task = lease.tasks.get(task_id)
    if not task or task["status"] != "pending":
        raise HTTPException(409, "Proposal expired or already resolved")
    task["status"] = "running" if name == "approve" else "blocked"
    event(task["action"] + " - " + name)
    if name == "approve":
        start_task(task)


@app.api_route("/operator/{name}", methods=["GET", "POST"])
async def operator(name: str, request: Request):
    data = await payload(request, "operator")
    if name == "allow_current" and request.method == "POST":
        args = parse(Conversation if data else Strict, data)
        with lock:
            refresh()
            if isinstance(args, Conversation) and args.conversation_id != lease.session:
                raise HTTPException(403, "Session changed")
            if not lease.device or lease.stopped:
                raise HTTPException(409, "Pair your phone first")
            generation, serial = lease.generation, lease.device
        try:
            package = await asyncio.to_thread(android.foreground_package, serial)
            verified_label = await asyncio.to_thread(
                read_device, generation, android.resolve_label, package, serial
            )
            with lock:
                refresh()
                if lease.stopped or generation != lease.generation:
                    raise HTTPException(409, "Session changed")
                label = android.allow_package(package, serial, label=verified_label)
                lease.apps[package] = label
                event("Operator approved foreground application for this session")
                return {"package": package, "label": label}
        except android.DeviceError:
            raise HTTPException(403, "This screen cannot be authorized")
    if name == "screen" and request.method == "POST":
        parse(Strict, data)
        return await observe()
    devices = []
    if (name == "pair" and request.method == "POST") or (
        name == "devices" and request.method == "GET"
    ):
        try:
            devices = await asyncio.to_thread(android.discover_devices)
        except android.DeviceError:
            raise HTTPException(409, "ADB is unavailable")
    if name == "devices" and request.method == "GET":
        bound = mobile_serial.get()
        return {"devices": [d for d in devices if not bound or d == bound]}
    if name == "local_proposal" and request.method == "POST":
        args = parse(LocalRequest, data)
        with lock:
            refresh()
            if not lease.device or lease.stopped:
                raise HTTPException(409, "Select an authorized device first")
            if lease.session:
                raise HTTPException(409, "Offline mode requires a fresh device lease")
            generation = lease.generation
        if not model_lock.acquire(blocking=False):
            raise HTTPException(429, "Local model busy")
        try:
            with lock:
                if lease.generation != generation or lease.stopped or lease.session:
                    raise HTTPException(409, "Session changed")
                lease.fallback_count += 1
            action = await asyncio.to_thread(fallback.classify, args.command)
        finally:
            model_lock.release()
        with lock:
            refresh()
            if lease.generation != generation or lease.stopped or lease.session:
                raise HTTPException(409, "Session changed")
            event("Offline classifier invoked")
            if action not in actions:
                raise HTTPException(422, "Clarify the requested action")
            lease.code = (
                None  # Offline lease cannot subsequently be claimed by a caller.
            )
            return propose(
                Proposal(
                    conversation_id="local",
                    action=action,
                    query=args.query,
                    location=args.location,
                    request_id=args.request_id,
                )
            )
    with lock:
        refresh()
        if request.method == "GET" and name in ("state", "events"):
            with database() as conn:
                rows = conn.execute(
                    "SELECT at,message FROM audit WHERE at >= ? ORDER BY rowid DESC LIMIT 40",
                    (int((time.time() - 86400) * 1000),),
                ).fetchall()
            state = dict(
                topic=lease.topic,
                topic_source=lease.topic_source,
                hands_free=lease.hands_free,
                fallback_count=lease.fallback_count,
                device=lease.device,
                session=lease.session,
                stopped=lease.stopped,
                permissions=list(actions) if lease.device and not lease.stopped else [],
                pairing_code=lease.code,
                tasks=[view(t) for t in reversed(lease.tasks.values())],
                pending=[
                    {
                        **{k: t[k] for k in ("id", "action", "query", "location")},
                        **(
                            {
                                "ordinal": int(t["query"]),
                                "target_label": t["target_label"],
                                "screen_revision": t["location"],
                            }
                            if t["action"] in TAPS
                            else {}
                        ),
                    }
                    for t in lease.tasks.values()
                    if t["status"] == "pending"
                ],
                events=[dict(at=a, message=m) for a, m in rows],
            )
            return (
                {"type": "STATE_SNAPSHOT", "snapshot": state}
                if name == "events"
                else state
            )
        if request.method != "POST":
            raise HTTPException(405)
        if name == "pair":
            serial = parse(Serial, data).serial
            if (
                mobile_serial.get() and serial != mobile_serial.get()
            ) or serial not in devices:
                raise HTTPException(
                    409, "Serial must match an authorized Android device"
                )
            stop()
            lease.__init__()
            lease.device, lease.expiry = serial, clock() + 900
            lease.code, lease.code_expiry = (
                f"{secrets.randbelow(100000000):08d}",
                clock() + 120,
            )
            event("Device selected - pairing window opened")
        elif name in ("save_preference", "inspect_preferences", "forget_preferences"):
            if lease.stopped or not lease.device:
                raise HTTPException(403, "Select an active device lease")
            with database() as conn:
                if name == "save_preference":
                    item = parse(preferences.Preference, data)
                    preferences.save(
                        conn, lease.generation, item, max(0, lease.expiry - clock())
                    )
                elif name == "inspect_preferences":
                    query = parse(preferences.Search, data)
                    return {
                        "items": preferences.retrieve(
                            conn, lease.generation, query.term
                        )
                    }
                else:
                    parse(Strict, data)
                    preferences.delete(conn, lease.generation)
        elif name in ("resume_topic", "resume_context"):
            if not lease.device or lease.stopped:
                raise HTTPException(409, "Select this phone in Device & access first")
            item = parse(
                ResumeContext if name == "resume_context" else ResumeTopic, data
            )
            topic = item.topic.strip()
            if not topic or not topic.isprintable():
                raise HTTPException(422, "Choose a short, single-line search topic")
            lease.topic, lease.topic_source = topic, "USER_APPROVED_MEMORY"
            if name == "resume_context":
                lease.shared_context = {
                    "text": item.text,
                    "trust": "USER_APPROVED_MEMORY",
                    "scope": "current_lease",
                }
            event("Saved context resumed by operator")
        elif name == "hands_free":
            set_hands_free(parse(HandsFree, data).enabled)
        elif name in ("approve", "deny"):
            decide(parse(Decision, data).id, name)
        elif name in ("stop", "reset"):
            parse(Strict, data)
            stop()
            if name == "reset":
                lease.__init__()
                with database() as conn:
                    conn.execute("DELETE FROM audit")
                    preferences.delete(conn)
            else:
                event("Emergency stop engaged")
        else:
            raise HTTPException(404)
        return {"status": "ok"}


@app.middleware("http")
async def private_headers(request, call_next):
    response = await call_next(request)
    response.headers["Cache-Control"] = "no-store"
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["Referrer-Policy"] = "no-referrer"
    return response


if (ROOT / "frontend/dist").is_dir():
    app.mount(
        "/", StaticFiles(directory=ROOT / "frontend/dist", html=True), name="dashboard"
    )
