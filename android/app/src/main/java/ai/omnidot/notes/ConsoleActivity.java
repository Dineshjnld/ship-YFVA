package ai.omnidot.notes;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;

/** The laptop's pinned HTTPS origin is the only document allowed in this WebView. */
public final class ConsoleActivity extends Activity {
    private static final String ORIGIN = "https://localhost:8767";
    private WebView web;
    private LinearLayout root;
    private PermissionRequest audioRequest;
    private String topic, memo;

    public static boolean isLinked(Context ctx) {
        try { return !LinkActivity.token(ctx).isEmpty(); } catch (Exception ignored) { return false; }
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String value,int size) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(Color.rgb(227,237,239));
        t.setPadding(dp(14),dp(8),dp(14),dp(8)); return t;
    }
    private Button button(String label, View.OnClickListener action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setOnClickListener(action); return b;
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(12,22,25));
        getWindow().setNavigationBarColor(Color.rgb(12,22,25));
        memo = getIntent().getStringExtra("resume_context");
        topic = getIntent().getStringExtra("resume_topic");
        if(topic==null && memo!=null)topic=memo.split("\n",2)[0];
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(12,22,25)); setContentView(root);
        openBridge();
    }
    private boolean local(Uri uri) {
        return "https".equals(uri.getScheme()) && "localhost".equals(uri.getHost()) &&
               uri.getPort()==8767 && uri.getUserInfo()==null;
    }
    private void showHelp(String message) {
        root.removeAllViews();
        root.addView(text("Live console",28)); root.addView(text(message,16));
        root.addView(button("Try connection again",v -> openBridge()));
        root.addView(button("Back to OmniDot",v -> finish()));
    }
    private void openBridge() {
        String secret;
        try { secret = LinkActivity.token(this); } catch (Exception e) { secret=""; }
        if (secret.isEmpty()) {
            showHelp("Link this phone from the laptop first. Your saved notes and context are available from Home.");
            return;
        }
        root.removeAllViews();
        if (web != null) { web.destroy(); web=null; }
        LinearLayout bar=new LinearLayout(this);
        bar.addView(button("Ã¢â‚¬Â¹ Home",v -> finish()));
        bar.addView(text("Live console",19));
        bar.addView(button("Save topic",v -> saveVerifiedTopic()));
        root.addView(bar);
        if (topic!=null && !topic.isEmpty()) {
            root.addView(text(topic,15));
            root.addView(button("Use saved context",v -> new AlertDialog.Builder(this)
                .setTitle("Share saved context with voice?").setMessage("The following text will be available to ElevenLabs for this device session:\n\n"+memo.substring(0,Math.min(memo.length(),600)))
                .setNegativeButton("Cancel",null).setPositiveButton("Use context",(d,i)->resumeTopic()).show()));
        }
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(12,22,25));
        WebSettings prefs=web.getSettings();
        prefs.setJavaScriptEnabled(true); prefs.setDomStorageEnabled(true);
        prefs.setAllowFileAccess(false); prefs.setAllowContentAccess(false);
        prefs.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        prefs.setSupportMultipleWindows(false);
        CookieManager cookies=CookieManager.getInstance();
        cookies.setAcceptCookie(true); cookies.setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req) {
                if ("omnidot://floating-voice".equals(req.getUrl().toString()) && req.isForMainFrame()
                        && req.hasGesture() && view.getUrl()!=null && local(Uri.parse(view.getUrl()))) {
                    startActivity(new android.content.Intent(ConsoleActivity.this,FloatingVoiceActivity.class));
                    return true;
                }
                return !local(req.getUrl());
            }
            @Override public void onReceivedError(WebView view,WebResourceRequest req,WebResourceError err) {
                if(req.isForMainFrame()) showHelp("Connect the USB cable and start the OmniDot gateway on the linked laptop.");
            }
            @Override public void onReceivedHttpError(WebView view,WebResourceRequest req,WebResourceResponse res) {
                if(req.isForMainFrame() && res.getStatusCode()>=400) showHelp("The laptop could not authorize this phone. Link it again from the laptop.");
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest req) {
                if (!local(req.getOrigin()) || !java.util.Arrays.asList(req.getResources()).contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                    req.deny(); return;
                }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) {
                    req.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE}); return;
                }
                if (audioRequest!=null) audioRequest.deny();
                audioRequest=req;
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},7);
            }
            @Override public void onPermissionRequestCanceled(PermissionRequest req) {
                if(audioRequest==req) audioRequest=null;
            }
            @Override public boolean onJsConfirm(WebView view,String url,String message,JsResult result) {
                new AlertDialog.Builder(ConsoleActivity.this).setMessage(message)
                    .setNegativeButton("Cancel",(d,i)->result.cancel())
                    .setPositiveButton("Confirm",(d,i)->result.confirm())
                    .setOnCancelListener(d->result.cancel()).show();
                return true;
            }
        });
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        final WebView current=web;
        cookies.setCookie(ORIGIN+"/","__Host-omnidot="+secret+"; Path=/; Secure; HttpOnly; SameSite=Strict",
            accepted->{ if(accepted && web==current && !isFinishing()) current.loadUrl(ORIGIN+"/"); });
    }
    private void resumeTopic() {
        if(web==null || !local(Uri.parse(web.getUrl()==null?"":web.getUrl())))return;
        if(topic.length()>120 || topic.contains("\n")) {
            Toast.makeText(this,"Use a single-line saved topic up to 120 characters.",Toast.LENGTH_LONG).show();
            return;
        }
        final String selected = topic;
        new Thread(() -> {
            javax.net.ssl.HttpsURLConnection conn = null;
            String message="Could not resume the saved topic.";
            try {
                conn=(javax.net.ssl.HttpsURLConnection)new java.net.URL(ORIGIN+"/operator/resume_context").openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(3000); conn.setReadTimeout(3000);
                conn.setRequestMethod("POST"); conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type","application/json");
                conn.setRequestProperty("X-Operator-Key","native-console");
                conn.setRequestProperty("Cookie","__Host-omnidot="+LinkActivity.token(this));
                byte[] bytes=new JSONObject().put("topic",selected).put("text",memo.substring(0,Math.min(memo.length(),600))).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                try(java.io.OutputStream out=conn.getOutputStream()) {out.write(bytes);}
                int status=conn.getResponseCode();
                message=status==200?"Topic ready. Ask to search for the same topic.":
                    status==409?"Select and pair your phone in Device & access first.":"Topic could not be resumed.";
            } catch(Exception ignored) {
                message="Reconnect the phone to the linked laptop.";
            } finally {
                if(conn!=null)conn.disconnect();
            }
            final String notice=message;
            runOnUiThread(()->{if(!isFinishing())Toast.makeText(this,notice,Toast.LENGTH_LONG).show();});
        }).start();
    }
    private void saveVerifiedTopic() {
        new Thread(()->{
            javax.net.ssl.HttpsURLConnection conn=null;
            try {
                conn=(javax.net.ssl.HttpsURLConnection)new java.net.URL(ORIGIN+"/operator/state").openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(3000);conn.setReadTimeout(3000);
                conn.setRequestProperty("Cookie","__Host-omnidot="+LinkActivity.token(this));
                conn.setRequestProperty("X-Operator-Key","native-console");
                StringBuilder json=new StringBuilder();
                try(java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream(),java.nio.charset.StandardCharsets.UTF_8))){
                    String line;while((line=r.readLine())!=null)json.append(line);
                }
                JSONObject state=new JSONObject(json.toString());
                final String saved=state.optString("topic","");
                if(saved.isEmpty() || !"VERIFIED_TOOL_METADATA".equals(state.optString("topic_source"))) {
                    runOnUiThread(()->Toast.makeText(this,"Complete a verified search first.",Toast.LENGTH_LONG).show());return;
                }
                runOnUiThread(()->{
                    if(isFinishing())return;
                    new AlertDialog.Builder(this).setTitle("Save this search topic?")
                        .setMessage(saved+"\n\nThis replaces the task context saved on this phone.")
                        .setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{
                            try(Store store=new Store(this)){store.saveContext(saved,"");}
                            Toast.makeText(this,"Context saved on this phone.",Toast.LENGTH_SHORT).show();
                        }).show();
                });
            } catch(Exception ignored) {
                runOnUiThread(()->Toast.makeText(this,"Reconnect the phone to save its current topic.",Toast.LENGTH_LONG).show());
            } finally { if(conn!=null)conn.disconnect(); }
        }).start();
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results) {
        super.onRequestPermissionsResult(request,names,results);
        if(request==7 && audioRequest!=null) {
            if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED)
                audioRequest.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            else { audioRequest.deny(); Toast.makeText(this,"Voice needs microphone access. Your notes are still available.",Toast.LENGTH_LONG).show(); }
            audioRequest=null;
        }
    }
    @Override protected void onDestroy() {
        if(audioRequest!=null) audioRequest.deny();
        if(web!=null) {web.stopLoading(); root.removeView(web); web.destroy(); web=null;}
        super.onDestroy();
    }
}
