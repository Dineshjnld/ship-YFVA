import { useCallback, useEffect, useRef, useState } from "react";
import { RefreshCw, ScanLine } from "lucide-react";
import { z } from "zod";
import { call } from "./gateway";

const observation = z.object({
  package: z.string().min(1).max(255),
  revision: z.string().min(1).max(128),
  scroll_directions: z.array(z.string()).default([]),
  screen_kind: z.string().max(80).optional(),
  visible_elements: z.number().int().nonnegative(),
  observed_at: z.number().optional(),
  controls: z.array(z.object({ordinal:z.number(),role:z.string(),label:z.string()})).default([]),
  targets: z
    .array(
      z.object({
        ordinal: z.number().int().positive(),
        role: z.string().max(80),
      }),
    )
    .max(100)
    .default([]),
});
const appNames: Record<string, string> = {
  "com.linkedin.android": "LinkedIn",
  "com.google.android.youtube": "YouTube",
  "ai.omnidot.notes": "OmniDot Notes",
};

export default function ScreenContext({
  operatorKey,
  latestTask,
}: {
  operatorKey: string;
  latestTask?: { id: string; status: string };
}) {
  const [screen, setScreen] = useState<z.infer<typeof observation> | null>(
    null,
  );
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [observedAt, setObservedAt] = useState("");
  const requested = useRef(false);
  const pending = useRef<AbortController | null>(null);
  const refresh = useCallback(async () => {
    requested.current = true;
    pending.current?.abort();
    const controller = new AbortController();
    pending.current = controller;
    setBusy(true);
    setError("");
    try {
      const result = observation.parse(
        await call("screen", operatorKey, {}, controller.signal),
      );
      if (controller.signal.aborted) return;
      setScreen(result);
      const at = result.observed_at;
      setObservedAt(
        new Date(
          at == null ? Date.now() : at < 1e12 ? at * 1000 : at,
        ).toLocaleTimeString(),
      );
    } catch (e) {
      if (controller.signal.aborted) return;
      setScreen(null);
      setError(
        e instanceof z.ZodError
          ? "The gateway returned an unreadable screen observation."
          : e instanceof Error
            ? e.message
            : "Screen unavailable.",
      );
    } finally {
      if (!controller.signal.aborted) setBusy(false);
    }
  }, [operatorKey]);
  useEffect(() => () => pending.current?.abort(), []);
  useEffect(() => {
    if (
      requested.current &&
      latestTask &&
      ["verified", "failed", "cancelled", "blocked"].includes(latestTask.status)
    )
      void refresh();
  }, [latestTask?.id, latestTask?.status, refresh]);

  return (
    <section className="panel screen-context">
      <div className="sectionhead">
        <div className="hgroup">
          <ScanLine />
          <h2>Phone screen</h2>
        </div>
        <button className="secondary" disabled={busy} onClick={refresh}>
          <RefreshCw size={15} />
          {busy ? "Reading screen…" : "Refresh screen"}
        </button>
      </div>
      <button className="secondary" disabled={busy} onClick={async () => {
        if(!window.confirm("Allow this foreground app for this session? Selected control labels may be shared with ElevenLabs.")) return;
        try {
          await call("allow_current",operatorKey,{});
          await refresh();
        } catch { setError("This app could not be authorized. Check the phone and active session."); }
      }}>Allow current app</button>
      <div className="screen-observation" aria-live="polite">
        {error ? (
          <p role="alert">{error}</p>
        ) : screen ? (
          <>
            <div className="observed-app">
              <span>Foreground app</span>
              <strong>{appNames[screen.package] ?? screen.package}</strong>
              <small>{screen.package}</small>
            </div>
            <dl className="screen-meta">
              {screen.screen_kind && (
                <div>
                  <dt>Screen</dt>
                  <dd>{screen.screen_kind.replaceAll("_", " ")}</dd>
                </div>
              )}
              {screen.scroll_directions.length>0 && <div>
                <dt>Scroll</dt>
                <dd>{screen.scroll_directions.join(" or ")}</dd>
              </div>}
              <div>
                <dt>Visible elements</dt>
                <dd>{screen.visible_elements}</dd>
              </div>
              <div>
                <dt>Revision</dt>
                <dd>
                  <code>{screen.revision}</code>
                </dd>
              </div>
              <div>
                <dt>Observed</dt>
                <dd>{observedAt}</dd>
              </div>
            </dl>
            {screen.controls.length > 0 && <div className="screen-targets">
              <strong>Visible controls</strong>
              <ul>{screen.controls.map(c => <li key={c.ordinal}>#{c.ordinal} · {c.label}</li>)}</ul>
            </div>}
            {screen.targets.length > 0 && (
              <div className="screen-targets">
                <strong>Available results</strong>
                <ul>
                  {screen.targets.map((t) => (
                    <li key={t.ordinal}>
                      #{t.ordinal} · {t.role.replaceAll("_", " ")}
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </>
        ) : (
          <p>
            Read the foreground app and available actions from the paired phone.
          </p>
        )}
      </div>
    </section>
  );
}
