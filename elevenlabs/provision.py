"""Register the six OmniDot webhooks on the existing ElevenLabs agent."""
import argparse
import hashlib
import json
import os
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parent
AGENT = json.loads((ROOT / "agent.json").read_text())
BROWSER_TOOL_IDS = set(json.loads((ROOT / "browser_tools.json").read_text())["tool_ids"].values())
BASE = "https://api.elevenlabs.io/v1/convai"
ACTIONS = ["search_linkedin", "search_jobs", "search_youtube", "create_note",
           "open_linkedin", "open_youtube", "open_notes", "open_result", "open_app",
           "tap_visible", "scroll_down", "scroll_up"]
DESCRIPTIONS = {
    "pair_session": "Pair this conversation using the single-use code from the dashboard.",
    "execute_android_task": "Propose one supported operation for local approval. Check status before reporting completion.",
    "get_task_status": "Check the actual state of this conversation's latest task.",
    "cancel_task": "Immediately stop the latest task when the user says stop or corrects their request.",
    "list_supported_apps": "List capabilities and approved_apps labels granted in this paired conversation.",
    "get_screen_context": "Observe the permitted summary, safe labels, controls, YouTube targets, and fresh screen revision.",
}


def field(description):
    return {"type": "string", "value_type": "llm_prompt", "description": description}


def tool_configs(url, secret_id):
    parts = urlsplit(url)
    if (parts.scheme != "https" or not parts.hostname or parts.username or parts.password
            or parts.query or parts.fragment):
        raise ValueError("Supply the HTTPS gateway base URL without credentials, query, or fragment.")
    tools = []
    for name, description in DESCRIPTIONS.items():
        props = {"conversation_id": {"type": "string", "value_type": "dynamic_variable",
                                     "dynamic_variable": "system__conversation_id"}}
        required = ["conversation_id"]
        if name == "pair_session":
            props["pairing_code"] = field("Single-use pairing code spoken by the user. Preserve leading zeros.")
            required.append("pairing_code")
        if name == "execute_android_task":
            props["action"] = {**field("The requested application workflow."), "enum": ACTIONS}
            props["query"] = field("Search term or note title, exact granted label for open_app, or decimal ordinal for tap_visible/control or open_result/video. Omit for scrolling, fixed app launches, or a previous topic.")
            props["location"] = field("Job location, note body, or exact fresh screen revision for tap_visible/open_result. Omit for scrolling and app launches.")
            props["request_id"] = field("A fresh UUID for this instruction. Reuse it for retries of the same instruction.")
            required.extend(["action", "request_id"])
        if name in ("get_task_status", "cancel_task"):
            props["task_id"] = field("Optional task ID previously returned by the gateway. Omit for latest.")
        tools.append({"type": "webhook", "name": name, "description": description,
                      "response_timeout_secs": 10,
                      "api_schema": {"url": url.rstrip("/") + "/tools/" + name,
                                     "method": "POST",
                                     "request_headers": {"X-OmniDot-Key": {"secret_id": secret_id}},
                                     "request_body_schema": {"type": "object", "description": description,
                                                             "properties": props, "required": required}}})
    return tools


def api(method, path, data=None):
    request = Request(BASE + path, method=method,
                      headers={"xi-api-key": os.environ["ELEVENLABS_API_KEY"],
                               "Content-Type": "application/json"},
                      data=None if data is None else json.dumps(data).encode())
    try:
        with urlopen(request, timeout=20) as response:
            return json.load(response)
    except HTTPError as exc:
        # API errors may echo request parameters, including secrets.
        raise SystemExit(f"ElevenLabs rejected {method} {path.split('?')[0]} (HTTP {exc.code}).") from None


def workspace_secret():
    value = os.environ.get("OMNIDOT_WEBHOOK_KEY", "")
    if len(value) < 32:
        raise SystemExit("Set OMNIDOT_WEBHOOK_KEY to the gateway's random 32+ character credential.")
    name = "omnidot-webhook-" + hashlib.sha256(value.encode()).hexdigest()[:16]
    query = urlencode({"search": name, "include_dependencies": "false"})
    records = api("GET", "/secrets?" + query)["secrets"]
    for item in records:
        if item["name"] == name:
            return item["secret_id"]
    result = api("POST", "/secrets", {"type": "new", "name": name, "value": value})
    return result["secret_id"]


def deploy(url, secret_id):
    configs = tool_configs(url, secret_id)
    agent_path = "/agents/" + AGENT["agent_id"] + "?" + urlencode({"branch_id": AGENT["branch_id"]})
    current = api("GET", agent_path)["conversation_config"]["agent"]["prompt"]["tool_ids"]
    tool_ids = []
    for config in configs:
        search = urlencode({"search": config["name"], "page_size": 100})
        candidates = api("GET", "/tools?" + search)["tools"]
        matches = [tool for tool in candidates if tool["tool_config"]["name"] == config["name"]
                   and tool["tool_config"].get("api_schema", {}).get("url") == config["api_schema"]["url"]]
        if len(matches) > 1:
            raise SystemExit("Multiple matching tools. Review duplicates in the ElevenLabs workspace.")
        if matches:
            existing = matches[0]["tool_config"]
            headers = existing["api_schema"].get("request_headers", {})
            if headers.get("X-OmniDot-Key") != {"secret_id": secret_id}:
                raise SystemExit("Existing tool uses another credential. Review in the workspace.")
            body = existing["api_schema"].get("request_body_schema", {})
            expected = config["api_schema"]["request_body_schema"]
            properties = body.get("properties", {})
            if (existing.get("type") != "webhook" or existing["api_schema"].get("method") != "POST"
                    or set(properties) != set(expected["properties"])
                    or set(body.get("required", [])) != set(expected["required"])
                    or any(properties[key].get(attr) != value
                           for key, spec in expected["properties"].items()
                           for attr, value in spec.items())):
                raise SystemExit("Existing tool schema differs. Review the matching tool in the workspace.")
            tool_ids.append(matches[0]["id"])
        else:
            tool_ids.append(api("POST", "/tools", {"tool_config": config})["id"])
    browser_ids = [tool_id for tool_id in current if tool_id in BROWSER_TOOL_IDS]
    tool_ids.extend(browser_ids)
    foreign_ids = set(current) - set(tool_ids)
    if foreign_ids:
        raise SystemExit("This agent has other attached tools. Review the agent before changing its permissions.")
    if set(current) != set(tool_ids):
        api("PATCH", agent_path, {"conversation_config": {"agent": {"prompt": {"tool_ids": tool_ids}}}})
    attached = api("GET", agent_path)["conversation_config"]["agent"]["prompt"]["tool_ids"]
    if set(attached) != set(tool_ids):
        raise SystemExit("Attachment verification failed.")
    print(f"Verified {len(configs)} webhooks and {len(browser_ids)} retained browser tools.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", required=True, help="HTTPS base for the tool-only gateway")
    parser.add_argument("--secret-id", help="Existing workspace secret ID. Defaults to registering OMNIDOT_WEBHOOK_KEY.")
    parser.add_argument("--apply", action="store_true", help="Register tools and attach them to OmniDot")
    args = parser.parse_args()
    if args.apply:
        if not os.environ.get("ELEVENLABS_API_KEY"):
            parser.error("Set ELEVENLABS_API_KEY in the process environment.")
        tool_configs(args.url, "preflight")
        deploy(args.url, args.secret_id or workspace_secret())
    else:
        print(json.dumps(tool_configs(args.url, args.secret_id or "workspace-secret-id"), indent=2))
