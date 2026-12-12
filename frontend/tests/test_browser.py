"""Exercise a built console against an isolated local gateway using Microsoft Edge."""
import os
from pathlib import Path
import secrets
import socket
import subprocess
import sys
import tempfile
import time
import urllib.request

from playwright.sync_api import expect, sync_playwright

ROOT = Path(__file__).resolve().parents[2]


def check_proposal_controls(browser, url):
    """UI contract test with synthetic snapshots. No Android, voice or model I/O."""
    page = browser.new_page()
    page.add_init_script("""
        Object.defineProperty(navigator.mediaDevices, 'getUserMedia', {
          value: () => Promise.reject(new DOMException('Test denies capture', 'NotAllowedError'))
        });
    """)
    page.route("https://**/*", lambda route: route.abort())
    page.route_web_socket("wss://**/*", lambda websocket: websocket.close())
    pending = {"id": "demo-test", "action": "search_jobs", "query": "AI engineer", "location": "Hyderabad"}
    state = {"device": None, "session": None, "tasks": [], "pending": [],
             "permissions": [], "pairing_code": None, "events": [], "stopped": False}
    seen = []
    memory = {}
    screen = {"package": "com.google.android.youtube", "revision": "b726d", "visible_elements": 9,
              "screen_kind": "search_results", "targets": [{"ordinal": 2, "role": "video_result"}]}

    def gateway(route):
        request = route.request
        name = request.url.rsplit("/", 1)[-1]
        assert request.headers["x-operator-key"] == "test-key"
        if name == "events":
            route.fulfill(json={"type": "STATE_SNAPSHOT", "snapshot": state})
            return
        if name == "devices":
            assert request.method == "GET"
            route.fulfill(json={"devices": ["test-serial"]})
            return
        body = request.post_data_json
        if name == "screen":
            assert request.method == "POST" and body == {}
            route.fulfill(json=screen)
            return
        if name == "pair":
            assert body == {"serial": "test-serial"}
            state.update(device="test-serial", pairing_code="12345678", permissions=["search_jobs"])
        elif name == "local_proposal":
            assert body["command"] == "Find jobs" and body["query"] == pending["query"]
            assert body["location"] == pending["location"] and body["request_id"]
            state["pending"] = [pending]
        elif name in {"approve", "deny"}:
            assert body == {"id": pending["id"]}
            state["pending"] = []
        elif name == "save_preference":
            memory[body["name"]] = body["value"]
        elif name == "inspect_preferences":
            route.fulfill(json={"items": [{"name": k, "value": v} for k, v in memory.items()]})
            return
        elif name == "forget_preferences":
            memory.clear()
        elif name == "hands_free":
            assert isinstance(body["enabled"], bool) and state["session"]
            state["hands_free"] = body["enabled"]
        else:
            raise AssertionError(name)
        seen.append(name)
        route.fulfill(json={"status": "ok"})

    page.route("**/operator/**", gateway)
    page.goto(url)
    page.get_by_label("Operator key").fill("test-key")
    page.get_by_role("button", name="Connect console").click()
    page.get_by_role("button", name="Device & access").click()
    expect(page.get_by_label("Detected devices")).to_have_value("test-serial")
    expect(page.get_by_label("ADB serial")).to_have_value("test-serial")
    page.get_by_role("button", name="Pair device").click()
    expect(page.get_by_text("12345678", exact=True)).to_be_visible()
    page.get_by_role("button", name="Overview").click()
    page.get_by_role("button", name="Refresh screen").click()
    expect(page.get_by_text("b726d", exact=True)).to_be_visible()
    expect(page.get_by_text("#2 · video result", exact=True)).to_be_visible()
    page.get_by_role("button", name="Start voice session").click()
    expect(page.get_by_role("alert")).to_contain_text("Microphone permission was denied", timeout=15000)
    page.get_by_role("button", name="Device & access").click()
    for decision in ("Deny", "Approve"):
        page.get_by_label("Command", exact=True).fill("Find jobs")
        page.get_by_label("Search term or note title").fill(pending["query"])
        page.get_by_label("Job location or note text, if needed").fill(pending["location"])
        page.get_by_role("button", name="Request proposal").click()
        expect(page.get_by_text("Hyderabad", exact=True)).to_be_visible()
        page.get_by_role("button", name=decision, exact=True).click()
        expect(page.get_by_text("No approvals pending", exact=True)).to_be_visible()
    assert seen == ["pair", "local_proposal", "deny", "local_proposal", "approve"]
    page.get_by_label("Preference", exact=True).select_option("language")
    page.get_by_label("Value", exact=True).fill("English")
    page.get_by_role("button", name="Save preference").click()
    expect(page.get_by_text("English", exact=True)).to_be_visible()
    page.once("dialog", lambda dialog: dialog.accept())
    page.get_by_role("button", name="Delete preferences").click()
    expect(page.get_by_text("No saved preferences.", exact=True)).to_be_visible()
    state["session"] = "paired-test-conversation"
    state["pending"] = [dict(id="result-request", action="open_result", query="2",
                             location="b726d", ordinal=2, screen_revision="b726d")]
    page.get_by_role("button", name="Overview").click()
    switch = page.get_by_role("switch", name="Hands-free app switching and search")
    expect(switch).not_to_be_checked()
    switch.click()
    expect(switch).to_be_checked()
    switch.click()
    expect(switch).not_to_be_checked()
    expect(page.get_by_text("Result number", exact=True)).to_be_visible()
    expect(page.get_by_text("Screen revision", exact=True)).to_be_visible()
    expect(page.get_by_text("b726d", exact=True)).to_be_visible()
    page.close()


