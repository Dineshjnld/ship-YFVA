import threading
import time

import pytest
from fastapi.testclient import TestClient
from . import main as m

operator = {"X-Operator-Key": "a" * 32}
webhook = {"X-OmniDot-Key": "b" * 32}
identity = {"conversation_id": "call1"}
proposal = dict(
    **identity, request_id="turn1", action="search_linkedin", query="Dinesh"
)
client = TestClient(m.app)


@pytest.fixture(autouse=True)
def setup(monkeypatch, tmp_path):
    monkeypatch.setenv("OMNIDOT_OPERATOR_KEY", "a" * 32)
    monkeypatch.setenv("OMNIDOT_WEBHOOK_KEY", "b" * 32)
    monkeypatch.setenv("OMNIDOT_DB", str(tmp_path / "audit.db"))
    monkeypatch.setattr(m.android, "discover_devices", lambda: ["fixture"])
    m.lease.__init__()
    for queue in m.requests.values():
        queue.clear()


def op(name, data):
    return client.post("/operator/" + name, json=data, headers=operator)


def tool(name, data):
    return client.post("/tools/" + name, json=data, headers=webhook)


def pair():
    assert op("pair", {"serial": "fixture"}).status_code == 200
    code = client.get("/operator/state", headers=operator).json()["pairing_code"]
    assert tool("pair_session", dict(**identity, pairing_code=code)).status_code == 200
    return code


def test_private_boundary():
    assert (
        TestClient(m.public).get("/operator/state", headers=operator).status_code == 404
    )
    assert client.get("/operator/state", headers=webhook).status_code == 401
    assert op("pair", {"serial": "unknown"}).status_code == 409
    assert tool("execute_android_task", proposal).status_code == 403


def test_replay_and_isolation():
    code = pair()
    assert tool("pair_session", dict(**identity, pairing_code=code)).status_code == 403
    first = tool("execute_android_task", proposal).json()
    assert first == tool("execute_android_task", proposal).json()
    assert (
        tool("execute_android_task", dict(proposal, query="other")).status_code == 409
    )
    assert (
        tool(
            "get_task_status", dict(conversation_id="other", task_id=first["id"])
        ).status_code
        == 403
    )
    assert (
        tool("execute_android_task", dict(proposal, action="read_sms")).status_code
        == 422
    )
    assert (
        tool("execute_android_task", dict(proposal, approved=True)).status_code == 422
    )


def test_approval_and_correction():
    pair()
    old = tool("execute_android_task", proposal).json()
    current = tool(
        "execute_android_task", dict(proposal, request_id="next", query="corrected")
    ).json()
    assert op("approve", {"id": old["id"]}).status_code == 409
    assert op("deny", {"id": current["id"]}).status_code == 200
    assert op("approve", {"id": current["id"]}).status_code == 409
    assert "corrected" not in str(
        client.get("/operator/state", headers=operator).json()["events"]
    )


def test_deadlines():
    pair()
    task = tool("execute_android_task", proposal).json()
    m.lease.tasks[task["id"]]["deadline"] = 0
    assert op("approve", {"id": task["id"]}).status_code == 409
    m.lease.expiry = 0
    assert tool("list_supported_apps", identity).status_code == 403


def test_false_completion(monkeypatch):
    pair()
    monkeypatch.setattr(
        m.android, "execute", lambda *args: {"status": "verified", "evidence": ""}
    )
    t = tool("execute_android_task", proposal).json()
    op("approve", {"id": t["id"]})
    for _ in range(100):
        if tool("get_task_status", identity).json()["status"] != "running":
            break
        time.sleep(0.005)
    assert tool("get_task_status", identity).json()["status"] == "failed"


def test_stop_race(monkeypatch):
    pair()
    started, resume, ended = (threading.Event() for _ in range(3))

    def execute(serial, action, query, location, cancelled):
        started.set()
        resume.wait(2)
        assert cancelled()
        ended.set()
        return {"status": "verified", "evidence": "late"}

    monkeypatch.setattr(m.android, "execute", execute)
    t = tool("execute_android_task", proposal).json()
    op("approve", {"id": t["id"]})
    assert started.wait(1)
    op("stop", {})
    resume.set()
    assert ended.wait(1)
    with m.device_lock:
        assert m.lease.tasks[t["id"]]["status"] == "cancelled"
    assert tool("get_task_status", identity).status_code == 403


def test_offline_output_needs_intent_evidence():
    from .fallback import grounded

    assert grounded("search_jobs", "Find jobs in Hyderabad")
    assert not grounded("search_jobs", "Transfer money")
    assert not grounded("read_sms", "Read SMS")


def test_offline_lease_cannot_be_claimed_by_phone(monkeypatch):
    op("pair", {"serial": "fixture"})
    code = m.lease.code
    monkeypatch.setattr(m.fallback, "classify", lambda _: "search_youtube")
    result = op(
        "local_proposal",
        dict(command="Search YouTube", query="science", request_id="offline"),
    )
    assert result.json()["status"] == "pending"
    assert tool("pair_session", dict(**identity, pairing_code=code)).status_code == 403


def test_untrusted_observation_stays_out_of_memory(monkeypatch):
    pair()
    observation = {
        "trust": "UNTRUSTED_SCREEN_CONTENT",
        "revision": "aaa",
        "visible_elements": 3,
    }
    monkeypatch.setattr(m.android, "screen_context", lambda *_: observation)
    assert tool("get_screen_context", identity).json() == observation
    assert not m.lease.topic and not m.lease.tasks


