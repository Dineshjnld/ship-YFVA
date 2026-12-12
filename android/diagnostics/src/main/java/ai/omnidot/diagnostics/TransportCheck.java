package ai.omnidot.diagnostics;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import java.net.URI;
import java.net.URL;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLParameters;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;

/** Tests this handset's TLS paths. The package has no microphone permission. */
public final class TransportCheck extends Instrumentation {
    private final CountDownLatch done = new CountDownLatch(1);
    private volatile boolean metadata;
    private volatile int bytes;
    private volatile String evidence = "timeout";
    private volatile String input = "", output = "";
    private long started, firstAudio;
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    private static String gateway() {
        HttpsURLConnection conn = null;
        try {
            conn = (HttpsURLConnection)new URL("https://localhost:8767/operator/state").openConnection();
            conn.setConnectTimeout(4000); conn.setReadTimeout(4000);
            conn.setInstanceFollowRedirects(false);
            int status = conn.getResponseCode();
            return status == 403 ? "TLS verified; unauthenticated request denied" : "unexpected HTTP " + status;
        } catch (Exception ex) { return ex.getClass().getSimpleName(); }
        finally { if (conn != null) conn.disconnect(); }
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        result.putString("mobile_gateway", gateway());
        WebSocketClient ws = new WebSocketClient(URI.create("wss://api.elevenlabs.io/v1/convai/conversation?agent_id=OMNIDOT_AGENT_ID_PLACEHOLDER"), new Draft_6455(), null, 10000) {
            @Override protected void onSetSSLParameters(SSLParameters parameters) {
                super.onSetSSLParameters(parameters);
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
            }
            @Override public void onOpen(ServerHandshake handshake) { send("{\"type\":\"conversation_initiation_client_data\"}"); }
            @Override public void onMessage(String message) {
                try {
                    JSONObject msg = new JSONObject(message);
                    if ("conversation_initiation_metadata".equals(msg.optString("type"))) {
                        JSONObject info = msg.getJSONObject("conversation_initiation_metadata_event");
                        input = info.optString("user_input_audio_format","pcm_16000");
                        output = info.optString("agent_output_audio_format","");
                        metadata = !info.optString("conversation_id","").isEmpty();
                    } else if ("audio".equals(msg.optString("type")) && bytes == 0) {
                        bytes = Base64.decode(msg.getJSONObject("audio_event").getString("audio_base_64"), Base64.DEFAULT).length;
                        firstAudio = SystemClock.elapsedRealtime() - started;
                        evidence = "hosted_greeting_received";
                        done.countDown();
                    } else if ("ping".equals(msg.optString("type"))) {
                        send(new JSONObject().put("type","pong").put("event_id",msg.getJSONObject("ping_event").getLong("event_id")).toString());
                    }
                } catch (Exception ex) { evidence = "invalid_event"; done.countDown(); }
            }
            @Override public void onClose(int code, String ignored, boolean remote) {
                if (bytes == 0 && "timeout".equals(evidence)) evidence = "websocket_close_" + code;
                done.countDown();
            }
            @Override public void onError(Exception ex) { evidence = ex.getClass().getSimpleName(); done.countDown(); }
        };
        try {
            started = SystemClock.elapsedRealtime();
            ws.connect();
            done.await(18, TimeUnit.SECONDS);
        } catch (Exception ex) { evidence = ex.getClass().getSimpleName(); }
        finally { ws.close(); }
        result.putString("voice_transport",evidence);
        result.putString("formats",input + " / " + output);
        result.putBoolean("metadata_received",metadata);
        result.putInt("first_audio_bytes",bytes);
        result.putLong("first_audio_ms",firstAudio);
        finish(metadata && bytes > 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED,result);
    }
}
