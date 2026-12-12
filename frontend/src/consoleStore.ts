import { createStore } from "@copilotkit/core";
import { StateSnapshotEventSchema } from "@ag-ui/core/schemas";
import { z } from "zod";
import { useSyncExternalStore } from "react";

const task = z.object({
  id: z.string(),
  action: z.string(),
  status: z.string(),
  evidence: z.unknown(),
  latency_ms: z.number().nullable(),
});
const approval = z.object({
  id: z.string(),
  action: z.string(),
  query: z.string(),
  location: z.string(),
  target_label: z.string().optional(),
  ordinal: z.number().int().positive().nullish(),
  screen_revision: z.string().nullish(),
});
const snapshot = z.object({
  device: z.string().nullable(),
  session: z.string().nullable(),
  events: z.array(
    z.object({ at: z.union([z.string(), z.number()]), message: z.string() }),
  ),
  tasks: z.array(task),
  pending: z.array(approval),
  permissions: z.array(z.string()),
  pairing_code: z.string().nullable(),
  stopped: z.boolean(),
  hands_free: z.boolean().default(false),
  topic: z.string().nullable().optional(),
  fallback_count: z.number().int().nonnegative().optional(),
});
type ConsoleState = z.infer<typeof snapshot>;
type Replace = { type: "replace"; value: ConsoleState | null };

const store = createStore<ConsoleState | null, Replace>({
  reducer: (state = null, action) =>
    action.type === "replace" ? action.value : state,
});
store.init();

export function decodeSnapshot(raw: unknown): ConsoleState {
  const event = StateSnapshotEventSchema.parse(raw);
  return snapshot.parse(event.snapshot);
}

export function replaceSnapshot(value: ConsoleState | null) {
  store.dispatch({ type: "replace", value });
}
function subscribe(listener: () => void) {
  const subscription = store.state$.subscribe(listener);
  return () => subscription.unsubscribe();
}
export function useConsoleState() {
  return useSyncExternalStore(subscribe, () => store.getState());
}
