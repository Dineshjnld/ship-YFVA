# Android app

**OmniDot** installs over the original notes companion. The home screen provides voice and approvals, a saved task and recent notes. Notes and the optional saved task use Android private storage. The current version migrates the existing notes database in place.

## Use it on the linked Moto

1. Open **OmniDot** in the Android launcher with the Windows gateway running and the USB cable connected. Choose **Start floating voice** to keep the conversation on the phone as you switch apps. **Open voice & approvals** opens the full console.
2. Floating voice pairs the enrolled phone automatically on startup. In the full console, select the connected phone under **Device & access**, tap **Pair device**, start voice on Overview and read its short-lived pairing code aloud. Microphone permission is optional for local note-taking.
3. Enable hands-free mode to allow opening, search and scrolling in permitted apps for this conversation. Taps, result selection and note creation still require review.
4. **Save a task** on Home stores a title and optional next step. **Resume task** opens the console with a preview. After selecting the phone, **Use saved context** asks permission to share the displayed text with ElevenLabs for the current lease. Sharing is bounded to the first 600 characters and does not submit a task. You can then say “Search YouTube for the same topic.” Notes and tasks can be inspected, edited or deleted locally.
5. **Save topic** in the live console can save the last verified search as tomorrow's starting point. Confirm before replacing the phone's existing saved context.

### Use the floating voice control

On the floating voice setup screen, choose **Show over apps**, grant Android's display permission, and return to OmniDot. Choose **Allow microphone** to grant audio access. Android 13 and later also offer **Show stop notification**. Tap **Start floating voice** on the setup screen when you are ready to begin.

The floating pill shows one scrolling caption line from you or OmniDot. Drag it away from an app control or tap it to expand. To let the current conversation work in another app, open that app, tap **Allow current app**, read the sharing scope and tap **Allow app**. The panel confirms which app received access. Choose **Stop voice** in the panel or notification to end the session. Locking the phone or turning off its display also ends floating voice.

Local note-taking works independently of the laptop. App switching uses the authorized USB connection. The linked laptop must remain available for live device execution.

## Build and enroll another phone

The build uses SDK Platform 34, Build Tools 34.0.0, a JDK and OpenSSL (the Windows build also recognizes Git for Windows' bundled OpenSSL). Keep the existing local signing keystore to update an installation without losing data. The packaged certificate binds the app to the building laptop.

~~~powershell
.venv\Scripts\python android/build.py
.\scripts\doctor.ps1
.venv\Scripts\python scripts/link-phone.py YOUR_SERIAL --install
~~~

Build the APK before starting the gateway, then start or restart it with `.\scripts\start.ps1`. The mobile TLS listener binds to laptop loopback port 8767. Enrollment configures an ADB reverse port and stores a random, device-specific credential encrypted with Android Keystore. The laptop stores its digest. Re-running enrollment rotates the mobile credential. Reconnect USB forwarding after a cable reconnection with `adb -s YOUR_SERIAL reverse tcp:8767 tcp:8767`, or run the enrollment script again.

The phone trusts the bundled public certificate only for localhost. WebView navigation is restricted to this HTTPS origin. Camera, contacts, location and storage permissions are unnecessary. Android microphone access also requires the trusted page to request audio. No contacts, account settings or messaging actions are exposed by this app.

[APK](../android/build/OmniDot.apk) · [Physical Android verification](ANDROID_EVIDENCE.md) · [Voice setup](LIVE_VOICE.md)

## Live hardware evidence

The Android 15 floating service remained active after launching LinkedIn in 905 ms. The result was observed with hands-free mode enabled and the device microphone in use. The USB-linked gateway continues to perform authorized Android execution. [Recorded session status](evidence/native-floating-live.json)
