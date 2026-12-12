# OmniDot AI

OmniDot is a floating, screen-aware voice assistant for Android. It can inspect supported screens, scroll, open approved apps and ask before tapping a visible control. This prototype uses a USB-connected Windows laptop.

**[Fresh clone setup](SETUP.md)** · **[IDE agent instructions](AGENTS.md)** · **[Verified results](BUILD_STATUS.md)**

| Directory | Role |
| --- | --- |
| android | Java app and Android UI Automation |
| backend | Python and FastAPI gateway |
| frontend | React and TypeScript dashboard |
| elevenlabs | Voice agent prompt and client tool schemas |

## Android app

On the linked Moto, open **OmniDot → Start floating voice**. Authorize display over other apps and microphone access on first use. Speak after the bubble says Listening. Tap the bubble for hands-free app switching and searches, screen inspection, mute or stop.

[On-phone voice, context and permissions](docs/ANDROID_APP.md)

## Talk to the phone now

Double-click **Open OmniDot.cmd** on this laptop to open the console and copy its sign-in key. Paste the key, pair the phone and start the microphone session. [Live voice controls and examples](docs/LIVE_VOICE.md)

## Start on Windows

Requires Python 3.12 or newer, Node with npm, Android SDK Platform Tools and a USB-debugging-authorized Android phone.

~~~powershell
cd omnidot-ai
.\scripts\setup.ps1
.\scripts\doctor.ps1
.\scripts\start.ps1
~~~

Open [the operator console](http://127.0.0.1:8765). In another PowerShell window in the same project directory, run the following and paste the key into the console. Windows protects generated keys using DPAPI under your login. Clear the clipboard after signing in.

~~~powershell
.\scripts\keys.ps1 -Copy operator
~~~

Select the authorized device serial. The dashboard displays a single-use code for two minutes. A voice session lasts up to 15 minutes. By default, proposed actions display their exact arguments for local approval. A paired operator can enable hands-free app opening and search for the current conversation. Emergency stop revokes the session. Reset clears its local context and audit history. To show a read-only device mirror, run `.\scripts\mirror.ps1 -Serial YOUR_SERIAL`.

## Device and voice setup

After device selection, use **Start voice session** on the console, allow microphone access, and speak the pairing code. The embedded ElevenLabs client routes its six tools back to the authenticated local gateway. Its browser microphone and speaker session does not require a public tunnel.

The companion stores notes in a private SQLite database on the phone. Installation and verification details are in the [Android guide](android/README.md). For telephone use, forward only port 8766 over HTTPS and provision the webhook tools. The public listener has no operator routes. [ElevenLabs setup](elevenlabs/README.md)

For a local classification on Windows, run `.\scripts\setup-fallback.ps1` once. On a fresh device lease, the authenticated local proposal endpoint accepts an instruction plus the exact text to enter. It loads the four-bit Qwen model on demand and sends its proposed action through the same approval path. A fresh pairing is required to switch to voice. A direct classifier check uses `.venv\Scripts\python -m backend.fallback "Find videos on YouTube"`.

On Linux use `sh scripts/setup.sh`, set distinct random `OMNIDOT_OPERATOR_KEY` and `OMNIDOT_WEBHOOK_KEY` environment variables of at least 32 characters, and run `sh scripts/start.sh`. The Windows build and host were used for integration testing.

## Verification

~~~powershell
.venv\Scripts\python -m pip install -r frontend/tests/requirements.txt
.venv\Scripts\python -m pytest -q
cd frontend
npm.cmd run build
~~~

[Architecture](docs/ARCHITECTURE.md) · [Threat model](docs/THREAT_MODEL.md) · [Research and licenses](docs/RESEARCH.md) · [Hackathon demonstration](docs/HACKATHON.md)
