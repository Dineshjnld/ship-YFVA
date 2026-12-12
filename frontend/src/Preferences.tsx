import { useState } from "react";
import { Bookmark } from "lucide-react";
import { z } from "zod";
import { call } from "./gateway";

const labels = {
  preferred_app: "Preferred app",
  language: "Language",
  search_topic: "Search topic",
};
const item = z.object({
  name: z.enum(["preferred_app", "language", "search_topic"]),
  value: z.string(),
});
const response = z.object({ items: z.array(item).max(3) });

export default function Preferences({ operatorKey }: { operatorKey: string }) {
  const [items, setItems] = useState<z.infer<typeof item>[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function refresh(change?: {
    name: string;
    body: Record<string, string>;
  }) {
    setBusy(true);
    setError("");
    try {
      if (change) await call(change.name, operatorKey, change.body);
      const result = response.parse(
        await call("inspect_preferences", operatorKey, {}),
      );
      setItems(result.items);
      return true;
    } catch (reason) {
      setItems(null);
      setError(
        reason instanceof Error ? reason.message : "Preference update failed.",
      );
      return false;
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="panel">
      <div className="sectionhead">
        <div className="hgroup">
          <Bookmark />
          <h2>Session preferences</h2>
        </div>
      </div>
      <div className="account">
        <p>
          Save a preference for this device lease. It expires with the session.
        </p>
        <form
          className="pref-form"
          onSubmit={async (e) => {
            e.preventDefault();
            const form = e.currentTarget,
              fields = new FormData(form);
            const saved = await refresh({
              name: "save_preference",
              body: {
                name: String(fields.get("name")),
                value: String(fields.get("value")).trim(),
              },
            });
            if (saved) form.reset();
          }}
        >
          <div className="pref-control">
            <label htmlFor="preference-name">Preference</label>
            <select name="name" id="preference-name">
              {Object.entries(labels).map(([key, title]) => (
                <option key={key} value={key}>
                  {title}
                </option>
              ))}
            </select>
          </div>
          <label>
            Value
            <input name="value" required maxLength={100} />
          </label>
          <button className="secondary" disabled={busy}>
            Save preference
          </button>
        </form>
        {error && <p role="alert">{error}</p>}
        {items &&
          (items.length ? (
            <dl className="proposal-fields">
              {items.map((i) => (
                <div className="pref-item" key={i.name}>
                  <dt>{labels[i.name]}</dt>
                  <dd>{i.value}</dd>
                </div>
              ))}
            </dl>
          ) : (
            <p>No saved preferences.</p>
          ))}
        <div className="actions">
          <button
            className="secondary"
            disabled={busy}
            onClick={() => refresh()}
          >
            Inspect preferences
          </button>
          {!!items?.length && (
            <button
              className="secondary"
              disabled={busy}
              onClick={() => {
                if (
                  confirm("Delete all saved preferences for this device lease?")
                )
                  void refresh({ name: "forget_preferences", body: {} });
              }}
            >
              Delete preferences
            </button>
          )}
        </div>
      </div>
    </section>
  );
}
