package ai.omnidot.notes;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLParameters;

/** One host conversation bound to one explicitly started foreground-service session. */
final class NativeVoiceSession {
    interface Listener {
        void onState(String state);
        void onApproval(String taskId, String description);
        void onHandsFree(boolean enabled);
        default void onCaption(boolean user, String text) {}
        default void onAppAllowed(String label, String packageName) {}
        void onEnded(String reason);
    }
    private static final String AGENT = "OMNIDOT_AGENT_ID_PLACEHOLDER";
    private static final String MOBILE = "https://localhost:8767/operator/";
    private static final AtomicReference<NativeVoiceSession> OWNER = new AtomicReference<>();
    private static final Set<String> TOOLS = new HashSet<>(Arrays.asList(
        "browser_pair_session", "browser_execute_android_task", "browser_get_task_status",
        "browser_list_supported_apps", "browser_cancel_task", "browser_get_screen_context"));
    private final Context context;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService operations = Executors.newSingleThreadScheduledExecutor();
    private final AtomicBoolean ended = new AtomicBoolean();
    private volatile boolean paired;
    private volatile boolean ready;
    private volatile boolean muted;
    private volatile boolean handsFree;
    private volatile String pendingId = "";
    private volatile String conversationId = "";
    private volatile WebSocketClient socket;
    private volatile PcmAudio audio;
    private volatile long lastInterrupt;
    private final ArrayDeque<byte[]> greeting = new ArrayDeque<>();
    private int greetingBytes;
    private final AtomicInteger queuedTools = new AtomicInteger();
    private long outputBacklogSince;
    private String lastState = "";
    private String awaitingOutcome = "";
    private int unavailablePolls;

    NativeVoiceSession(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }
    void start() {
        if (ended.get()) return;
        if (!OWNER.compareAndSet(null, this)) {
            if (OWNER.get() != this) finish("Another voice session is active.");
            return;
        }
        state("Connecting");
        submit(() -> {
            try {
                if (LinkActivity.token(context).isEmpty()) throw new IllegalStateException();
            } catch (Exception ex) {
                throw new StageFailure("Phone enrollment unavailable. Relink this phone from the laptop.");
            }
            WebSocketClient client = new WebSocketClient(URI.create(
                "wss://api.elevenlabs.io/v1/convai/conversation?agent_id=" + AGENT),
                new Draft_6455(), null, 10000) {
                @Override protected void onSetSSLParameters(SSLParameters parameters) {
                    super.onSetSSLParameters(parameters);
                    parameters.setEndpointIdentificationAlgorithm("HTTPS");
                }
                @Override public void onOpen(ServerHandshake handshake) {
                    if (ended.get()) { closeTransport(this); return; }
                    sendJson(object("type", "conversation_initiation_client_data"));
                }
                @Override public void onMessage(String message) {
                    if (ended.get()) return;
                    try { receive(new JSONObject(message)); }
                    catch (Exception ex) { finish(ex instanceof StageFailure ? ex.getMessage() :
                        "ElevenLabs returned an unsupported voice event."); }
                }
                @Override public void onClose(int code, String ignored, boolean remote) {
                    finish(code == 1000 ? "Voice session ended." :
                        code == 1008 ? "ElevenLabs rejected the session. Check agent access and account limits." :
                        code == 1011 ? "The ElevenLabs voice service could not continue." :
                        "ElevenLabs WebSocket disconnected (code " + code + ").");
                }
                @Override public void onError(Exception ex) { finish(hostedFailure(ex)); }
            };
            client.setTcpNoDelay(true);
            client.setConnectionLostTimeout(20);
            synchronized (this) {
                if (ended.get()) return;
                socket = client;
                client.connect();
            }
            operations.schedule(() -> {
                if (!ready) finish(conversationId.isEmpty() ? "Timed out waiting for ElevenLabs voice metadata." :
                    "Voice connected, but local handset pairing or audio setup timed out.");
            }, 22, TimeUnit.SECONDS);
        });
    }

