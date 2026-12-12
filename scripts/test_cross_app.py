"""Physical acceptance test for a corrected search followed by "same topic".

Starts a new lease and requires the operator to approve each proposal in the dashboard.
"""

import argparse
import json
import os
import secrets
import time

import httpx


def check(serial, term):
    caller = "integration-" + secrets.token_hex(12)
    with (
        httpx.Client(
            base_url="http://127.0.0.1:8765",
            headers={"X-Operator-Key": os.environ["OMNIDOT_OPERATOR_KEY"]},
        ) as operator,
        httpx.Client(
            base_url="http://127.0.0.1:8766",
            headers={"X-OmniDot-Key": os.environ["OMNIDOT_WEBHOOK_KEY"]},
        ) as webhook,
    ):

        def tool(name, **fields):
            response = webhook.post(
                "/tools/" + name, json=dict(conversation_id=caller, **fields)
            )
            response.raise_for_status()
            return response.json()

        operator.post("/operator/pair", json={"serial": serial}).raise_for_status()
        state = operator.get("/operator/state")
        state.raise_for_status()
        tool("pair_session", pairing_code=state.json()["pairing_code"])
        try:
            for action, query in (("search_linkedin", term), ("search_youtube", "")):
                t = tool(
                    "execute_android_task",
                    action=action,
                    query=query,
                    request_id=secrets.token_hex(12),
                )
                print("Review the", action, "proposal in the dashboard.", flush=True)
                deadline = time.monotonic() + 100
                while time.monotonic() < deadline:
                    t = tool("get_task_status", task_id=t["id"])
                    if t["status"] not in ("pending", "running"):
                        break
                    time.sleep(1)
                print(json.dumps(t), flush=True)
                if t["status"] != "verified":
                    raise SystemExit("The requested result was not verified.")
        finally:
            operator.post("/operator/stop", json={}).raise_for_status()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    parser.add_argument("term")
    options = parser.parse_args()
    check(options.serial, options.term)
