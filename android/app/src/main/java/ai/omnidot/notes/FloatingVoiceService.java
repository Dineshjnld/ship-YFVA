package ai.omnidot.notes;

import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

/** User-started microphone foreground service. The notification and bubble share one stop path. */
public final class FloatingVoiceService extends Service implements NativeVoiceSession.Listener, VoiceOverlayWindow.Actions {
    static final String START = "ai.omnidot.voice.START", EXPAND = "ai.omnidot.voice.EXPAND", STOP = "ai.omnidot.voice.STOP";
    private static final String CHANNEL = "omnidot_live_voice";
    private static final int NOTIFICATION = 7303;
    private static volatile boolean active;
    private final Handler main = new Handler(Looper.getMainLooper());
    private NativeVoiceSession voice;
    private VoiceOverlayWindow overlay;
    private AppOpsManager ops;
    private boolean ended, muted, handsFree;
    private String state = "Connecting", proposal = "", description = "";
    private final AppOpsManager.OnOpChangedListener changed = (op,pkg) -> main.post(() -> {
        if (!ended && active && !permitted()) end("Voice permissions changed.");
    });
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { end(""); }
    };
    private boolean watchingScreen;
    static boolean running() { return active; }
    @Override public IBinder onBind(Intent intent) { return null; }
    private boolean permitted() {
        return Settings.canDrawOverlays(this) &&
                checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        String command = intent == null ? "" : intent.getAction();
        android.os.ResultReceiver confirmation = intent==null ? null : intent.getParcelableExtra("confirmation");
        if (STOP.equals(command)) { end(""); return START_NOT_STICKY; }
        if (ended || (!START.equals(command) && !EXPAND.equals(command))) {
            if (confirmation!=null) confirmation.send(android.app.Activity.RESULT_CANCELED,null);
            if (!active) stopSelf();
            return START_NOT_STICKY;
        }
        if (active) {
            if (confirmation!=null) confirmation.send(android.app.Activity.RESULT_OK,null);
            if (overlay!=null && EXPAND.equals(command)) overlay.expand();
            return START_NOT_STICKY;
        }
        if (!START.equals(command) || !permitted()) {
            if (confirmation!=null) confirmation.send(android.app.Activity.RESULT_CANCELED,null);
            end("Enable floating voice permissions in OmniDot."); return START_NOT_STICKY;
        }
        String startupFailure="Android could not start the microphone foreground service.";
        try {
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Live voice sessions",NotificationManager.IMPORTANCE_LOW));
            if (Build.VERSION.SDK_INT>=30) startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(NOTIFICATION,notification());
            active=true;
            ops=getSystemService(AppOpsManager.class);
            ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, getPackageName(), changed);
            ops.startWatchingMode(AppOpsManager.OPSTR_RECORD_AUDIO, getPackageName(), changed);
            if (Build.VERSION.SDK_INT>=33) registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF));
            watchingScreen=true;
            startupFailure="Android could not attach the floating voice controls.";
            overlay=new VoiceOverlayWindow(this,this);
            overlay.show();
            startupFailure="OmniDot could not initialize the voice client.";
            voice=new NativeVoiceSession(this,this);
            voice.start();
            if (confirmation!=null) confirmation.send(android.app.Activity.RESULT_OK,null);
        } catch (RuntimeException failure) {
            if (confirmation!=null) confirmation.send(android.app.Activity.RESULT_CANCELED,null);
            end(startupFailure);
        }
        return START_NOT_STICKY;
    }

    private Notification notification() {
        int immutable=PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,FloatingVoiceService.class).setAction(STOP),immutable);
        PendingIntent show=PendingIntent.getActivity(this,2,new Intent(this,FloatingVoiceActivity.class),immutable);
        Notification.Builder builder=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("OmniDot floating voice")
                .setContentText(muted ? "Microphone muted" : "Voice session active")
                .setCategory(Notification.CATEGORY_SERVICE).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true)
                .setContentIntent(show)
                .addAction(new Notification.Action.Builder(null,"Stop voice",stop).build());
        if (Build.VERSION.SDK_INT>=31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return builder.build();
    }
    private void update() {
        if (overlay!=null && !ended) overlay.update(state,muted,handsFree,proposal,description);
    }
    @Override public void onState(String value) {
        if (ended) return;
        state=value;
        update();
    }
    @Override public void onApproval(String taskId,String exactDescription) {
        if (ended) return;
        proposal=taskId == null ? "" : taskId;
        description=exactDescription == null ? "" : exactDescription;
        if (description.isEmpty()) proposal="";
        update();
    }
    @Override public void onCaption(boolean user, String text) {
        if (!ended && overlay != null) overlay.onCaption(user, text);
    }
    @Override public void allowCurrentApp() {
        if (ended || overlay == null) return;
        if (voice == null) overlay.onAppAllowed("", "");
        else voice.allowCurrentApp();
    }
    @Override public void onAppAllowed(String label, String packageName) {
        if (!ended && overlay != null) overlay.onAppAllowed(label, packageName);
    }
    @Override public void onEnded(String reason) { end(reason); }

    @Override public void toggleMute() {
        if (ended || voice==null) return;
        muted=!muted;
        voice.setMuted(muted);
        update();
        getSystemService(NotificationManager.class).notify(NOTIFICATION,notification());
    }
    @Override public void readScreen() {
        if (ended || voice==null) return;
        overlay.collapse();
        voice.readScreen();
    }
    @Override public void toggleHandsFree() {
        if (ended || voice==null) return;
        voice.setHandsFree(!handsFree);
    }
    @Override public void onHandsFree(boolean enabled) {
        if (ended) return;
        handsFree=enabled;
        update();
    }
    @Override public void decide(String taskId,boolean approve) {
        if (ended || voice==null || proposal.isEmpty() || !proposal.equals(taskId)) return;
        // The gateway clears the pending ID after success; a transport failure stays reviewable.
        overlay.collapse();
        voice.decide(taskId,approve);
    }
    @Override public void stopVoice() { end(""); }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (overlay!=null) overlay.reposition();
    }
    private void end(String reason) {
        if (ended) return;
        ended=true;
        active=false;
        main.removeCallbacksAndMessages(null);
        if (voice!=null) {
            NativeVoiceSession closing=voice; voice=null;
            try { closing.stop(); } catch (RuntimeException ignored) { }
        }
        if (overlay!=null) {
            try { overlay.close(); } catch (RuntimeException ignored) { }
            overlay=null;
        }
        if (ops!=null) {
            try { ops.stopWatchingMode(changed); } catch (RuntimeException ignored) { }
            ops=null;
        }
        if (watchingScreen) {
            try { unregisterReceiver(screenOff); } catch (IllegalArgumentException ignored) { }
            watchingScreen=false;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        String safe=VoiceDiagnostics.safeMessage(reason);
        if (!safe.isEmpty()) {
            VoiceDiagnostics.record(this,safe);
            Toast.makeText(this,safe,Toast.LENGTH_LONG).show();
        }
    }
    @Override public void onDestroy() { end(""); super.onDestroy(); }
}
