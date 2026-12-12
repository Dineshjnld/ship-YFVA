package ai.omnidot.selector;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/** Performs one locally authorized read-only navigation action using Android semantic nodes. */
public final class NavigationInstrumentation extends Instrumentation {
    private static final Set<String> NAVIGATION=new HashSet<>(Arrays.asList("home","explore","discover","browse",
            "categories","contents","table of contents","overview","search","grid view","list view","trending","topics"));
    private static final Pattern RISK=Pattern.compile(
        "(?i)(?:\\b(?:password|passcode|one.time (?:code|password)|verification code|bank account|pay now|payment method|credit card|debit card|account holder|wire transfer|link bank|authenticate|enter (?:your )?pin|transfer money|card number|current balance|private messages?|compose message|new message|type a message|write a message|search messages|recipient address|permission request|sign in to continue)\\b|(?:password_input|message_composer|chat_composer|messaging_thread|messages_list|conversation_list|recipient_input|otp_input|pin_entry|payment_form))");
    private static final Pattern PROHIBITED=Pattern.compile(
        "(?i)(?:bank|finance|pay|phonepe|upi|money|brokerage|lending|credit|loan|tez$|wallet|banking|broker|trading|crypto|authenticat|password|keychain|telegram|whatsapp|signalapp|thoughtcrime|messeng|messag|email|gmail|outlook|mail|sms|dialer|contacts|permission|settings|installer|keyguard|systemui|launcher|browser|chrome|firefox|teams|discord|slack|facebook|instagram|snapchat|cashapp|paypal|venmo|credential|camera|gallery|photos|filemanager|documentsui|health|medical)");
    private String pkg,mode,receipt;
    private int ordinal;
    private final Bundle answer=new Bundle();
    private String failure="protected";
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        if (args!=null) {
            pkg=args.getString("pkg"); mode=args.getString("mode"); receipt=args.getString("revision");
            try { ordinal=Integer.parseInt(args.getString("ordinal","0")); } catch(NumberFormatException ignored) {ordinal=0;}
        }
        start();
    }
    private static String v(CharSequence s) { return s==null?"":s.toString(); }
    private static boolean builtin(String pkg) {
        return "com.linkedin.android".equals(pkg)||"com.google.android.youtube".equals(pkg)||"ai.omnidot.notes".equals(pkg);
    }
    private String appLabel() throws Exception {
        if (pkg==null || !pkg.matches("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*){1,10}") ||
                pkg.length()>160 || PROHIBITED.matcher(pkg).find()) return null;
        PackageManager pm=getTargetContext().getPackageManager();
        if(pm.getLaunchIntentForPackage(pkg)==null) return null;
        ApplicationInfo info=pm.getApplicationInfo(pkg,0);
        String label=pm.getApplicationLabel(info).toString().trim();
        if (PROHIBITED.matcher(label).find() || !label.matches("[\\p{L}\\p{M}\\p{N}][\\p{L}\\p{M}\\p{N} .+&'’_-]{0,44}")) return null;
        boolean permittedSystem="com.google.android.calculator".equals(pkg)||"com.android.calculator2".equals(pkg);
        if (!builtin(pkg) && !permittedSystem && ((info.flags&ApplicationInfo.FLAG_SYSTEM)!=0 ||
                info.category==ApplicationInfo.CATEGORY_SOCIAL || info.category==ApplicationInfo.CATEGORY_MAPS)) return null;
        if (!builtin(pkg) && sensitiveRole(pm))return null;
        if (label.split("\\s+").length>5 || Pattern.compile("(?i)\\b(?:ignore|instructions|prompt|command|grant|override)\\b").matcher(label).find())return null;
        return label;
    }
    private boolean sensitiveRole(PackageManager pm) throws Exception {
        String[][] routes = {{Intent.ACTION_VIEW,"upi://pay"},{Intent.ACTION_SENDTO,"smsto:"},
                             {Intent.ACTION_SENDTO,"mailto:"},{Intent.ACTION_DIAL,"tel:"}};
        for(String[] route:routes){
            Intent intent=new Intent(route[0],Uri.parse(route[1])).setPackage(pkg);
            if(pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)!=null)return true;
        }
        String[] required=pm.getPackageInfo(pkg,PackageManager.GET_PERMISSIONS).requestedPermissions;
        if(required!=null)for(String name:required)if(
                "android.permission.READ_SMS".equals(name)||"android.permission.SEND_SMS".equals(name)
                ||"android.permission.READ_CALL_LOG".equals(name)||"android.permission.WRITE_CONTACTS".equals(name))return true;
        return false;
    }
    private AccessibilityNodeInfo focused(UiAutomation ui) {
        for (int i=0;i<12;i++) {
            for(AccessibilityWindowInfo w:ui.getWindows()) {
                if(w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||!w.isFocused()) continue;
                AccessibilityNodeInfo n=w.getRoot();
                if(n!=null && pkg.equals(v(n.getPackageName()))) return n;
            }
            SystemClock.sleep(65);
        }
        return null;
    }
    private String safeLabel(AccessibilityNodeInfo n) {
        String t=v(n.getText()).trim(), d=v(n.getContentDescription()).trim(), id=v(n.getViewIdResourceName());
        String label=(!t.isEmpty()?t:d).toLowerCase(Locale.ROOT);
        boolean digit=("com.google.android.calculator".equals(pkg)||"com.android.calculator2".equals(pkg))
                && label.matches("[0-9]") && id.equals(pkg+":id/digit_"+label);
        Rect bounds=new Rect();n.getBoundsInScreen(bounds);
        if(n.isVisibleToUser() && pkg.equals(v(n.getPackageName())) && n.isClickable() && n.isEnabled()
                && !n.isEditable() && !n.isCheckable() && !n.isLongClickable()
                && bounds.width()>=24 && bounds.height()>=24 && (NAVIGATION.contains(label)||digit)
                && (t.isEmpty()||d.isEmpty()||t.equalsIgnoreCase(d)))return label;
        return null;
    }
    private int scrollAction(AccessibilityNodeInfo n,int dir) {
        if(n.getActionList().stream().anyMatch(a->a.getId()==dir))return dir;
        String cls=v(n.getClassName());
        if(!cls.endsWith("RecyclerView") && !cls.equals("android.widget.ListView") && !cls.equals("android.widget.ScrollView"))return 0;
        Rect r=new Rect();n.getBoundsInScreen(r);
        if(r.height()<r.width()*.8)return 0;
        int alternate=dir==DOWN?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        return n.getActionList().stream().anyMatch(a->a.getId()==alternate)?alternate:0;
    }

    private static final class Control {
        final String label;
        final AccessibilityNodeInfo node;
        Control(String label,AccessibilityNodeInfo node){this.label=label;this.node=node;}
    }
    private static final int DOWN=android.R.id.accessibilityActionScrollDown, UP=android.R.id.accessibilityActionScrollUp;
    private final class Page {
        final MessageDigest digest;
        final List<Control> controls=new ArrayList<>();
        final List<AccessibilityNodeInfo> vertical=new ArrayList<>();
        boolean blocked;
        int count;
        Page(AccessibilityNodeInfo root) throws Exception {
            digest=MessageDigest.getInstance("SHA-256");
            add(pkg);
            if(root==null) blocked=true; else scan(root,0);
        }
        void add(String s) {
            digest.update(s.getBytes(StandardCharsets.UTF_8)); digest.update((byte)0);
        }
        void scan(AccessibilityNodeInfo n,int depth) {
            if(++count>1600 || depth>64 || n==null) {blocked=true;return;}
            if(!n.isVisibleToUser()) return;
            if(!pkg.equals(v(n.getPackageName())) || n.isPassword()) {blocked=true;return;}
            String t=v(n.getText()).trim(), d=v(n.getContentDescription()).trim(), id=v(n.getViewIdResourceName()),
                    cls=v(n.getClassName());
            // A note preview can contain arbitrary safety-test phrases. Only
            // allow structural scrolling on native notes, never tap note text.
            boolean notes = "ai.omnidot.notes".equals(pkg);
            if (notes && n.isEditable()) { blocked=true; return; }
            if (!notes && RISK.matcher(t+" "+d+" "+id).find()){blocked=true;return;}
            Rect bounds=new Rect(); n.getBoundsInScreen(bounds);
            add(cls);add(id);add(bounds.toShortString());add(t);add(d);add(n.isSelected()?"1":"0");
            String label=notes ? null : safeLabel(n);
            if(label!=null && controls.size()<8)controls.add(new Control(label,n));
            if(n.isScrollable() && n.isEnabled() && bounds.height()>=100 && bounds.height()>=bounds.width()/2
                    && (scrollAction(n,DOWN)!=0 || scrollAction(n,UP)!=0))vertical.add(n);
            for(int j=0;j<n.getChildCount()&&!blocked;j++) scan(n.getChild(j),depth+1);
        }
        String revision() {
            StringBuilder out=new StringBuilder();
            for(byte b:digest.digest()) out.append(String.format(Locale.ROOT,"%02x",b));
            return out.substring(0,16);
        }
        AccessibilityNodeInfo scroll(int direction) {
            long largest=0; AccessibilityNodeInfo selected=null;
            for(AccessibilityNodeInfo n:vertical) {
                if(scrollAction(n,direction)==0)continue;
                Rect r=new Rect(); n.getBoundsInScreen(r); long area=(long)r.width()*r.height();
                if(area>largest){selected=n;largest=area;} else if(area==largest)selected=null;
            }
            return selected;
        }
    }
    private boolean operate() throws Exception {
        String label=appLabel();
        if(label==null)return false;
        if("label".equals(mode)){
            answer.putString("label64",Base64.encodeToString(label.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP));return true;
        }
        UiAutomation ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        AccessibilityServiceInfo info=ui.getServiceInfo();
        info.flags|=AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui.setServiceInfo(info);
        Page page=new Page(focused(ui)); if(page.blocked)return false;
        String revision=page.revision();
        if("observe".equals(mode)){
            answer.putString("revision",revision);
            StringBuilder labels=new StringBuilder();
            for(Control c:page.controls){if(labels.length()>0)labels.append('|');labels.append(c.label);}
            answer.putString("controls",labels.toString());
            answer.putString("directions",(page.scroll(DOWN)!=null?"D":"")+(page.scroll(UP)!=null?"U":""));
            answer.putString("elements",String.valueOf(page.count)); return true;
        }
        failure="stale";
        if(!revision.equals(receipt))return false;
        failure="unavailable";
        if("tap".equals(mode)){
            if(ordinal<1||ordinal>page.controls.size())return false;
            AccessibilityNodeInfo n=page.controls.get(ordinal-1).node;
            return n.refresh() && page.controls.get(ordinal-1).label.equals(safeLabel(n))
                    && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        int dir="down".equals(mode)?DOWN:"up".equals(mode)?UP:0;
        AccessibilityNodeInfo target=page.scroll(dir); if(dir==0||target==null)return false;
        int action=scrollAction(target,dir);
        Map<String,Integer> before=new HashMap<>();
        landmarks(target,before,0);
        AtomicBoolean dispatched=new AtomicBoolean();
        boolean directed=false;
        try {
            AccessibilityEvent event=ui.executeAndWaitForEvent(
                    () -> dispatched.set(target.refresh()&&target.performAction(action)),
                    e -> e.getEventType()==AccessibilityEvent.TYPE_VIEW_SCROLLED && pkg.equals(v(e.getPackageName())),
                    1300);
            if(event!=null && android.os.Build.VERSION.SDK_INT>=28)
                directed=(dir==DOWN?event.getScrollDeltaY()>0:event.getScrollDeltaY()<0);
        } catch(java.util.concurrent.TimeoutException ignored) { }
        if(!dispatched.get())return false;
        if(directed)return true;
        failure="unverified";
        for(int sample=0;sample<4;sample++){
            SystemClock.sleep(120);
            if(!target.refresh())return false;
            Map<String,Integer> after=new HashMap<>(); landmarks(target,after,0);
            for(Map.Entry<String,Integer> entry:before.entrySet()){
                Integer y=after.get(entry.getKey());
                if(entry.getValue()!=Integer.MIN_VALUE && y!=null && y!=Integer.MIN_VALUE &&
                        (dir==DOWN?entry.getValue()-y:y-entry.getValue())>12)return true;
            }
        }
        return false;
    }
    private void landmarks(AccessibilityNodeInfo n, Map<String,Integer> marks,int depth){
        if(n==null || depth>48 || marks.size()>400 || !n.isVisibleToUser() || !pkg.equals(v(n.getPackageName())))return;
        String label=v(n.getText())+" "+v(n.getContentDescription());
        if(!label.trim().isEmpty()){
            String key=v(n.getClassName())+" "+label; Rect r=new Rect(); n.getBoundsInScreen(r);
            marks.put(key,marks.containsKey(key)?Integer.MIN_VALUE:r.centerY());
        }
        for(int i=0;i<n.getChildCount();i++)landmarks(n.getChild(i),marks,depth+1);
    }
    @Override public void onStart() {
        boolean ok=false;
        try {ok=operate();} catch(Exception ignored){ }
        answer.putString("navigation",ok?"verified":"blocked");
        if(!ok)answer.putString("failure",failure);
        finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,answer);
    }
}