    private void receive(JSONObject event) throws Exception {
        String type = event.getString("type");
        if (type.equals("ping")) {
            sendJson(object("type","pong","event_id",event.getJSONObject("ping_event").getLong("event_id")));
        } else if (type.equals("conversation_initiation_metadata")) {
            JSONObject info = event.getJSONObject("conversation_initiation_metadata_event");
            if (!conversationId.isEmpty()) throw new IllegalStateException();
            conversationId = info.getString("conversation_id");
            if (!conversationId.matches("[A-Za-z0-9_-]{1,128}")) throw new IllegalStateException();
            int input = pcmRate(info.optString("user_input_audio_format","pcm_16000"));
            int output = pcmRate(info.getString("agent_output_audio_format"));
            submit(() -> bindAndListen(input, output));
        } else if (type.equals("user_transcript") || type.equals("agent_response")) {
            boolean fromUser = type.equals("user_transcript");
            JSONObject payload = event.optJSONObject(fromUser ? "user_transcription_event" : "agent_response_event");
            if (payload != null) {
                String raw = payload.optString(fromUser ? "user_transcript" : "agent_response","");
                String line = raw.replaceAll("[\\p{Cc}\\p{Cf}\\s]+"," ").trim();
                if (line.codePointCount(0,line.length()) > 300)
                    line = line.substring(0,line.offsetByCodePoints(0,299)) + "…";
                final String caption = line;
                if (!caption.isEmpty()) post(() -> listener.onCaption(fromUser,caption));
            }
        } else if (type.equals("client_tool_call")) {
            JSONObject call = event.getJSONObject("client_tool_call");
            if (queuedTools.incrementAndGet() > 8) { finish("Voice tool request limit reached."); return; }
            submit(() -> {
                try { handleTool(call); }
                finally { queuedTools.decrementAndGet(); }
            });
        } else if (type.equals("interruption")) {
            lastInterrupt = event.getJSONObject("interruption_event").getLong("event_id");
            synchronized (this) {
                greeting.clear();
                greetingBytes = 0;
                if (audio != null) audio.interrupt();
            }
        } else if (type.equals("audio")) {
            JSONObject packet = event.getJSONObject("audio_event");
            if (packet.getLong("event_id") >= lastInterrupt) {
                String encoded = packet.getString("audio_base_64");
                if (encoded.length() > 350000) throw new IllegalStateException();
                byte[] bytes = Base64.decode(encoded, Base64.DEFAULT);
                synchronized (this) {
                    if (ended.get()) return;
                    if (audio != null) audio.enqueue(bytes);
                    else {
                        greetingBytes += bytes.length;
                        if (greetingBytes > 1048576) throw new IllegalStateException();
                        greeting.add(bytes);
                    }
                }
            }
        } else if (type.equals("client_error")) {
            finish("The voice provider reported a connection error.");
        }
    }
    private static int pcmRate(String format) throws StageFailure {
        if (!format.matches("pcm_(8000|16000|22050|24000|32000|44100|48000)"))
            throw new StageFailure("ElevenLabs negotiated an unsupported audio format. Configure PCM audio.");
        return Integer.parseInt(format.substring(4));
    }
    private void bindAndListen(int input, int output) throws Exception {
        JSONArray devices = gateway("devices", null).getJSONArray("devices");
        if (ended.get()) return;
        if (devices.length() != 1) throw new StageFailure("The laptop cannot see this enrolled phone. Check USB debugging and reconnect.");
        gateway("pair", object("serial", devices.getString(0)));
        String code = gateway("state", null).getString("pairing_code");
        if (ended.get()) return;
        JSONObject reply = gateway("voice/pair_session", object("conversation_id", conversationId,"pairing_code",code));
        if (!"paired".equals(reply.optString("status"))) throw new StageFailure("The local gateway could not pair this conversation.");
        paired = true;
        // If stop() raced a pending pair request, revoke the resulting lease here.
        if (ended.get()) { revoke(); return; }
        synchronized (this) {
            if (ended.get()) return;
            try {
                PcmAudio live = new PcmAudio(context, input, output, new PcmAudio.Events() {
                    public void captured(byte[] data) {
                        WebSocketClient current = socket;
                        if (muted || ended.get() || current == null || !current.isOpen()) return;
                        // A stalled uplink cannot accumulate unbounded live audio.
                        if (current.hasBufferedData()) {
                            long now = SystemClock.elapsedRealtime();
                            if (outputBacklogSince == 0) outputBacklogSince = now;
                            if (now - outputBacklogSince > 2500) finish("Voice connection stalled.");
                            return;
                        }
                        outputBacklogSince = 0;
                        sendJson(object("user_audio_chunk", Base64.encodeToString(data, Base64.NO_WRAP)));
                    }
                    public void speaking(boolean active) { voiceState(active); }
                    public void failed() { finish("Audio is unavailable. Check microphone access and output."); }
                });
                audio = live;
                live.mute(muted);
                live.start();
                while (!greeting.isEmpty()) live.enqueue(greeting.remove());
                greetingBytes = 0;
                ready = true;
            } catch (SecurityException ex) {
                throw new StageFailure("Android denied microphone access. Open OmniDot and allow Microphone while using the app.");
            } catch (RuntimeException ex) {
                throw new StageFailure("Android could not start its microphone or speaker. End other recording or calling apps and retry.");
            }
        }
        sendJson(object("type","contextual_update","text","The enrolled Android app just received a successful pairing result for this conversation. Use browser_list_supported_apps for its scope. The operator's separate approval controls remain in force."));
        voiceState(false);
        post(() -> listener.onHandsFree(false));
        operations.scheduleWithFixedDelay(this::monitor, 0, 2, TimeUnit.SECONDS);
    }
    private void monitor() {
        if (ended.get()) return;
        try {
            JSONObject snapshot = gateway("state", null);
            if (snapshot.optBoolean("stopped") || !conversationId.equals(snapshot.optString("session"))) {
                finish("The device session has ended."); return;
            }
            unavailablePolls = 0;
            boolean granted = snapshot.optBoolean("hands_free", false);
            if (granted != handsFree) {
                handsFree = granted;
                post(() -> listener.onHandsFree(granted));
            }
            JSONArray pending = snapshot.optJSONArray("pending");
            JSONObject next = pending == null ? null : pending.optJSONObject(0);
            String nextId = next == null ? "" : next.getString("id");
            if (!pendingId.equals(nextId)) {
                pendingId = nextId;
                String description = next == null ? "" : describe(next);
                post(() -> listener.onApproval(nextId, description));
                voiceState(false);
            }
            JSONArray tasks = snapshot.optJSONArray("tasks");
            JSONObject latest = tasks == null ? null : tasks.optJSONObject(0);
            if (!awaitingOutcome.isEmpty() && latest != null && awaitingOutcome.equals(latest.optString("id"))
                    && terminal(latest)) {
                awaitingOutcome = "";
                sendJson(object("type","user_message","text",
                    "Check the actual terminal status of my task now and tell me its outcome."));
            }
        } catch (Exception ex) {
            if (++unavailablePolls >= 2) finish(ex instanceof StageFailure ? ex.getMessage() :
                "The enrolled device gateway disconnected.");
        }
    }
    private static String describe(JSONObject task) {
        String action = task.optString("action");
        String query = task.optString("query"), location = task.optString("location");
        if ("open_result".equals(action)) return "Open visible YouTube video " + query + " on screen " + location;
        if ("tap_visible".equals(action)) {
            String label = task.optString("target_label","");
            return "Tap visible control " + query + (label.isEmpty() ? "" : " (“" + label + "”)")
                + "\nScreen " + location;
        }
        if ("open_app".equals(action)) return "Open approved app “" + query + "”";
        if ("scroll_down".equals(action)) return "Scroll down in the current app";
        if ("scroll_up".equals(action)) return "Scroll up in the current app";
        if ("create_note".equals(action)) return "Create OmniDot note “" + query + "”\n" + location;
        String text = "search_jobs".equals(action) ? "Search LinkedIn Jobs" :
                      "open_notes".equals(action) ? "Open OmniDot Notes" : action.replace('_',' ');
        if (!query.isEmpty()) text += "\n" + query;
        if (!location.isEmpty()) text += "\n" + location;
        return text;
    }

