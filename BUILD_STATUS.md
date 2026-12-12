# Build status

OmniDot runs locally on Windows and has completed a hosted ElevenLabs tool call on a USB-authorized Moto g45 5G running Android 15.

| Deliverable | Evidence |
| --- | --- |
| Hosted English agent | Created OmniDot AI. Fifteen distinct hosted behavior and tool-selection checks have passing results. |
| Browser client tools | Six registered tools. A live WebSocket session paired the phone, requested a YouTube search, received operator approval and reported the verified result. The test used typed input and hosted audio output. |
| Physical Android workflows | LinkedIn person search, LinkedIn job search, YouTube search and creating a persistent note were verified. See the device report for exact versions and failed attempts. |
| Operator controls | Device selection, scoped pairing, exact proposal review, emergency stop, local fallback and live snapshots are implemented. |
| Deterministic validation | Negative tests cover session expiry, request replay, unsupported actions, false completion, stale execution and protected windows. |
| Offline fallback | One checksum-verified Q4_K_M model, exercised on CPU. Median 3.24 seconds across eight classifications including load and unload. |
| Telephone and public webhooks | Config generator and provisioning script implemented. The workspace has no imported number. The public HTTPS tunnel launch was blocked by automatic approval review. No verified PSTN call or registered public webhook is claimed. |

## Live on the phone

OmniDot 0.4 was installed and enrolled on the Moto. With Android microphone and overlay permissions granted by the user, the native floating service opened a real ElevenLabs conversation over WSS. Android reported the microphone running, the gateway reported the paired lease in hands-free mode, and an open-LinkedIn request verified the foreground package in 905 ms. The microphone remained active after the app switch. [Live evidence](docs/evidence/native-floating-live.json)

The draggable bubble supports mute, spoken screen inspection, exact approvals and stop. Supported apps are LinkedIn, YouTube and OmniDot Notes. Screen observations describe the allowed foreground app, recognized view and eligible numbered video targets. No audio or transcript is included in the evidence.

## Verification

The Python suite including the real Edge browser smoke test passed 46 tests and three subtests. A dependency emitted one deprecation warning about the HTTP test transport. The TypeScript production build passed. npm audit and pip-audit reported no known vulnerabilities for the inspected dependency sets.

## Evidence and remaining work

- [Device verification](docs/ANDROID_EVIDENCE.md)
- [Voice setup and tests](elevenlabs/README.md)
- [Benchmark methodology](docs/BENCHMARKS.md)
- [Threat model](docs/THREAT_MODEL.md)
- [Competition requirements and submission draft](docs/HACKATHON.md)

Earlier browser integration used typed caller input with hosted audio output. The native floating session subsequently verified real microphone capture and device execution. The mandatory inbound telephone call is still outstanding.

Version 0.5 adds session-approved app launches, screen inspection, reviewed navigation taps and vertical scrolling. Six hosted navigation tests passed. On the Moto, LinkedIn moved but the first scroll verifier reported no movement. A direct engine retest with the revised helper verified a downward LinkedIn scroll on the Moto. See [floating voice instructions](docs/LIVE_VOICE.md). Arbitrary cross-app control, messaging drafts, a full native accessibility service and persistent specialist agents remain deferred. Raw OCR, OpenBot and Desert Ant SDKs are outside the measured execution path. Support for another app version requires checking its accessibility evidence. A completed Android intent can have an effect even if verification subsequently fails or the caller cancels.

## Repeatability on the test handset

The gateway verified LinkedIn search for Dinesh and reused that exact term when the next YouTube proposal omitted its query. One end-to-end repeat could not verify the YouTube result. A separate job-search repeat also ended without sufficient verification evidence. Both individual search workflows have successful physical samples. Cross-app topic resolution is verified, while repeatable end-to-end search completion remains sensitive to the current UI. [Cross-app run](docs/evidence/cross-app.json) · [Job-search repeat](docs/evidence/jobs-to-youtube.json) · [Known limits](docs/LIMITATIONS.md)
