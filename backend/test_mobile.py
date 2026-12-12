import hashlib
import json
from fastapi.testclient import TestClient
from . import mobile as bridge
from . import main
from .test_gateway import setup


def test_mobile_enrollment_is_scoped(tmp_path, monkeypatch):
    path = tmp_path / "mobile.json"
    token = "a" * 64
    path.write_text(
        json.dumps(
            {"serial": "fixture", "digest": hashlib.sha256(token.encode()).hexdigest()}
        )
    )
    monkeypatch.setattr(bridge, "ENROLLMENT", path)
    client = TestClient(bridge.mobile, base_url="https://localhost:8767")
    headers = {"X-Operator-Key": "native-console"}
    assert client.get("/operator/state", headers=headers).status_code == 403
    client.cookies.set("__Host-omnidot", token)
    assert client.get("/operator/state", headers=headers).status_code == 200
    assert (
        client.post(
            "/operator/reset",
            headers=dict(headers, Origin="https://example.org"),
            json={},
        ).status_code
        == 403
    )
    assert client.post("/tools/get_task_status", json={}).status_code == 403
    monkeypatch.setattr(
        main.android, "discover_devices", lambda: ["fixture", "different"]
    )
    assert client.get("/operator/devices", headers=headers).json() == {
        "devices": ["fixture"]
    }
    assert (
        client.post(
            "/operator/pair", headers=headers, json={"serial": "different"}
        ).status_code
        == 409
    )
    assert (
        client.post(
            "/operator/pair", headers=headers, json={"serial": "fixture"}
        ).status_code
        == 200
    )
    assert (
        client.post(
            "/operator/resume_topic",
            headers=headers,
            json={"topic": "operating systems"},
        ).status_code
        == 200
    )
    assert (
        client.get("/operator/state", headers=headers).json()["topic_source"]
        == "USER_APPROVED_MEMORY"
    )
    main.lease.device = "different"
    assert client.get("/operator/state", headers=headers).status_code == 403