    private void handleTool(JSONObject call) {
        String callId = call.optString("tool_call_id");
        String name = call.optString("tool_name");
        if (!callId.matches("[A-Za-z0-9._:-]{1,100}")) { finish("Invalid voice tool request."); return; }
        try {
            if (!paired || !TOOLS.contains(name)) throw new IllegalArgumentException();
            JSONObject args = call.optJSONObject("parameters");
            if (args == null) args = new JSONObject();
            Set<String> allowed = new HashSet<>();
            if ("browser_execute_android_task".equals(name)) allowed.addAll(Arrays.asList("action","query","location"));
            if ("browser_pair_session".equals(name)) allowed.add("pairing_code");
            JSONObject body = object("conversation_id", conversationId);
            Iterator<String> keys = args.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!allowed.contains(key) || !(args.get(key) instanceof String)) throw new IllegalArgumentException();
                body.put(key,args.getString(key));
            }
            JSONObject result;
            if ("browser_pair_session".equals(name)) {
                // Only the already-enrolled, locally bound conversation reaches this branch.
                JSONObject state = gateway("state", null);
                if (state.optBoolean("stopped") || !conversationId.equals(state.optString("session"))) throw new IllegalStateException();
                result = object("status","paired");
            } else {
                if ("browser_execute_android_task".equals(name)) body.put("request_id",callId);
                result = gateway("voice/" + name.substring(8),body);
            }
            if ("browser_execute_android_task".equals(name)) awaitingOutcome = result.optString("id","");
            if ("browser_get_task_status".equals(name) && awaitingOutcome.equals(result.optString("id"))
                    && terminal(result)) awaitingOutcome = "";
            toolReply(callId, result.toString(), false);
            monitor();
        } catch (GatewayFailure ex) {
            String msg = ex.status == 422 ? "Clarify the action or requested fields." :
                ex.status == 409 ? "The screen or device state changed. Get a fresh observation." :
                ex.status == 404 ? "The requested task was not found." : "The local gateway denied this operation.";
            toolReply(callId,msg,true);
        } catch (Exception ex) { toolReply(callId,"The device operation was unavailable.", true); }
    }
    private void toolReply(String id, String result, boolean error) {
        sendJson(object("type","client_tool_result","tool_call_id",id,"result",result,"is_error",error));
    }
    private static boolean terminal(JSONObject task) {
        String state = task.optString("status");
        return state.equals("verified") || state.equals("failed") || state.equals("cancelled")
            || state.equals("blocked") || state.equals("expired");
    }
    void setMuted(boolean value) {
        if (ended.get()) return;
        muted = value;
        PcmAudio live = audio;
        if (live != null) live.mute(value);
        if (ready) voiceState(false);
    }
    void readScreen() {
        if (ready && !ended.get()) sendJson(object("type","user_message","text",
            "Inspect the currently displayed screen using the permitted screen-context tool, and describe what is visible."));
    }
    void decide(String taskId, boolean approve) {
        if (taskId == null || taskId.isEmpty() || !taskId.equals(pendingId)) return;
        submit(() -> {
            try {
                gateway(approve ? "voice/approve_task" : "voice/deny_task", object("conversation_id",conversationId,"task_id",taskId));
                sendJson(object("type","contextual_update","text",approve ?
                    "The local operator approved the pending proposal. Check its task status before reporting completion." :
                    "The local operator denied the pending proposal. Do not retry it."));
            } catch (Exception ex) { state("Review expired"); }
            monitor();
        });
    }
    void setHandsFree(boolean enabled) {
        if (!ready || ended.get()) return;
        submit(() -> {
            try {
                gateway("voice/set_hands_free",object("conversation_id",conversationId,"enabled",enabled));
                handsFree = enabled;
                post(() -> listener.onHandsFree(enabled));
                state(enabled ? "Hands-free enabled" : "Hands-free disabled");
            } catch (Exception ex) { state("Hands-free setting unavailable"); }
        });
    }
    void allowCurrentApp() {
        if (!ready || ended.get()) { post(() -> listener.onAppAllowed("","")); return; }
        submit(() -> {
            try {
                JSONObject result = gateway("allow_current", object("conversation_id",conversationId));
                String label = result.optString("label","");
                String pkg = result.optString("package","");
                post(() -> listener.onAppAllowed(label,pkg));
                if (!label.isEmpty() && !pkg.isEmpty()) sendJson(object("type","contextual_update","text",
                    "The operator updated this lease's approved applications. Refresh list_supported_apps before the next generic app launch."));
            } catch (Exception ex) { post(() -> listener.onAppAllowed("","")); }
        });
    }
    void stop() { finish("Voice session ended."); }

    private void voiceState(boolean speaking) {
        state(!pendingId.isEmpty() ? "Awaiting approval" : muted ? "Muted" : speaking ? "Speaking" : "Listening");
    }
    private synchronized void state(String value) {
        if (lastState.equals(value)) return;
        lastState = value;
        post(() -> listener.onState(value));
    }
    private void post(Runnable callback) { ui.post(() -> { if (!ended.get()) callback.run(); }); }
    private interface Job { void run() throws Exception; }
    private void submit(Job job) {
        if (ended.get()) return;
        try {
            operations.execute(() -> {
                if (ended.get()) return;
                try { job.run(); }
                catch (Exception ex) { finish(ex instanceof StageFailure ? ex.getMessage() :
                    "Native voice setup failed. Check handset enrollment and retry."); }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }
    private void sendJson(JSONObject message) {
        WebSocketClient current = socket;
        if (!ended.get() && current != null && current.isOpen()) {
            try { current.send(message.toString()); }
            catch (RuntimeException ex) { finish("Voice connection lost."); }
        }
    }
    private void finish(String reason) {
        if (!ended.compareAndSet(false,true)) return;
        PcmAudio live;
        WebSocketClient current;
        synchronized (this) {
            live = audio; audio = null; current = socket; socket = null;
            greeting.clear(); greetingBytes = 0;
        }
        if (live != null) live.stop();
        if (current != null) closeTransport(current);
        operations.shutdownNow();
        OWNER.compareAndSet(this,null);
        if (paired) new Thread(this::revoke,"OmniDot revoke").start();
        ui.post(() -> listener.onEnded(reason));
    }
    private void revoke() {
        try { gateway("voice/end_session",object("conversation_id",conversationId)); }
        catch (Exception ignored) {} // A disconnected lease also expires at the gateway.
    }
    private static void closeTransport(WebSocketClient client) {
        new Thread(() -> {
            try { client.close(); } catch (RuntimeException ignored) {}
            // close() has no writer thread to notify while DNS / TLS setup is pending.
            Socket raw = client.getSocket();
            if (raw != null) try { raw.close(); } catch (java.io.IOException ignored) {}
        }, "OmniDot socket cleanup").start();
    }
    private static boolean causedBy(Throwable error, Class<?> type) {
        for (int i=0; error != null && i<8; i++,error=error.getCause()) if (type.isInstance(error)) return true;
        return false;
    }
    private static String hostedFailure(Exception ex) {
        if (causedBy(ex,javax.net.ssl.SSLException.class))
            return "Could not verify ElevenLabs HTTPS. Check the phone clock, VPN and network.";
        if (causedBy(ex,java.net.UnknownHostException.class)) return "The phone cannot resolve api.elevenlabs.io. Check DNS or network.";
        if (causedBy(ex,java.net.SocketTimeoutException.class)) return "Timed out connecting to ElevenLabs. Check mobile data or Wi-Fi.";
        if (causedBy(ex,org.java_websocket.exceptions.InvalidHandshakeException.class))
            return "ElevenLabs rejected the WebSocket handshake. Check agent access and network restrictions.";
        return "The phone could not establish a voice connection to ElevenLabs.";
    }
    private static class StageFailure extends Exception {
        StageFailure(String safeMessage) { super(safeMessage); }
    }
    private static final class GatewayFailure extends StageFailure {
        final int status;
        GatewayFailure(int status) {
            super(status == 401 || status == 403 ? "The local gateway rejected this phone or session. Relink the phone from the laptop." :
                status == 409 ? "Local device state changed. Check the USB connection and start again." :
                "Local device gateway returned HTTP " + status + ".");
            this.status = status;
        }
    }
    private JSONObject gateway(String path, JSONObject body) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection)new URL(MOBILE + path).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(3000); connection.setReadTimeout(8000);
            String token;
            try { token = LinkActivity.token(context); }
            catch (Exception ex) { throw new StageFailure("Cannot unlock the phone enrollment. Relink it from the laptop."); }
            connection.setRequestProperty("Cookie","__Host-omnidot=" + token);
            connection.setRequestProperty("X-Operator-Key","native-console");
            if (body != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type","application/json");
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
            }
            int status = connection.getResponseCode();
            if (status != 200) throw new GatewayFailure(status);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] bytes = new byte[4096];
                int n;
                while ((n = in.read(bytes)) != -1) {
                    if (buffer.size() + n > 131072) throw new IllegalStateException();
                    buffer.write(bytes,0,n);
                }
            }
            return new JSONObject(buffer.toString("UTF-8"));
        } catch (javax.net.ssl.SSLException ex) {
            throw new StageFailure("The local gateway certificate did not match. Install the APK built for this laptop.");
        } catch (java.io.IOException ex) {
            throw new StageFailure("Cannot reach the encrypted laptop gateway on port 8767. Check the USB link and gateway.");
        } finally { connection.disconnect(); }
    }
    private static JSONObject object(Object... fields) {
        JSONObject value = new JSONObject();
        try {
            for (int i=0; i<fields.length; i+=2) value.put((String)fields[i],fields[i+1]);
        } catch (org.json.JSONException ex) { throw new IllegalArgumentException(ex); }
        return value;
    }
}
