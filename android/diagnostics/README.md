# Phone transport check

The separate `ai.omnidot.diagnostics` APK requests Internet access only. It verifies the laptop's pinned HTTPS certificate over USB and expects the gateway to deny its unauthenticated request. It then establishes a real ElevenLabs conversation and counts the first synthesized greeting packet. It sends zero audio samples, saves no recording and does not open the main OmniDot app. The live provider connection can use existing voice credits.

With the regular APK built and the USB bridge running, run these commands from the repository root. Replace SERIAL with the authorized device serial.

```powershell
.venv/Scripts/python.exe android/build_diagnostics.py
adb -s SERIAL install -r -t android/build/OmniDotDiagnostics.apk
adb -s SERIAL shell am instrument -w -r ai.omnidot.diagnostics/.TransportCheck
```

On the Moto g45 5G the handset verified gateway TLS, received HTTP 403 without a token and completed the ElevenLabs WebSocket handshake. The provider negotiated PCM at 16 kHz in both directions. The first greeting packet contained 1,516 bytes and arrived 1,120 ms after connecting. This check covers handset networking and the hosted audio downlink. Starting live microphone capture requires consent in the main app.
