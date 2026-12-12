# Dependency and integration research

## Runtime decisions

Android SDK Platform Tools provides authorized, serial-bound USB transport. The executor reads Android's built-in UI Automator hierarchy and uses package-restricted intents. This avoids installing an automation daemon on the personal phone. A future AccessibilityService would require an explicit user grant and a package filter. [ADB](https://developer.android.com/tools/adb) and [AccessibilityService](https://developer.android.com/reference/android/accessibilityservice)

The English hosted agent uses the model confirmed in workspace metadata. Voice, interruptions, tool selection, live conversation tests and phone provisioning belong to ElevenLabs. See [agent configuration and research](../elevenlabs/README.md). The hosted service and telephone provider have separate usage terms.

One optional CPU fallback loads Qwen3-0.6B for a single local classification, then exits. The base weights use Apache-2.0. The official GGUF listing offered Q8_0 during inspection. The setup script pins the Unsloth four-bit conversion by revision and SHA-256 and verifies the llama.cpp binary archive. The GGUF is 396,705,472 bytes. [Original model](https://huggingface.co/Qwen/Qwen3-0.6B) and [quantized weights](https://huggingface.co/unsloth/Qwen3-0.6B-GGUF)

Desert Ant publishes RedactPII for local processing. Its commercial SDK has usage tiers. This build omits raw screen labels entirely from the voice tool response, so an additional redaction model would add cost without evidence of improved protection for this path. [Desert Ant text SDKs](https://desertant.com/text/)

OpenDots moved into OpenBot. Persistent agents, dedicated computers and background memory are outside this single-device lease. A future specialist can propose one allowlisted action through the same authenticated gateway, with the same local approval. [OpenDots migration](https://github.com/CopilotKit/OpenDots)

RapidFuzz, RapidOCR and openatx/uiautomator2 are optional. The admitted workflows use deterministic selectors, package-scoped intents and local text observations. OCR adds model weights and broadens the private data captured. Fuzzy matches alone cannot establish that the intended result is visible. scrcpy supports a separate read-only desktop mirror for presentations. [scrcpy](https://github.com/Genymobile/scrcpy)

## Upstream inventory

Last push and repository status were read from GitHub during the build. The Python and npm lock files pin the versions exercised here. A repository activity date indicates maintenance activity, not compatibility certification.

| Repository | License metadata | Last push (UTC) | Status |
| --- | --- | --- | --- |
| [fastapi/fastapi](https://github.com/fastapi/fastapi) | MIT | 2026-12-11 | Active repository |
| [encode/uvicorn](https://github.com/Kludex/uvicorn) | BSD-3-Clause | 2026-12-11 | Active repository |
| [pydantic/pydantic](https://github.com/pydantic/pydantic) | MIT | 2026-12-11 | Active repository |
| [ggml-org/llama.cpp](https://github.com/ggml-org/llama.cpp) | MIT | 2026-12-12 | Active repository |
| [Genymobile/scrcpy](https://github.com/Genymobile/scrcpy) | Apache-2.0 | 2026-12-11 | Active repository |
| [openatx/uiautomator2](https://github.com/openatx/uiautomator2) | MIT | 2026-12-12 | Active repository |
| [rapidfuzz/RapidFuzz](https://github.com/rapidfuzz/RapidFuzz) | MIT | 2026-12-12 | Active repository |
| [RapidAI/RapidOCR](https://github.com/RapidAI/RapidOCR) | Apache-2.0 | 2026-12-11 | Active repository |
| [CopilotKit/OpenDots](https://github.com/CopilotKit/OpenDots) | MIT | 2026-12-12 | Active repository |
| [CopilotKit/OpenBot](https://github.com/CopilotKit/OpenBot) | MIT | 2026-12-12 | Active repository |
| [CopilotKit/CopilotKit](https://github.com/CopilotKit/CopilotKit) | MIT | 2026-12-12 | Active repository |
| [ag-ui-protocol/ag-ui](https://github.com/ag-ui-protocol/ag-ui) | MIT | 2026-12-12 | Active repository |
| [elevenlabs/elevenlabs-js](https://github.com/elevenlabs/elevenlabs-js) | MIT | 2026-12-11 | Active repository |

## Installed Python distribution licenses

| Distribution | Version | Declared license |
| --- | --- | --- |
| Pygments | 2.21.0 | BSD-2-Clause |
| annotated-doc | 0.0.7 | MIT |
| annotated-types | 0.8.0 | MIT |
| anyio | 4.16.0 | MIT |
| certifi | 2026.11.20 | MPL-2.0 |
| click | 8.5.1 | BSD-3-Clause |
| colorama | 0.4.6 | See package metadata |
| fastapi | 0.168.0 | MIT |
| h11 | 0.16.0 | MIT |
| httpcore | 1.0.9 | BSD-3-Clause |
| httpx | 0.29.0 | BSD-3-Clause |
| idna | 3.22 | BSD-3-Clause |
| iniconfig | 2.3.1 | MIT |
| opentelemetry-api | 1.46.1 | Apache-2.0 |
| packaging | 26.4 | Apache-2.0 OR BSD-2-Clause |
| pluggy | 1.7.0 | MIT |
| pydantic | 2.14.4 | MIT |
| pydantic_core | 2.50.5 | MIT |
| pytest | 9.2.0 | MIT |
| starlette | 1.10.0 | BSD-3-Clause |
| typing-inspection | 0.4.5 | MIT |
| typing_extensions | 4.16.0 | PSF-2.0 |
| uvicorn | 0.56.0 | BSD-3-Clause |
