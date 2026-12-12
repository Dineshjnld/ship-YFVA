# OmniDot setup

## Build and start on Windows

Install Git, Python 3.12 or newer and Node.js 24 with npm. From PowerShell:

~~~powershell
git clone https://github.com/Dineshjnld/ship-YFVA.git
Set-Location ship-YFVA
.\scripts\setup.ps1
.\scripts\start.ps1
~~~

Open http://127.0.0.1:8765. In another PowerShell window at the repository root run `.\scripts\keys.ps1 -Copy operator`, paste the key into the console, then clear your clipboard. The dashboard can start without a phone or voice credentials.

## Configure voice

Create an English conversational agent in your own ElevenLabs workspace. Add [the system prompt](elevenlabs/system_prompt.md) and register the six client tools under `configs` in [browser_tools.json](elevenlabs/browser_tools.json). Use an agent configured for the direct client connections used by this prototype. Manage access and usage in your provider workspace.

Replace `OMNIDOT_AGENT_ID_PLACEHOLDER` with your agent ID in `frontend/src/BrowserVoice.tsx` and `android/app/src/main/java/ai/omnidot/notes/NativeVoiceSession.java` on your local machine. Run `npm.cmd --prefix frontend run build` after changing the frontend. Keep these local changes out of commits. No API key belongs in either client. A public tunnel is only required for optional telephony.

## Build and link a phone

Install a JDK with java, javac and keytool on PATH. Install Android SDK Platform 34, Build Tools 34.0.0 and Platform Tools. Set ANDROID_HOME if using a custom SDK path and add its platform-tools directory to PATH.

Enable USB debugging on your Android phone, connect a data-capable USB cable, unlock the device and accept the computer fingerprint. Run `adb devices -l` and check that the intended device is authorized.

~~~powershell
.venv\Scripts\python.exe android/build.py
.venv\Scripts\python.exe scripts/link-phone.py YOUR_SERIAL --install
.\scripts\doctor.ps1
~~~

Restart the gateway after the first Android build so it can load the generated TLS certificate. On the phone, open OmniDot and tap **Start floating voice**. Grant microphone and overlay permission. Keep USB and the gateway connected. After reconnecting USB, rerun the link command without `--install` if the phone cannot reach the gateway.

## Verify

Try “Open YouTube,” then “What’s on my screen?” and “Scroll down” on a supported list. Confirm the app changes on the phone and the overlay shows the reply. For a recognized tap, confirm that OmniDot asks before proceeding.

Run these local checks without hardware:

~~~powershell
.venv\Scripts\python.exe -m pytest -q backend elevenlabs
node --test elevenlabs/browser_tools.test.mjs
npm.cmd --prefix frontend run build
~~~

See [live voice](docs/LIVE_VOICE.md) for dashboard pairing and [Android execution](android/README.md) for supported operations. The Windows USB path is the tested setup. Linux startup is described in [README.md](README.md).
