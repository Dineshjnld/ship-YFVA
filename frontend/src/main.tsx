import React, { useEffect, useRef, useState } from "react";
import { z } from "zod";
import { createRoot } from "react-dom/client";
import {
  Activity,
  AudioLines,
  Cable,
  Check,
  ChevronRight,
  CircleDot,
  Clock3,
  Fingerprint,
  KeyRound,
  Layers3,
  LayoutDashboard,
  Link2,
  ListChecks,
  LockKeyhole,
  LogOut,
  ShieldCheck,
  Smartphone,
  Square,
  Terminal,
  Unplug,
  Usb,
  X,
} from "lucide-react";
import {
  useConsoleState,
  decodeSnapshot,
  replaceSnapshot,
} from "./consoleStore";
import "@fontsource-variable/dm-sans";
import "@fontsource/barlow-condensed/latin-600.css";

import { call } from "./gateway";
import Preferences from "./Preferences";
import ScreenContext from "./ScreenContext";
import "./style.css";

const BrowserVoice = React.lazy(() => import("./BrowserVoice"));

const tabs = [
  { label: "Overview", icon: LayoutDashboard },
  { label: "Task activity", icon: Activity },
  { label: "Device & access", icon: ShieldCheck },
] as const;
type Tab = (typeof tabs)[number]["label"];
const actionLabels: Record<string, string> = {
  open_linkedin: "Open LinkedIn",
  open_youtube: "Open YouTube",
  open_notes: "Open OmniDot Notes",
  scroll_down: "Scroll down", scroll_up: "Scroll up", open_app: "Open approved app", tap_visible: "Tap screen control",
  open_result: "Open a result",
  search_linkedin: "Search LinkedIn",
  search_jobs: "Find LinkedIn jobs",
  search_youtube: "Search YouTube",
  create_note: "Create a note",
};
const display = (text: string) =>
  actionLabels[text] ?? text.replaceAll("_", " ");

