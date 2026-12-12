"""Restore browser tool-selection evaluations against the agent's live tool IDs."""
import json
from urllib.parse import urlencode

from provision import AGENT, ROOT, api


def main():
    path = "/agents/" + AGENT["agent_id"] + "?" + urlencode({"branch_id": AGENT["branch_id"]})
    agent = api("GET", path)
    live_tools = {}
    for tool_id in agent["conversation_config"]["agent"]["prompt"]["tool_ids"]:
        tool = api("GET", "/tools/" + tool_id)["tool_config"]
        if tool["type"] == "client":
            live_tools[tool["name"]] = tool_id

    cases = json.loads((ROOT / "browser_tests.json").read_text())
    attached = list(agent["platform_settings"]["testing"]["attached_tests"])
    attached_ids = {item["test_id"] for item in attached}
    for case in cases:
        tool_id = live_tools.get(case["tool"])
        if not tool_id:
            raise SystemExit("Missing browser tool " + case["tool"])
        name = case["name"]
        results = api("GET", "/agent-testing?" + urlencode({"search": name}))["tests"]
        existing = [item for item in results if item["name"] == name]
        if len(existing) > 1:
            raise SystemExit("Review duplicate tests named " + name)
        body = {"name": name, "type": "tool", "chat_history": case["chat_history"],
                "tool_call_parameters": {"referenced_tool": {"type": "client", "id": tool_id},
                                         "verify_absence": case.get("verify_absence", False),
                                         "parameters": case["parameters"]}}
        if existing:
            test_id = existing[0]["id"]
            saved = api("GET", "/agent-testing/" + test_id)
            if saved.get("tool_call_parameters", {}).get("referenced_tool", {}).get("id") != tool_id:
                raise SystemExit("Review the tool referenced by " + name)
        else:
            test_id = api("POST", "/agent-testing/create", body)["id"]
        if test_id not in attached_ids:
            attached.append({"test_id": test_id})
    if attached != agent["platform_settings"]["testing"]["attached_tests"]:
        api("PATCH", path, {"platform_settings": {"testing": {"attached_tests": attached}}})
    current = api("GET", path)["platform_settings"]["testing"]["attached_tests"]
    if not {item["test_id"] for item in attached}.issubset({item["test_id"] for item in current}):
        raise SystemExit("Test attachment verification failed.")
    print(f"Verified {len(cases)} attached browser tool tests.")


if __name__ == "__main__":
    main()