def test_scoped_fts_preferences():
    pair()
    assert (
        op(
            "save_preference", dict(name="search_topic", value="operating systems")
        ).status_code
        == 200
    )
    stored = op("inspect_preferences", dict(term="operating")).json()["items"]
    assert stored[0]["trust"] == "USER_APPROVED_MEMORY"
    assert (
        tool(
            "save_preference", dict(**identity, name="language", value="en")
        ).status_code
        == 404
    )
    op("pair", {"serial": "fixture"})
    assert op("inspect_preferences", {}).json()["items"] == []
    op("reset", {})
    with m.database() as conn:
        assert conn.execute("select count(*) from preferences").fetchone()[0] == 0


def test_hands_free_is_limited_and_reversible(monkeypatch):
    assert op("hands_free", {"enabled": True}).status_code == 409
    pair()
    monkeypatch.setattr(m, "start_task", lambda task: task.update(status="running"))
    assert tool("hands_free", dict(**identity, enabled=True)).status_code == 404
    assert op("hands_free", {"enabled": True}).status_code == 200
    opened = tool(
        "execute_android_task", dict(**identity, action="open_notes", request_id="open")
    )
    assert opened.json()["status"] == "running"
    assert op("hands_free", {"enabled": False}).status_code == 200
    assert tool("get_task_status", identity).json()["status"] == "cancelled"
    op("hands_free", {"enabled": True})
    note = tool(
        "execute_android_task",
        dict(
            **identity,
            action="create_note",
            query="Title",
            location="Body",
            request_id="write",
        ),
    )
    assert note.json()["status"] == "pending"
    op("stop", {})
    assert not m.lease.hands_free


def test_screen_tap_needs_observed_target_and_review(monkeypatch):
    pair()
    op("hands_free", {"enabled": True})
    args = dict(
        **identity, action="open_result", query="2", location="abc", request_id="tap"
    )
    assert tool("execute_android_task", args).status_code == 409
    screen = {
        "revision": "abc",
        "targets": [{"ordinal": 1, "role": "video"}, {"ordinal": 2, "role": "video"}],
    }
    monkeypatch.setattr(m.android, "screen_context", lambda *_: screen)
    assert tool("get_screen_context", identity).json() == screen
    assert tool("execute_android_task", dict(args, location="stale")).status_code == 409
    assert tool("execute_android_task", dict(args, query="3")).status_code == 409
    assert tool("execute_android_task", args).json()["status"] == "pending"
    assert (
        client.get("/operator/state", headers=operator).json()["pending"][0]["ordinal"]
        == 2
    )
    m.lease.observation = (m.clock() - 91, screen)
    assert (
        tool("execute_android_task", dict(args, request_id="late")).status_code == 409
    )


def test_switch_cannot_include_arbitrary_target():
    pair()
    assert (
        tool(
            "execute_android_task",
            dict(
                **identity,
                action="open_youtube",
                query="other-package",
                request_id="bad",
            ),
        ).status_code
        == 422
    )
    assert client.get("/operator/devices", headers=operator).json() == {
        "devices": ["fixture"]
    }
    assert (
        TestClient(m.public).get("/operator/devices", headers=operator).status_code
        == 404
    )


def test_old_browser_cannot_stop_new_session():
    pair()
    assert (
        client.post(
            "/operator/voice/end_session",
            headers=operator,
            json={"conversation_id": "old"},
        ).status_code
        == 403
    )
    assert not m.lease.stopped
    assert tool("end_session", identity).status_code == 404
    assert (
        client.post(
            "/operator/voice/end_session", headers=operator, json=identity
        ).status_code
        == 200
    )
    assert m.lease.stopped


def test_app_access_only_for_current_lease(monkeypatch):
    pair()
    monkeypatch.setattr(
        m.android, "foreground_package", lambda serial: "com.example.reader"
    )
    monkeypatch.setattr(m.android, "resolve_label", lambda package, serial: "Reader")
    monkeypatch.setattr(
        m.android, "allow_package", lambda package, serial, label: label
    )
    launch = dict(**identity, action="open_app", query="Reader", request_id="reader")
    assert tool("execute_android_task", launch).status_code == 403
    assert tool("allow_current", identity).status_code == 404
    assert op("allow_current", {}).json()["label"] == "Reader"
    assert tool("list_supported_apps", identity).json()["approved_apps"] == ["Reader"]
    assert tool("execute_android_task", launch).json()["status"] == "pending"
    op("stop", {})
    pair()
    assert tool("execute_android_task", launch).status_code == 403


def test_scroll_binding_and_tap_review(monkeypatch):
    pair()
    snapshot = {
        "revision": "1234567890abcdef",
        "controls": [{"ordinal": 2, "label": "Overview", "role": "tab"}],
    }
    monkeypatch.setattr(m.android, "screen_context", lambda *_: snapshot)
    monkeypatch.setattr(m, "start_task", lambda task: task.update(status="running"))
    op("hands_free", {"enabled": True})
    scroll = dict(**identity, action="scroll_down", request_id="scroll")
    first = tool("execute_android_task", scroll).json()
    assert first["status"] == "running"
    assert m.lease.tasks[first["id"]]["location"] == snapshot["revision"]
    assert tool("execute_android_task", scroll).json() == first
    tool("get_screen_context", identity)
    tap = dict(
        **identity,
        action="tap_visible",
        query="2",
        location=snapshot["revision"],
        request_id="tap",
    )
    assert (
        tool("execute_android_task", dict(tap, action="open_result")).status_code == 409
    )
    assert tool("execute_android_task", dict(tap, location="stale")).status_code == 409
    assert tool("execute_android_task", tap).json()["status"] == "pending"
    assert (
        client.get("/operator/state", headers=operator).json()["pending"][0][
            "target_label"
        ]
        == "Overview"
    )
