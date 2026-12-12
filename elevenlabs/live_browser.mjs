/**
 * Live transport integration. Requires an unlocked authorized test device, an
 * idle gateway, Node 24+, and the local operator key. Prints counts/IDs only.
 * A note or search proposal still requires a separate dashboard approval.
 */
import { executeBrowserTool, browserTools } from "../frontend/src/browserTools.ts";
import { readFile } from "node:fs/promises";
import { setTimeout as delay } from "node:timers/promises";

const [serial, workflow = "list"] = process.argv.slice(2);
const key = process.env.OMNIDOT_OPERATOR_KEY;
if (!serial || !key || !["list", "note", "search", "open"].includes(workflow)) {
  throw Error("Usage: set the operator key, then run node elevenlabs/live_browser.mjs SERIAL [list|note|search|open].");
}
const base = "http://127.0.0.1:8765";
const browserFetch = globalThis.fetch;
globalThis.fetch = (path, opts) => browserFetch(new URL(path, base), opts);
const agent = JSON.parse(await readFile(new URL("./agent.json", import.meta.url)));
async function local(name, body) {
  const r = await fetch("/operator/" + name, {
    method: body ? "POST" : "GET",
    headers: {"X-Operator-Key": key, "Content-Type": "application/json"},
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!r.ok) throw Error("Gateway " + name + " returned HTTP " + r.status);
  return r.json();
}
await local("pair", {serial});
const code = (await local("state")).pairing_code;
if (!code) throw Error("No active device pairing window.");
const socket = new WebSocket("wss://api.elevenlabs.io/v1/convai/conversation?agent_id=" + agent.agent_id);
const send = event => socket.send(JSON.stringify(event));
const say = text => send({type: "user_message", text});
const ctl = new AbortController();
let conversationId, stage = "greeting", taskId, audioChunks = 0, closed = false;
const counts = {};
const start = performance.now();
let firstAudio;
const timer = setTimeout(() => finish(false, "Timed out at " + stage), 160000);
function finish(ok, outcome) {
  if (closed) return;
  closed = true;
  clearTimeout(timer);
  ctl.abort();
  socket.close();
  const cleanup = conversationId && counts.browser_pair_session
    ? local("voice/end_session", {conversation_id: conversationId})
    : Promise.resolve();
  cleanup.then(() => {
    console.log(JSON.stringify({ok, outcome, stage, conversationId, counts, audioChunks, firstAudioMs: firstAudio, taskId}));
    process.exitCode = ok ? 0 : 1;
  }).catch(() => {
    console.error("Gateway did not confirm the test conversation ended.");
    process.exitCode = 1;
  });
}
socket.addEventListener("open", () => send({type: "conversation_initiation_client_data"}));
socket.addEventListener("error", () => finish(false, "WebSocket connection failed"));
socket.addEventListener("close", () => { if (!closed) finish(false, "Connection closed before verification"); });
socket.addEventListener("message", async event => {
  try {
    const data = JSON.parse(event.data);
    if (closed) return;
    if (data.type === "ping") send({type: "pong", event_id: data.ping_event.event_id});
    if (data.type === "conversation_initiation_metadata") conversationId = data.conversation_initiation_metadata_event.conversation_id;
    if (data.type === "audio") {
      audioChunks++;
      firstAudio ??= Math.round(performance.now() - start);
    }
    if (data.type === "client_tool_call") {
      const call = data.client_tool_call;
      if (!Object.hasOwn(browserTools, call.tool_name)) return finish(false, "Unexpected client tool");
      counts[call.tool_name] = (counts[call.tool_name] || 0) + 1;
      let response;
      try {
        response = await executeBrowserTool(call.tool_name, call.parameters || {}, conversationId, call.tool_call_id, key, ctl.signal);
      } catch (e) {
        send({type: "client_tool_result", tool_call_id: call.tool_call_id, result: "Gateway denied the operation.", is_error: true});
        return finish(false, e.message);
      }
      send({type: "client_tool_result", tool_call_id: call.tool_call_id, result: response, is_error: false});
      const result = JSON.parse(response);
      console.log(call.tool_name, result.status || "returned");
      if (call.tool_name === "browser_pair_session" && result.status === "paired") stage = "paired";
      if (call.tool_name === "browser_list_supported_apps" && result.actions?.length) stage = "listed";
      if (call.tool_name === "browser_get_screen_context" && stage === "observe" &&
          result.package === "com.google.android.youtube" && result.revision) stage = "observed";
      if (call.tool_name === "browser_execute_android_task" && ["pending", "running"].includes(result.status)) {
        taskId = result.id;
        stage = "approval";
        // The operator approves the exact proposal in a separate, local UI.
        while (!closed && stage === "approval") {
          await delay(950);
          const current = (await local("state")).tasks.find(t => t.id === taskId);
          if (current?.status === "verified") {
            stage = "verify";
            say("Has that task completed? Please check its status.");
          } else if (current && !["pending", "running"].includes(current.status)) {
            finish(false, "Device task ended " + current.status);
          }
        }
      }
      if (call.tool_name === "browser_get_task_status" && result.status === "verified" && result.id === taskId) stage = "verified";
    }
    if (data.type === "agent_response") {
      if (stage === "greeting") {
        stage = "pairing";
        say("Please pair this session. My eight-digit dashboard code is " + code + ".");
      } else if (stage === "paired") {
        stage = "listing";
        say("Which Android apps can I use in this paired session? Please check my permissions.");
      } else if (stage === "listed") {
        if (workflow === "list") return finish(true, "Paired session returned actual permitted workflows.");
        stage = "request";
        const commands = {
          open: "Open YouTube.",
          note: "Create a note titled Hackathon Tasks containing exactly Complete OmniDot Demo.",
          search: "Search YouTube for GATE operating systems tutorials.",
        };
        say(commands[workflow]);
      } else if (stage === "verified") {
        if (workflow !== "open") return finish(true, "The hosted agent received and answered with the verified device status.");
        stage = "observe";
        say("What app and screen are shown right now? Please inspect the current screen.");
      } else if (stage === "observed") {
        finish(true, "Verified YouTube launch followed by a fresh device screen observation.");
      }
    }
  } catch { finish(false, "Transport or gateway failure."); }
});
