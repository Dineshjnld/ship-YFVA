import { useEffect, useRef, useState } from "react";
import { Mic, PhoneOff } from "lucide-react";
import type { VoiceConversation } from "@elevenlabs/client";
import { browserTools, executeBrowserTool, type BrowserTool } from "./browserTools";

const agentId = "OMNIDOT_AGENT_ID_PLACEHOLDER";

type Props = {
  operatorKey: string;
  onConnectionChange?: (connected: boolean) => void;
};

export default function BrowserVoice({operatorKey, onConnectionChange}: Props) {
  const [state, setState] = useState<"idle" | "connecting" | "connected">("idle");
  const [error, setError] = useState("");
  const session = useRef<VoiceConversation | null>(null);
  const lifecycle = useRef<AbortController | null>(null);
  const grant = useRef<{conversationId: string; key: string} | null>(null);
  const notify = useRef(onConnectionChange);
  notify.current = onConnectionChange;

  function revokeGrant() {
    const current = grant.current;
    grant.current = null;
    if (!current) return;
    void fetch("/operator/voice/end_session", {
      method: "POST",
      headers: {"Content-Type": "application/json", "X-Operator-Key": current.key},
      body: JSON.stringify({conversation_id: current.conversationId}),
      keepalive: true,
      redirect: "error",
    }).catch(() => {});
  }

  function stop() {
    lifecycle.current?.abort();
    lifecycle.current = null;
    revokeGrant();
    const live = session.current;
    session.current = null;
    if (live) void live.endSession().catch(() => {});
    setState("idle");
    notify.current?.(false);
  }
  useEffect(() => {
    window.addEventListener("pagehide", stop);
    return () => {
      window.removeEventListener("pagehide", stop);
      stop();
    };
  }, [operatorKey]);

  async function start() {
    if (!operatorKey || lifecycle.current) return;
    const controller = new AbortController();
    lifecycle.current = controller;
    const signal = controller.signal;
    let conversationId = "";
    const calls = new WeakMap<object, string>();
    setError("");
    setState("connecting");
    try {
      const {VoiceConversation} = await import("@elevenlabs/client");
      if (signal.aborted) return;
      const clientTools = Object.fromEntries((Object.keys(browserTools) as BrowserTool[]).map(name => [
        name,
        (args: object) => executeBrowserTool(name, args, conversationId, calls.get(args) || "",
                                             operatorKey, signal),
      ]));
      const live = await VoiceConversation.startSession({
        agentId,
        connectionType: "websocket",
        clientTools,
        onConnect: event => {
          if (signal.aborted) return;
          conversationId = event.conversationId;
          grant.current = {conversationId, key: operatorKey};
          setState("connected");
          notify.current?.(true);
        },
        onIncomingEvent: event => {
          if (event.type !== "client_tool_call") return;
          const call = event.client_tool_call;
          if (call.parameters && typeof call.parameters === "object") {
            calls.set(call.parameters, call.tool_call_id);
          }
        },
        onDisconnect: () => {
          if (signal.aborted) return;
          controller.abort();
          revokeGrant();
          lifecycle.current = null;
          session.current = null;
          setState("idle");
          notify.current?.(false);
        },
      });
      if (signal.aborted) await live.endSession();
      else session.current = live;
    } catch (error) {
      if (!signal.aborted) {
        stop();
        const name = error instanceof Error ? error.name : "";
        const message = error instanceof Error ? error.message : "";
        if (name === "NotAllowedError" || /permission denied/i.test(message))
          setError("Microphone permission was denied. Allow it for this site in browser settings.");
        else if (name === "NotFoundError" || name === "NotReadableError")
          setError("Microphone unavailable. Connect a microphone or close the app using it.");
        else
          setError("Couldn’t connect to ElevenLabs voice. Check internet access and try the connection again.");
      }
    }
  }
  if (window.location.origin === "https://localhost:8767") {
    return <a className="voice-button" href="omnidot://floating-voice"><Mic size={17}/>Start floating voice</a>;
  }
  return <div>
    <button type="button" className="voice-button" disabled={!operatorKey}
            onClick={state === "idle" ? start : stop}>
      {state === "idle" ? <Mic size={17}/> : <PhoneOff size={17}/>}
      {state === "connected" ? "End voice session" : state === "connecting" ? "Cancel connection" : "Start voice session"}
    </button>
    {error && <p className="voice-status" role="alert">{error}</p>}
  </div>;
}
