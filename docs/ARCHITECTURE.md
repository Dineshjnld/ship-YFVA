# Execution architecture

The Windows process hosts two FastAPI applications on loopback. Port 8765 serves the static React console and operator APIs. Port 8766 serves only the authenticated voice tool surface. Both listeners share a single in-process lease. Starting independent workers would split pairing, cancellation and task state.

A local operator selects an ADB-authorized serial. A single-use eight-digit code binds one provider conversation to that lease. Each proposal captures the session, action, exact arguments and a random task ID. A repeated request ID returns the original result. Reusing the same ID with different arguments fails. A replacement request cancels conflicting work. Approving an expired or replaced proposal fails.

A worker serializes Android mutations. It checks cancellation and the session lifetime around device observations. A dispatch already accepted by Android can take effect even when a later check returns cancelled. The local verifier checks the target package and a workflow-specific condition. Only a verified response can update the last successful topic. Empty search text resolves to that topic, scoped to the lease.

The current screen tool returns counts, a revision, package identity and provenance within an app allowlist. Search and note text remain in transient task memory. The SQLite audit stores coarse events, capped at 200 entries with a 24-hour display window and age-based pruning on writes. Restart drops the lease. Windows keys live outside SQLite. Notes deliberately persist on the phone.

The console polls validated AG-UI state snapshots with a CopilotKit store. The browser receives private proposal details only after operator authentication. A single CPU-only model can classify an offline operator request, using a short context window and grammar-constrained output. Classification requires local review. No shell or device tools are exposed to the model.
