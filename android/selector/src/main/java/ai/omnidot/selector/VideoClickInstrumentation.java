package ai.omnidot.selector;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** A shell-invoked, single-purpose click on an exact organic video accessibility node. */
public final class VideoClickInstrumentation extends Instrumentation {
    private static final String PACKAGE = "com.google.android.youtube";
    private static final Pattern AD = Pattern.compile("(?i)\\b(?:ad|ads|sponsored|promoted|advertisement)\\b");
    private String receipt;
    private String queryDigest;
    private int nodes;


    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        receipt = args == null ? null : args.getString("receipt");
        queryDigest = args == null ? null : args.getString("query_digest");
        start();
    }
    private static String value(CharSequence text) { return text == null ? "" : text.toString(); }

    private boolean unsafeRow(AccessibilityNodeInfo node, int depth) {
        if (++nodes > 2000 || depth > 60 || node == null) return true;
        if (!PACKAGE.equals(value(node.getPackageName())) || node.isPassword()) return true;
        String text = value(node.getContentDescription()) + " " + value(node.getText());
        if (AD.matcher(text).find()) return true;
        for (int i=0; i<node.getChildCount(); i++) {
            if (unsafeRow(node.getChild(i), depth+1)) return true;
        }
        return false;
    }

    private static String digest(String input) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) hex.append(String.format(Locale.ROOT,"%02x", b));
        return hex.toString();
    }
    private boolean matchesReceipt(AccessibilityNodeInfo node) throws Exception {
        Rect rect = new Rect();
        node.getBoundsInScreen(rect);
        return receipt.equals(digest(value(node.getContentDescription()) + "\n" + rect.toShortString()));
    }
    private boolean matchesQuery(AccessibilityNodeInfo root) throws Exception {
        List<AccessibilityNodeInfo> fields = root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/search_query");
        return fields.size() == 1 && fields.get(0).isVisibleToUser()
                && queryDigest.equals(digest(value(fields.get(0).getText())));
    }

    private void collect(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> found, int depth) throws Exception {
        if (++nodes > 2000 || depth > 60 || node == null) return;
        String label = value(node.getContentDescription());
        String lower = label.toLowerCase(Locale.ROOT);
        if (node.isVisibleToUser() && node.isClickable() && node.isEnabled()
                && "android.view.ViewGroup".equals(value(node.getClassName()))
                && lower.endsWith("play video") && lower.contains("views") && lower.contains("ago")) {
            if (matchesReceipt(node)) found.add(node);
        }
        for (int i=0; i<node.getChildCount(); i++) collect(node.getChild(i), found, depth+1);
    }

    @Override public void onStart() {
        boolean clicked = false;
        try {
            if (receipt != null && receipt.matches("[a-f0-9]{64}") && queryDigest != null
                    && queryDigest.matches("[a-f0-9]{64}")) {
                UiAutomation ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
                AccessibilityServiceInfo info = ui.getServiceInfo();
                info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                ui.setServiceInfo(info);
                AccessibilityNodeInfo root = null;
                for (int i = 0; i < 15 && root == null; i++) {
                    android.os.SystemClock.sleep(100);
                    for (AccessibilityWindowInfo window : ui.getWindows()) {
                        if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isFocused()) continue;
                        AccessibilityNodeInfo candidate = window.getRoot();
                        if (candidate != null && PACKAGE.equals(value(candidate.getPackageName()))) root = candidate;
                    }
                }
                if (root != null && PACKAGE.equals(value(root.getPackageName())) && matchesQuery(root)) {
                    List<AccessibilityNodeInfo> found = new ArrayList<>();
                    List<AccessibilityNodeInfo> lists = root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/results");
                    if (lists.size() == 1) {
                        AccessibilityNodeInfo list = lists.get(0);
                        for (int i=0; i<list.getChildCount(); i++) {
                            AccessibilityNodeInfo row = list.getChild(i);
                            if (!unsafeRow(row,0)) collect(row, found,0);
                        }
                    }
                    if (nodes <= 2000 && found.size() == 1 && found.get(0).refresh() && found.get(0).isVisibleToUser()
                            && found.get(0).isEnabled() && found.get(0).isClickable() && matchesReceipt(found.get(0))
                            && root.refresh() && matchesQuery(root)) {
                        clicked = found.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    }
                }
            }
        } catch (Exception ignored) {
            // Fail closed. Screen content and exception arguments stay on the phone.
        }
        Bundle result = new Bundle();
        result.putString("selection", clicked ? "dispatched" : "rejected");
        finish(clicked ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }
}
