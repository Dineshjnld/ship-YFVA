package ai.omnidot.notes;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Toast;

/** Only the visible onboarding screen may start a floating microphone session. */
public final class FloatingVoiceActivity extends Activity {
    private static final int MIC = 41, NOTIFY = 42;
    private boolean starting;

    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener diagnosticChange=(prefs,key) -> {
        if (VoiceDiagnostics.TIME.equals(key) && !isFinishing()) draw();
    };
    @Override protected void onResume() {
        super.onResume(); VoiceDiagnostics.store(this).registerOnSharedPreferenceChangeListener(diagnosticChange); draw();
    }
    @Override protected void onPause() {
        VoiceDiagnostics.store(this).unregisterOnSharedPreferenceChangeListener(diagnosticChange); super.onPause();
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == MIC || code == NOTIFY) draw();
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }
    private void settings(String action) {
        Intent intent = new Intent(action, Uri.parse("package:" + getPackageName()));
        try { startActivity(intent); }
        catch (ActivityNotFoundException failure) {
            Toast.makeText(this, "Open OmniDot in Android Settings to change this permission.", Toast.LENGTH_LONG).show();
        }
    }
    private void ask(String permission, int code) {
        String key = "asked_" + code;
        if (getPreferences(MODE_PRIVATE).getBoolean(key,false) && !shouldShowRequestPermissionRationale(permission)) {
            settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            return;
        }
        getPreferences(MODE_PRIVATE).edit().putBoolean(key,true).apply();
        requestPermissions(new String[]{permission},code);
    }
    private void draw() {
        NativeStyle ui = new NativeStyle(this);
        ui.button(ui.page, "Back to OmniDot", false, this::finish);
        ui.gap(ui.page, 24);
        ui.heading(ui.page, "Floating voice", 32);
        ui.gap(ui.page, 8);
        ui.text(ui.page, "Talk while you use another app. The floating pill shows your latest words or OmniDot’s reply. Drag it to move, or tap it for controls.", 16, NativeStyle.MUTED, false);
        ui.gap(ui.page, 22);
        if (FloatingVoiceService.running()) {
            ui.button(ui.page, "Show voice controls", true, () -> {
                startService(new Intent(this,FloatingVoiceService.class).setAction(FloatingVoiceService.EXPAND)); finish();
            });
            ui.gap(ui.page,8);
            ui.button(ui.page, "Stop voice", false, () -> {
                startService(new Intent(this,FloatingVoiceService.class).setAction(FloatingVoiceService.STOP)); finish();
            });
            return;
        }
        android.content.SharedPreferences diagnostics=VoiceDiagnostics.store(this);
        long timestamp=diagnostics.getLong(VoiceDiagnostics.TIME,0);
        if (timestamp>0) {
            LinearLayout previous=ui.card(ui.page,NativeStyle.PANEL);
            ui.heading(previous,"Last voice issue",19); ui.gap(previous,6);
            java.util.Date when=new java.util.Date(timestamp);
            String time=android.text.format.DateFormat.getMediumDateFormat(this).format(when)+" · "+
                    android.text.format.DateFormat.getTimeFormat(this).format(when);
            ui.text(previous,time,13,NativeStyle.MUTED,false); ui.gap(previous,4);
            ui.text(previous,VoiceDiagnostics.safeMessage(diagnostics.getString("message","")),15,NativeStyle.INK,false);
            ui.gap(ui.page,12);
        }
        boolean linked = ConsoleActivity.isLinked(this);
        boolean overlay = Settings.canDrawOverlays(this);
        boolean mic = granted(Manifest.permission.RECORD_AUDIO);
        if (!linked) {
            LinearLayout card = ui.card(ui.page, NativeStyle.PANEL);
            ui.heading(card,"Link this phone",20); ui.gap(card,6);
            ui.text(card,"Connect the phone by USB and run the OmniDot phone-link script on your laptop.",15,NativeStyle.MUTED,false);
            ui.gap(ui.page,12);
        }
        LinearLayout card = ui.card(ui.page, NativeStyle.PANEL);
        ui.heading(card, "Session permissions", 20); ui.gap(card, 12);
        ui.text(card, overlay ? "Display over other apps enabled" : "Choose OmniDot in Android Settings and enable display over other apps.", 15, NativeStyle.INK, false);
        if (!overlay) { ui.gap(card,8); ui.button(card,"Show over apps",false,() -> settings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); }
        ui.gap(card,16);
        ui.text(card, mic ? "Microphone permission granted" : "Microphone permission lets you speak to ElevenLabs during a session.",15,NativeStyle.INK,false);
        if (!mic) { ui.gap(card,8); ui.button(card,"Allow microphone",false,() -> ask(Manifest.permission.RECORD_AUDIO,MIC)); }
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            ui.gap(card,16);
            ui.text(card,"Optionally show a stop control in the notification drawer.",15,NativeStyle.MUTED,false);
            ui.gap(card,8);
            ui.button(card,"Show stop notification",false,() -> ask(Manifest.permission.POST_NOTIFICATIONS,NOTIFY));
        }
        ui.gap(ui.page,18);
        ui.button(ui.page,"Start floating voice",true,() -> {
            if (starting || !Settings.canDrawOverlays(this) || !granted(Manifest.permission.RECORD_AUDIO)) return;
            starting=true;
            try {
                // Android checks while-in-use microphone eligibility at promotion time.
                // Keep the activity visible until the service acknowledges startForeground.
                android.os.ResultReceiver confirmation = new android.os.ResultReceiver(
                        new android.os.Handler(android.os.Looper.getMainLooper())) {
                    @Override protected void onReceiveResult(int code, Bundle data) {
                        starting=false;
                        if (isDestroyed() || isFinishing()) return;
                        if (code==RESULT_OK) finish(); else draw();
                    }
                };
                startForegroundService(new Intent(this,FloatingVoiceService.class)
                        .setAction(FloatingVoiceService.START).putExtra("confirmation",confirmation));
            } catch (RuntimeException failure) {
                starting=false;
                VoiceDiagnostics.record(this,"Android could not open the floating voice service.");
                Toast.makeText(this,"Open OmniDot and try starting the session again.",Toast.LENGTH_LONG).show();
                draw();
            }
        }).setEnabled(linked && overlay && mic && !starting);
    }
}
