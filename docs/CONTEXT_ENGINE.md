# Scoped context and memory

The session binds one authenticated local operator, one selected serial and one hosted conversation. Session data includes an expiration, permitted actions and an execution budget. Each task stores the operator-visible proposal, immutable request fingerprint, one-time ID, approval state, deadline, cancellation state and fixed verification evidence.

Only the last verified search updates the reusable topic. An empty query can resolve to that topic within the same live lease. New pairing, expiry, reset or emergency stop makes the previous topic inaccessible. The screen tool labels its source and trust, omits text and only describes an authorized foreground package. The fallback receives a short operator-supplied command. It never receives the application hierarchy, retained preferences or credentials.

The authenticated local operator can save, inspect and delete a preference through the dashboard APIs. SQLite FTS5 indexes values under a random lease scope and applies expiry on access. Preference results include source, trust, sensitivity and expiration. Voice tools cannot write preferences. The executor does not automatically promote preferences to permissions or screen text to memory. Notes are intentional durable outcomes on the phone and are independent of host preferences.

The operator audit is a single-laptop operational log. Its messages contain operation types, actions and status. The dashboard can clear it with session reset.
