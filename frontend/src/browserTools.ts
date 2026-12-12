/** Only these local endpoints can receive a client-tool call. */
export const browserTools = {
  browser_pair_session: ["pairing_code"],
  browser_list_supported_apps: [],
  browser_execute_android_task: ["action", "query", "location"],
  browser_get_task_status: [],
  browser_cancel_task: [],
  browser_get_screen_context: [],
} as const;

export type BrowserTool = keyof typeof browserTools;

export async function executeBrowserTool(
  tool: BrowserTool,
  parameters: unknown,
  conversationId: string,
  callId: string,
  operatorKey: string,
  signal: AbortSignal,
): Promise<string> {
  if (!Object.hasOwn(browserTools, tool) || !conversationId || !callId || !operatorKey || signal.aborted) {
    throw Error("This browser session is unavailable.");
  }
  const fields: readonly string[] = browserTools[tool];
  const body: Record<string, string> = {conversation_id: conversationId};
  if (parameters == null) parameters = {};
  if (typeof parameters !== "object" || Array.isArray(parameters)) throw Error("Invalid tool arguments.");
  for (const [name, value] of Object.entries(parameters as object)) {
    if (!fields.includes(name) || typeof value !== "string") throw Error("Invalid tool arguments.");
    body[name] = value;
  }
  if (tool === "browser_execute_android_task") body.request_id = callId;
  const response = await fetch("/operator/voice/" + tool.slice("browser_".length), {
    method: "POST",
    headers: {"Content-Type": "application/json", "X-Operator-Key": operatorKey},
    body: JSON.stringify(body),
    signal,
    redirect: "error",
    cache: "no-store",
  });
  if (!response.ok) {
    const errors: Record<number, string> = {
      401: "Reconnect the operator console.",
      403: "The session or operation was denied. Check pairing and app permissions.",
      404: "No matching task was found.",
      409: "The requested operation is unavailable in the current state.",
      422: "Clarify the requested action, text or location.",
      429: "The session has reached its request limit.",
    };
    throw Error(errors[response.status] || "The device gateway is unavailable.");
  }
  return JSON.stringify(await response.json());
}
