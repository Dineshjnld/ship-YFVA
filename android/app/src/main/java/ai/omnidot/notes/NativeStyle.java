package ai.omnidot.notes;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The native console's spacing, focusable controls and decorative signal mark. */
final class NativeStyle {
    static final int BASE = 0xff10131b, PANEL = 0xff191e29, HEADER = 0xff232438,
            BORDER = 0xff373f50, INK = 0xfff4f5fc, MUTED = 0xffbac1cf,
            LILAC = 0xffd0c4ff, AQUA = 0xff9de5e9, DARK_INK = 0xff202137, DANGER = 0xffffbfc3;
    final Activity activity;
    final LinearLayout page;

    NativeStyle(Activity activity) {
        this.activity = activity;
        activity.getWindow().setStatusBarColor(BASE);
        activity.getWindow().setNavigationBarColor(BASE);
        activity.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BASE);
        scroll.setOnApplyWindowInsetsListener((view,insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        FrameLayout wrapper = new FrameLayout(activity);
        scroll.addView(wrapper);
        page = column();
        int width = Math.min(activity.getResources().getConfiguration().screenWidthDp, 640);
        int pad = dp(activity.getResources().getConfiguration().screenWidthDp >= 500 ? 26 : 16);
        page.setPadding(pad, dp(13), pad, dp(24));
        wrapper.addView(page, new FrameLayout.LayoutParams(dp(width), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        activity.setContentView(scroll);
        scroll.requestApplyInsets();
    }
    int dp(int n) { return Math.round(n * activity.getResources().getDisplayMetrics().density); }
    LinearLayout column() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    GradientDrawable surface(int color, int border, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (border != 0) d.setStroke(dp(1), border);
        return d;
    }
    void gap(LinearLayout parent, int amount) {
        View space = new View(activity);
        space.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        parent.addView(space, new LinearLayout.LayoutParams(1, dp(amount)));
    }
    TextView text(LinearLayout parent, String text, int sp, int color, boolean strong) {
        TextView view = new TextView(activity);
        view.setText(text); view.setTextSize(sp); view.setTextColor(color);
        view.setTypeface(Typeface.create(strong ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        view.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        parent.addView(view);
        return view;
    }
    TextView heading(LinearLayout parent, String value, int size) {
        TextView view = text(parent, value, size, INK, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        return view;
    }
    void clamp(TextView text, int lines) {
        text.setMaxLines(lines);
        text.setEllipsize(TextUtils.TruncateAt.END);
    }
    LinearLayout card(LinearLayout parent, int color) {
        LinearLayout card = column();
        card.setPadding(dp(17), dp(16), dp(17), dp(16));
        card.setBackground(surface(color, BORDER, 15));
        parent.addView(card);
        return card;
    }
    Button button(LinearLayout parent, String title, boolean primary, Runnable action) {
        Button button = new Button(activity);
        button.setText(title); button.setTextSize(15); button.setAllCaps(false);
        button.setTextColor(primary ? DARK_INK : LILAC);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinHeight(dp(48)); button.setMinimumHeight(dp(48));
        button.setMinWidth(0); button.setMinimumWidth(0);
        button.setStateListAnimator(null);
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x448e8abc),
                surface(primary ? LILAC : PANEL, primary ? 0 : BORDER, 10), null));
        button.setOnClickListener(v -> action.run());
        parent.addView(button);
        return button;
    }
    EditText field(LinearLayout parent, int id, String label, String initial, String hint, int limit, boolean multi) {
        TextView name = text(parent, label, 14, MUTED, true);
        gap(parent, 6);
        EditText field = new EditText(activity);
        field.setId(id);
        name.setLabelFor(id);
        field.setSaveEnabled(false);
        field.setSingleLine(!multi);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multi ? android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        field.setMinLines(multi ? 4 : 1);
        field.setMinHeight(dp(48));
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setTextSize(17); field.setTextColor(INK); field.setHintTextColor(MUTED);
        field.setPadding(dp(12),dp(12),dp(12),dp(12));
        field.setBackgroundTintList(null);
        field.setBackground(surface(BASE, BORDER, 9));
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        field.setHint(hint); field.setText(initial);
        parent.addView(field);
        return field;
    }
    View signal(boolean compact) {
        return new Signal(activity, compact);
    }

    /** A custom-drawn dot mark and voice waveform, hidden from accessibility traversal. */
    private static final class Signal extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean compact;
        Signal(Activity a, boolean compact) {
            super(a);
            this.compact = compact;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()), scale = s / 64f;
            c.save();
            c.translate((getWidth()-s)/2f, (getHeight()-s)/2f);
            c.scale(scale,scale);
            if(compact) {
                paint.setStyle(Paint.Style.FILL); paint.setColor(LILAC);
                c.drawRoundRect(2,2,62,62,18,18,paint);
                paint.setColor(DARK_INK);
                for(int i=0;i<4;i++)c.drawCircle(25+(i%2)*14,25+(i/2)*14,i==3?3:5,paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1);
                paint.setColor(0xff4f586e);c.drawCircle(32,32,30,paint);c.drawCircle(32,32,25,paint);
                paint.setColor(0xff6c8393);c.drawCircle(32,32,20,paint);
                paint.setStyle(Paint.Style.FILL);paint.setColor(AQUA);c.drawCircle(32,32,16,paint);
                paint.setColor(DARK_INK);paint.setStrokeWidth(2.2f);paint.setStrokeCap(Paint.Cap.ROUND);
                int[] h = {3,7,11,5,3};
                for(int i=0;i<h.length;i++)c.drawLine(23+i*4.5f,32-h[i]/2f,23+i*4.5f,32+h[i]/2f,paint);
            }
            c.restore();
        }
    }
}