def test_console():
    if not (ROOT / "frontend/dist/index.html").exists():
        raise RuntimeError("Build frontend/dist first.")
    interpreter = ROOT / (".venv/Scripts/python.exe" if os.name == "nt" else ".venv/bin/python")
    if not interpreter.exists():
        interpreter = Path(sys.executable)
    with tempfile.TemporaryDirectory() as directory:
        port_handle = socket.socket()
        port_handle.bind(("127.0.0.1", 0))
        port = port_handle.getsockname()[1]
        port_handle.close()
        url = f"http://127.0.0.1:{port}"
        key = secrets.token_hex(32)
        env = dict(os.environ, OMNIDOT_OPERATOR_KEY=key,
                   OMNIDOT_WEBHOOK_KEY=secrets.token_hex(32),
                   OMNIDOT_DB=str(Path(directory) / "test.db"))
        server = subprocess.Popen(
            [str(interpreter), "-m", "uvicorn", "backend.main:app",
             "--host", "127.0.0.1", "--port", str(port), "--no-access-log"],
            cwd=ROOT, env=env, stdout=subprocess.DEVNULL,
        )
        try:
            for _ in range(80):
                try:
                    with urllib.request.urlopen(url, timeout=0.5):
                        break
                except OSError:
                    if server.poll() is not None:
                        raise RuntimeError("Local test gateway stopped during startup.")
                    time.sleep(0.25)
            else:
                raise RuntimeError("Local test gateway did not become ready.")
            with sync_playwright() as playwright:
                browser = playwright.chromium.launch(channel=os.getenv("OMNIDOT_TEST_BROWSER", "msedge"))
                page = browser.new_page(viewport={"width": 1340, "height": 900})
                errors = []
                page.on("pageerror", lambda error: errors.append(str(error)))
                page.goto(url)
                expect(page.get_by_role("heading", name="Execution console")).to_be_visible()
                if path := os.getenv("OMNIDOT_CONSOLE_SCREENSHOT"):
                    page.evaluate("document.fonts.ready")
                    page.screenshot(path=path, full_page=True)
                page.get_by_label("Operator key").fill("incorrect")
                page.get_by_role("button", name="Connect console").click()
                expect(page.get_by_role("alert")).to_contain_text("Access denied")
                page.get_by_label("Operator key").fill(key)
                page.get_by_role("button", name="Connect console").click()
                expect(page.get_by_text("Gateway connected", exact=True)).to_be_visible()
                page.get_by_role("button", name="Emergency stop").click()
                expect(page.get_by_role("button", name="Execution stopped")).to_be_disabled()
                page.get_by_role("button", name="Task activity").click()
                expect(page.get_by_text("Emergency stop engaged", exact=True)).to_be_visible()
                expect(page.get_by_text("Fallback calls", exact=True)).to_be_visible()
                page.get_by_role("button", name="Device & access").click()
                page.get_by_role("button", name="Disconnect console").click()
                expect(page.get_by_label("Operator key")).to_be_visible()
                page.get_by_role("button", name="Overview").click()
                page.set_viewport_size({"width": 375, "height": 812})
                assert page.evaluate("document.documentElement.scrollWidth === innerWidth")
                assert not errors, errors
                check_proposal_controls(browser, url)
                browser.close()
        finally:
            server.terminate()
            server.wait(timeout=10)


if __name__ == "__main__":
    test_console()
    print("PASS: login, operator authentication, AG-UI snapshot, stop, timeline, logout and mobile layout.")
    print("PASS (mocked gateway): device selection, denied microphone, offline proposal arguments, local denial and approval.")