function Mark() {
  return (
    <span className="mark" aria-hidden="true">
      <i />
      <i />
      <i />
      <i />
    </span>
  );
}
function Chip({ text, active = false }: { text: string; active?: boolean }) {
  return (
    <span className={"chip " + (active ? "active" : "")}>
      <i />
      {text}
    </span>
  );
}
function Empty({
  title,
  detail,
  icon: Icon = ListChecks,
}: {
  title: string;
  detail: string;
  icon?: typeof ListChecks;
}) {
  return (
    <div className="empty">
      <Icon size={26} />
      <strong>{title}</strong>
      <p>{detail}</p>
    </div>
  );
}
function timestamp(raw: string | number) {
  const value = typeof raw === "number" && raw < 1e12 ? raw * 1000 : raw;
  const date = new Date(value);
  return isNaN(date.valueOf())
    ? "—"
    : date.toLocaleTimeString([], {
        hour: "2-digit",
        minute: "2-digit",
        second: "2-digit",
      });
}
function App() {
  const [tab, setTab] = useState<Tab>("Overview"),
    [key, setKey] = useState(""),
    [typed, setTyped] = useState(""),
    [serial, setSerial] = useState("");
  const state = useConsoleState();
  const [browserVoice, setBrowserVoice] = useState(false);
  const [devices, setDevices] = useState<string[]>([]);
  const [discovering, setDiscovering] = useState(false);
  const [discoveryMessage, setDiscoveryMessage] = useState("");
  const discovery = useRef<AbortController | null>(null);
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [fresh, setFresh] = useState(false);
  const currentKey = useRef(""),
    epoch = useRef(0),
    password = useRef<HTMLInputElement>(null);
  async function discoverDevices(k: string) {
    discovery.current?.abort();
    const controller = new AbortController();
    discovery.current = controller;
    setDiscovering(true);
    setDiscoveryMessage("");
    try {
      const result = z
        .object({ devices: z.array(z.string()) })
        .parse(await call("devices", k, undefined, controller.signal));
      if (controller.signal.aborted) return;
      setDevices(result.devices);
      if (result.devices.length === 1)
        setSerial((previous) => previous || result.devices[0]);
      if (!result.devices.length)
        setDiscoveryMessage(
          "No authorized devices detected. Connect the phone and allow USB debugging.",
        );
    } catch {
      if (!controller.signal.aborted) {
        setDevices([]);
        setDiscoveryMessage(
          "Discovery unavailable. Enter the serial shown by adb devices.",
        );
      }
    } finally {
      if (!controller.signal.aborted) setDiscovering(false);
    }
  }
  useEffect(() => {
    if (!key) return;
    void discoverDevices(key);
    return () => discovery.current?.abort();
  }, [key]);
  async function read(k: string, signal?: AbortSignal) {
    const rev = ++epoch.current;
    const snapshot = decodeSnapshot(await call("events", k, undefined, signal));
    if (rev === epoch.current && k === currentKey.current) {
      replaceSnapshot(snapshot);
      setFresh(true);
    }
  }
  useEffect(() => {
    if (!key) return;
    let active = true;
    const ctl = new AbortController();
    let timer: number;
    async function refresh() {
      try {
        await read(key, ctl.signal);
      } catch {
        if (active) setFresh(false);
      }
      if (active) timer = window.setTimeout(refresh, 2000);
    }
    void refresh();
    return () => {
      active = false;
      ctl.abort();
      clearTimeout(timer);
    };
  }, [key]);
  function logout() {
    epoch.current++;
    currentKey.current = "";
    setKey("");
    setBrowserVoice(false);
    replaceSnapshot(null);
    setFresh(false);
    setError("");
    setTyped("");
    setSerial("");
    setDevices([]);
    setDiscoveryMessage("");
  }
  async function login(e: React.FormEvent) {
    e.preventDefault();
    if (!typed.trim()) return;
    setBusy(true);
    setError("");
    const k = typed.trim();
    currentKey.current = k;
    try {
      await read(k);
      setKey(k);
      setTyped("");
    } catch (e) {
      currentKey.current = "";
      setError(e instanceof Error ? e.message : "Gateway unavailable.");
    } finally {
      setBusy(false);
    }
  }
  useEffect(() => {
    if (window.location.origin !== "https://localhost:8767") return;
    let active = true;
    const k = "native-console";
    currentKey.current = k;
    read(k).then(() => { if (active) setKey(k); }).catch(() => {
      if (active) setError("Reconnect the phone to its linked laptop.");
    });
    return () => { active = false; };
  }, []);
  async function action(
    name: string,
    body: Record<string, string | boolean> = {},
  ) {
    const k = key;
    setBusy(true);
    setError("");
    try {
      await call(name, k, body);
      await read(k);
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : "Request failed.");
      return false;
    } finally {
      setBusy(false);
    }
  }
  const tasks = state?.tasks ?? [],
    events = state?.events ?? [],
    pending = state?.pending ?? [],
    device = state?.device,
    session = state?.session;
  const enabled = !!state && fresh && !busy;
  const latencies = tasks.flatMap((task) =>
    task.latency_ms === null ? [] : [task.latency_ms],
  );
  const averageLatency = latencies.length
    ? Math.round(
        latencies.reduce((total, value) => total + value, 0) / latencies.length,
      ) + " ms"
    : "—";
  const openVoice = !!device && !!state && !state.stopped && fresh;
  useEffect(() => {
    if (!openVoice) setBrowserVoice(false);
  }, [openVoice]);
  const auth = (
    <form className="auth" onSubmit={login}>
      <label htmlFor="operator-key">Operator key</label>
      <div className="field">
        <KeyRound size={16} />
        <input
          id="operator-key"
          type="password"
          ref={password}
          autoComplete="off"
          value={typed}
          onChange={(e) => setTyped(e.target.value)}
          placeholder="Enter your local operator key"
          required
        />
      </div>
      <button className="primary" disabled={busy || !typed.trim()}>
        <Link2 size={16} />
        Connect console
      </button>
    </form>
  );
  function devicePanel() {
    return (
      <section className="panel device-panel">
        <div className="sectionhead">
          <div className="hgroup">
            <Smartphone />
            <h2>Android device</h2>
          </div>
          <Chip text={device ? "Paired" : "Unpaired"} active={!!device} />
        </div>
        <div className="device-detail">
          <div className="usb">
            <Usb size={26} />
          </div>
          <div>
            <strong>{device || "No device paired"}</strong>
            <p>
              {device
                ? "Authorized Android target"
                : "Pair a USB-authorized Android device."}
            </p>
          </div>
        </div>
        {state && (
          <form
            className="pair"
            onSubmit={(e) => {
              e.preventDefault();
              void action("pair", { serial: serial.trim() });
            }}
          >
            {!!devices.length && (
              <>
                <label htmlFor="detected-serial">Detected devices</label>
                <select
                  id="detected-serial"
                  value={devices.includes(serial) ? serial : ""}
                  onChange={(e) => setSerial(e.target.value)}
                >
                  <option value="">Choose a device</option>
                  {devices.map((d) => (
                    <option key={d} value={d}>
                      {d}
                    </option>
                  ))}
                </select>
              </>
            )}
            <label htmlFor="serial">ADB serial</label>
            <input
              id="serial"
              value={serial}
              onChange={(e) => setSerial(e.target.value)}
              placeholder="Serial from adb devices"
              required
            />
            <div className="actions">
              <button
                disabled={!enabled || !serial.trim()}
                className="secondary"
              >
                <Cable size={15} />
                Pair device
              </button>
              <button
                type="button"
                className="secondary"
                disabled={discovering}
                onClick={() => void discoverDevices(key)}
              >
                {discovering ? "Scanning…" : "Scan devices"}
              </button>
            </div>
            {discoveryMessage && (
              <p role="status" className="form-note">
                {discoveryMessage}
              </p>
            )}
          </form>
        )}
        {state?.pairing_code && (
          <div className="paircode">
            <span>Voice pairing code</span>
            <strong>{state.pairing_code}</strong>
          </div>
        )}
      </section>
    );
  }
  const approvals = (
    <section className="panel">
      <div className="sectionhead">
        <div className="hgroup">
          <ShieldCheck />
          <h2>Approvals</h2>
        </div>
        <span className="count">{pending.length}</span>
      </div>
      {pending.length ? (
        pending.map((p) => (
          <article className="approval" key={p.id}>
            <strong>{display(p.action)}</strong>
            {["open_result","tap_visible"].includes(p.action) ? (
              <dl className="proposal-fields">
                {p.target_label && <><dt>Control</dt><dd>{p.target_label}</dd></>}
                <dt>Result number</dt>
                <dd>{p.ordinal ?? p.query}</dd>
                <dt>Screen revision</dt>
                <dd>
                  <code>{p.screen_revision ?? p.location}</code>
                </dd>
              </dl>
            ) : p.query ? (
              <dl className="proposal-fields">
                <dt>{p.action === "create_note" ? "Title" : "Query"}</dt>
                <dd>{p.query}</dd>
                {p.location && (
                  <>
                    <dt>
                      {p.action === "create_note" ? "Note text" : "Location"}
                    </dt>
                    <dd>{p.location}</dd>
                  </>
                )}
              </dl>
            ) : (
              <p>Switch the paired phone to this app.</p>
            )}
            <div className="actions">
              <button
                disabled={!enabled}
                className="primary"
                onClick={() => action("approve", { id: p.id })}
              >
                <Check size={15} />
                Approve
              </button>
              <button
                disabled={!enabled}
                className="secondary"
                onClick={() => action("deny", { id: p.id })}
              >
                <X size={15} />
                Deny
              </button>
            </div>
          </article>
        ))
      ) : (
        <Empty
          icon={ShieldCheck}
          title={state ? "No approvals pending" : "Approval queue locked"}
          detail={
            state
              ? "Requests requiring your permission appear here."
              : "Connect to review permission requests."
          }
        />
      )}
    </section>
  );
  const timeline = (
    <section className="panel">
      <div className="sectionhead">
        <div className="hgroup">
          <Activity />
          <h2>Execution timeline</h2>
        </div>
        <span className="count">{events.length}</span>
      </div>
      {events.length ? (
        <ol className="timeline">
          {events.map((e, i) => (
            <li key={i}>
              <span>{e.message}</span>
              <time>{timestamp(e.at)}</time>
            </li>
          ))}
        </ol>
      ) : (
        <Empty
          icon={Activity}
          title="Waiting for activity"
          detail={
            state
              ? "Task and security events appear as they happen."
              : "Connect the console to view execution events."
          }
        />
      )}
    </section>
  );
  return (
    <div className="shell">
      <aside>
        <div className="brand">
          <Mark />
          OmniDot<span>AI</span>
        </div>
        <div className="navlabel">Workspace</div>
        <nav>
          {tabs.map((t) => (
            <button
              key={t.label}
              className={tab === t.label ? "selected" : ""}
              onClick={() => setTab(t.label)}
            >
              <t.icon size={18} />
              {t.label}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <div className="operator-icon">
            <Fingerprint />
          </div>
          <div>
            <strong>Local operator</strong>
            <small>{key ? "Authenticated" : "Locked workspace"}</small>
          </div>
          {key && (
            <button aria-label="Disconnect operator" onClick={logout}>
              <LogOut size={17} />
            </button>
          )}
        </div>
      </aside>
      <main>
        <header>
          <div className="crumb">
            <Terminal size={16} /> Console <ChevronRight size={14} />{" "}
            <b>{tab}</b>
          </div>
          <span className="local">
            <span />
            Local gateway
          </span>
        </header>
        <div className="content">
          <div className="pagehead">
            <div>
              <h1>{tab === "Overview" ? "Execution console" : tab}</h1>
              <p>
                {tab === "Overview"
                  ? "Voice sessions, device execution and operator controls."
                  : tab === "Task activity"
                    ? "Task outcomes and verified execution evidence."
                    : "Manage pairing, permissions and operator access."}
              </p>
            </div>
            <button
              className="stop"
              disabled={!state || state.stopped}
              onClick={() => action("stop")}
            >
              <Square size={13} fill="currentColor" />
              {state?.stopped ? "Execution stopped" : "Emergency stop"}
            </button>
          </div>
          {error && (
            <div className="notice" role="alert">
              {error}
            </div>
          )}
          {state && !fresh && (
            <div className="notice" role="status">
              Gateway connection lost. Displaying the last observation.
            </div>
          )}
          <div hidden={tab !== "Overview" && !browserVoice}>
            <section className="voice">
              <div className="voice-text">
                <div className="voice-provider">
                  <AudioLines size={17} />
                  ElevenLabs voice agent
                </div>
                <h2>Voice session</h2>
                <Chip
                  text={
                    state?.stopped
                      ? "Execution stopped"
                      : browserVoice
                        ? "Browser voice connected"
                        : session
                          ? "Session paired"
                          : device
                            ? "Awaiting caller"
                            : "Standby"
                  }
                  active={(!!session || browserVoice) && !state?.stopped}
                />
                <p>
                  {session
                    ? "Try “Open LinkedIn,” then “Search for Dinesh.”"
                    : device
                      ? "Start browser voice and speak the pairing code."
                      : "Connect your console and pair a device to begin."}
                </p>
                {openVoice ? (
                  <React.Suspense
                    fallback={
                      <span role="status">Loading voice controls…</span>
                    }
                  >
                    <BrowserVoice
                      operatorKey={key}
                      onConnectionChange={setBrowserVoice}
                    />
                  </React.Suspense>
                ) : (
                  <button
                    className="voice-btn"
                    onClick={() => {
                      setTab("Device & access");
                    }}
                  >
                    <Cable size={16} />
                    Device setup
                    <ChevronRight size={14} />
                  </button>
                )}
              </div>
              <div className="signal" aria-hidden="true">
                <div className="halo" />
                <div className="rings">
                  <div className="core">
                    <AudioLines />
                  </div>
                </div>
              </div>
            </section>
          </div>
          {tab === "Overview" && (
            <>
              {openVoice && (
                <ScreenContext
                  key={[device, session, state?.pairing_code].join("/")}
                  operatorKey={key}
                  latestTask={tasks[0]}
                />
              )}
              {openVoice && session && (
                <section className="panel hands-free">
                  <div>
                    <h2 id="hands-free-name">
                      Hands-free app switching and search
                    </h2>
                    <p id="hands-free-details">
                      Allow this conversation to scroll, open approved apps and search
                      LinkedIn or YouTube. Creating notes and opening results
                      still need your approval.
                    </p>
                  </div>
                  <button
                    role="switch"
                    aria-checked={!!state?.hands_free}
                    aria-labelledby="hands-free-name"
                    aria-describedby="hands-free-details"
                    className="toggle"
                    disabled={!enabled}
                    onClick={() =>
                      action("hands_free", { enabled: !state?.hands_free })
                    }
                  >
                    <span aria-hidden="true"></span>
                    {state?.hands_free ? "On" : "Off"}
                  </button>
                </section>
              )}
              <div className="columns">
                <div>{timeline}</div>
                <div>
                  {key ? (
                    devicePanel()
                  ) : (
                    <section className="panel">
                      <div className="sectionhead">
                        <div className="hgroup">
                          <LockKeyhole />
                          <h2>Operator access</h2>
                        </div>
                      </div>
                      {auth}
                    </section>
                  )}
                </div>
              </div>
              {approvals}
            </>
          )}
          {tab === "Task activity" && (
            <>
              {state && (
                <dl className="metrics">
                  {[
                    [
                      "Verified",
                      tasks.filter((t) => t.status === "verified").length,
                    ],
                    [
                      "Failed",
                      tasks.filter((t) => t.status === "failed").length,
                    ],
                    [
                      "Blocked",
                      tasks.filter((t) => t.status === "blocked").length,
                    ],
                    ["Avg. execution", averageLatency],
                    ["Fallback calls", state.fallback_count ?? "—"],
                  ].map(([name, value]) => (
                    <div key={name}>
                      <dt>{name}</dt>
                      <dd>{value}</dd>
                    </div>
                  ))}
                </dl>
              )}
              {state?.topic && (
                <div className="topic">
                  Previous verified topic <strong>{state.topic}</strong>
                </div>
              )}
              {timeline}
              <section className="panel">
                <div className="sectionhead">
                  <div className="hgroup">
                    <ListChecks />
                    <h2>Task history</h2>
                  </div>
                  <span className="count">{tasks.length}</span>
                </div>
                {tasks.length ? (
                  tasks.map((task) => (
                    <details className="task" key={task.id}>
                      <summary>
                        <strong>{display(task.action)}</strong>
                        <span>{display(task.status)}</span>
                        <small>
                          {task.latency_ms == null
                            ? "—"
                            : task.latency_ms + " ms"}
                        </small>
                      </summary>
                      <code>{task.id}</code>
                      <pre>
                        {typeof task.evidence === "string"
                          ? task.evidence
                          : JSON.stringify(task.evidence, null, 2)}
                      </pre>
                    </details>
                  ))
                ) : (
                  <Empty
                    title="No recorded tasks"
                    detail="Submitted device tasks appear here with their verification status."
                  />
                )}
              </section>
            </>
          )}
          {tab === "Device & access" && (
            <>
              <div className="columns">
                <div>{devicePanel()}</div>
                <section className="panel">
                  <div className="sectionhead">
                    <div className="hgroup">
                      <KeyRound />
                      <h2>Operator access</h2>
                    </div>
                  </div>
                  {key ? (
                    <div className="account">
                      <Chip active text="Authenticated" />
                      <p>The operator key is held in this tab’s memory.</p>
                      <button className="secondary" onClick={logout}>
                        <Unplug size={16} />
                        Disconnect console
                      </button>
                    </div>
                  ) : (
                    auth
                  )}
                </section>
              </div>
              {approvals}
              <section className="panel">
                <div className="sectionhead">
                  <div className="hgroup">
                    <Layers3 />
                    <h2>Session permissions</h2>
                  </div>
                </div>
                <div className="account">
                  {state?.permissions?.length ? (
                    <div className="permissions">
                      {state.permissions.map((p) => (
                        <span key={p}>{display(p)}</span>
                      ))}
                    </div>
                  ) : (
                    <p>No active permissions.</p>
                  )}
                  {state && (
                    <button
                      className="secondary"
                      disabled={!enabled}
                      onClick={() => {
                        if (
                          confirm(
                            "Reset this session and clear its local history?",
                          )
                        )
                          void action("reset");
                      }}
                    >
                      Reset session
                    </button>
                  )}
                </div>
              </section>
              {device && fresh && !state?.stopped && (
                <Preferences
                  key={[device, session, state?.pairing_code].join("/")}
                  operatorKey={key}
                />
              )}
              {device && !session && !state?.stopped && (
                <section className="panel">
                  <div className="sectionhead">
                    <div className="hgroup">
                      <Terminal />
                      <h2>Offline task proposal</h2>
                    </div>
                  </div>
                  <form
                    className="pair"
                    onSubmit={async (event) => {
                      event.preventDefault();
                      const form = event.currentTarget;
                      const data = new FormData(form);
                      const submitted = await action("local_proposal", {
                        command: String(data.get("command")).trim(),
                        query: String(data.get("query")).trim(),
                        location: String(data.get("location")).trim(),
                        request_id: crypto.randomUUID(),
                      });
                      if (submitted) form.reset();
                    }}
                  >
                    <p className="form-note">
                      When voice is unavailable, the local model can propose an
                      action for your approval.
                    </p>
                    <label htmlFor="command">Command</label>
                    <input
                      name="command"
                      id="command"
                      placeholder="Search YouTube"
                      required
                      maxLength={240}
                    />
                    <label htmlFor="query">Search term or note title</label>
                    <input name="query" id="query" required maxLength={120} />
                    <label htmlFor="location">
                      Job location or note text, if needed
                    </label>
                    <input name="location" id="location" maxLength={300} />
                    <button className="secondary" disabled={!enabled}>
                      Request proposal
                    </button>
                  </form>
                </section>
              )}
            </>
          )}
          <footer>
            <span>
              <CircleDot size={13} />
              {!key
                ? "Gateway disconnected"
                : fresh
                  ? "Gateway connected"
                  : "Gateway unavailable"}
            </span>
            <span>
              <Clock3 size={13} />2 s refresh
            </span>
          </footer>
        </div>
      </main>
    </div>
  );
}
createRoot(document.getElementById("root")!).render(<App />);
