# Security configuration

The operator console and device bridge run as one local OS user. Start the gateway using the supplied launcher. It binds both sockets to loopback. A telephone reverse proxy should forward HTTPS traffic to port 8766 only. Keep port 8765, ADB port 5037 and the Windows key store private.

Operator credentials authenticate the console. A separate webhook credential authenticates provider traffic. On Windows, the launcher generates independent 256-bit values and protects them with DPAPI under the current Windows account. The console holds the operator key in browser memory. Revoke access immediately using the dashboard stop control. Replacing credentials requires restarting the gateway and updating the corresponding workspace secret.

An approved task has a short-lived, single-use task ID, exact text and application scope. The paired operator can grant a temporary hands-free scope for opening allowlisted apps, scrolling and searching. Screen selection and note creation require individual review. The caller cannot send messages, purchase items, submit a job application, install an app or administer permissions. A stopped session cannot issue new requests. A command already handed to the operating system may still complete.

The audit excludes phone serials, pairing codes, exact queries and note bodies. The model sees bounded, structured results. Review source and integration evidence before extending the allowed packages, verification selectors or tool vocabulary. Full-disk compromise, malicious installed target apps and an untrusted local operator are outside the tested boundary.

[Threat model](THREAT_MODEL.md) · [Context and retention](CONTEXT_ENGINE.md)

The APK connects to a separate TLS listener on loopback port 8767 over USB reverse forwarding. Its operator credential is device-scoped and accepted only by the mobile entry point. [Mobile enrollment](ANDROID_APP.md)

An operator can approve an additional app while it is in the foreground. The selector verifies the app label, package, current window and navigation controls. A grant expires with its device lease. Protected screens and sensitive app categories remain restricted. The hosted agent receives bounded navigation labels, screen type, scrolling directions and ordinals. Local review is required for every control tap. The Android selector rechecks the screen before dispatch.
