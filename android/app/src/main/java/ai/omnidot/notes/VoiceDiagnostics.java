package ai.omnidot.notes;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** One handset-local diagnostic. Only app-authored status literals may cross this boundary. */
final class VoiceDiagnostics {
    static final String TIME = "at";
    private static final Set<String> SAFE = new HashSet<>(Arrays.asList(
            "Another voice session is active.", "The voice connection could not continue.",
            "Voice connection ended.", "Voice connection unavailable.", "Voice connection timed out.",
            "Voice tool request limit reached.", "The voice provider reported a connection error.",
            "Voice connection stalled.", "Audio is unavailable. Check microphone access and output.",
            "The enrolled device gateway disconnected.", "Invalid voice tool request.",
            "Check the enrolled gateway, network and microphone permission.", "Voice connection lost.",
            "Voice permissions changed.", "Enable floating voice permissions in OmniDot.",
            "Android could not start the microphone foreground service.",
            "Android could not attach the floating voice controls.",
            "OmniDot could not initialize the voice client.",
            "Android could not open the floating voice service.",
            "Phone enrollment unavailable. Relink this phone from the laptop.",
            "ElevenLabs returned an unsupported voice event.",
            "ElevenLabs rejected the session. Check agent access and account limits.",
            "The ElevenLabs voice service could not continue.",
            "Timed out waiting for ElevenLabs voice metadata.",
            "Voice connected, but local handset pairing or audio setup timed out.",
            "ElevenLabs negotiated an unsupported audio format. Configure PCM audio.",
            "The laptop cannot see this enrolled phone. Check USB debugging and reconnect.",
            "The local gateway could not pair this conversation.",
            "Android denied microphone access. Open OmniDot and allow Microphone while using the app.",
            "Android could not start its microphone or speaker. End other recording or calling apps and retry.",
            "Native voice setup failed. Check handset enrollment and retry.",
            "Could not verify ElevenLabs HTTPS. Check the phone clock, VPN and network.",
            "The phone cannot resolve api.elevenlabs.io. Check DNS or network.",
            "Timed out connecting to ElevenLabs. Check mobile data or Wi-Fi.",
            "ElevenLabs rejected the WebSocket handshake. Check agent access and network restrictions.",
            "The phone could not establish a voice connection to ElevenLabs.",
            "The local gateway rejected this phone or session. Relink the phone from the laptop.",
            "Local device state changed. Check the USB connection and start again.",
            "Cannot unlock the phone enrollment. Relink it from the laptop.",
            "The local gateway certificate did not match. Install the APK built for this laptop.",
            "Cannot reach the encrypted laptop gateway on port 8767. Check the USB link and gateway."
    ));
    static SharedPreferences store(Context c) { return c.getSharedPreferences("floating-voice-status",Context.MODE_PRIVATE); }
    static String safeMessage(String reason) {
        if (reason==null || reason.isEmpty() || reason.equals("Voice session ended.") || reason.equals("The device session has ended.")) return "";
        if (reason.matches("ElevenLabs WebSocket disconnected \\(code [0-9]{4}\\)\\.")
                || reason.matches("Local device gateway returned HTTP [0-9]{3}\\.")) return reason;
        return SAFE.contains(reason) ? reason : "The voice session encountered a connection or device error.";
    }
    static void record(Context c,String safe) {
        String message=safeMessage(safe);
        if (!message.isEmpty()) store(c).edit().putString("message",message).putLong(TIME,System.currentTimeMillis()).apply();
    }
    private VoiceDiagnostics() { }
}
