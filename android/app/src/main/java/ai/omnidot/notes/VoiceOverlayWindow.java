package ai.omnidot.notes;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A single protected, non-focusable overlay. Touches outside its bounds go to the foreground app. */
final class VoiceOverlayWindow {
    interface Actions {
        void toggleMute();
        void readScreen();
        void toggleHandsFree();
        void allowCurrentApp();
        void decide(String taskId, boolean approve);
        void stopVoice();
    }
    private static final int PANEL=0xff1b2031, BORDER=0xff56627d, GLASS=0xff19252e, REVIEW=0xffffd496;
    private final Context context;
    private final WindowManager wm;
    private final Actions actions;
    private final FrameLayout frame;
    private final WindowManager.LayoutParams params;
    private final int slop;
    private boolean attached, expanded, muted, handsFree, userCaption, confirming, allowPending;
    private String state="Connecting", taskId="", description="", caption="", permissionMessage="";
    private int anchorX, anchorY;
    private LinearLayout pill, approval, consent;
    private ScrollView panel;
    private TextView pillState, panelState;
    private CaptionLine line;
    private Signal signal;
    private Button mic, read, handsFreeButton, allow;

    VoiceOverlayWindow(Context service, Actions actions) {
        this.actions=actions;
        Context visual=service;
        if (Build.VERSION.SDK_INT>=30) {
            android.hardware.display.DisplayManager displays=service.getSystemService(android.hardware.display.DisplayManager.class);
            android.view.Display display=displays.getDisplay(android.view.Display.DEFAULT_DISPLAY);
            visual=service.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);
        }
        context=new ContextThemeWrapper(visual,android.R.style.Theme_Material_NoActionBar);
        wm=visual.getSystemService(WindowManager.class);
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        frame=new FrameLayout(context);
        params=new WindowManager.LayoutParams(1,1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                        WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP | Gravity.LEFT;
        params.setTitle("OmniDot floating voice");
        anchorX=dp(12);
        anchorY=dp(90);
    }
    void show() {
        buildPill();
        layout();
        wm.addView(frame,params);
        attached=true;
    }
    private void clearViews() {
        if(line!=null) line.cancelScroll();
        frame.removeAllViews();
        line=null; signal=null; pill=null; panel=null;
        approval=null; consent=null; pillState=null; panelState=null;
        allow=null; mic=null; read=null; handsFreeButton=null;
    }
    void close() {
        if (attached) {
            attached=false;
            try { wm.removeViewImmediate(frame); } catch (IllegalArgumentException ignored) {}
        }
        clearViews();
        caption=""; description=""; permissionMessage="";
    }
    void reposition() { layout(); }
    void expand() {
        if (expanded) return;
        expanded=true; buildPanel(); layout();
    }
    void collapse() {
        if (!expanded) return;
        expanded=false; confirming=false;
        buildPill(); layout();
    }
    void update(String value, boolean muted, boolean handsFree,String id,String description) {
        boolean changed=!taskId.equals(id) || !this.description.equals(description);
        this.state=value; this.muted=muted; this.handsFree=handsFree;
        taskId=id; this.description=description;
        displayState();
        if (expanded && changed) { review(); layout(); }
        if (!expanded && changed && !id.isEmpty()) pill.announceForAccessibility("OmniDot action needs review");
    }
    void onCaption(boolean user, String text) {
        if (text==null) return;
        String safe=text.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]+"," ").trim();
        if(safe.isEmpty())return;
        if(safe.length()>2048) safe=safe.substring(0,2048);
        userCaption=user;
        caption=safe;
        displayState();
    }
    void onAppAllowed(String label, String packageName) {
        allowPending=false;
        permissionMessage=packageName==null || packageName.isEmpty()
                ? "App access unavailable. Open the app you want to use and try again."
                : "Allowed for this session: " + (TextUtils.isEmpty(label) ? packageName : label + " (" + packageName + ")");
        if (expanded) { consentControls(); displayState(); layout(); }
    }
    private int dp(int size) { return Math.round(size*context.getResources().getDisplayMetrics().density); }
    private DisplayMetrics metrics() {
        DisplayMetrics m=new DisplayMetrics();
        wm.getDefaultDisplay().getMetrics(m);
        return m;
    }
    private int clamp(int value,int max) { return Math.max(0,Math.min(value,Math.max(0,max))); }
    private void layout() {
        DisplayMetrics m=metrics();
        int width=Math.min(dp(expanded?344:250),Math.max(dp(80),m.widthPixels-dp(8)));
        View content=expanded?panel:pill;
        if(content==null)return;
        content.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.max(dp(60),m.heightPixels-dp(32)),View.MeasureSpec.AT_MOST));
        params.width=width;
        params.height=content.getMeasuredHeight();
        params.x=clamp(anchorX,m.widthPixels-width);
        params.y=clamp(anchorY,m.heightPixels-params.height);
        if(attached)wm.updateViewLayout(frame,params);
        if(!expanded){anchorX=params.x;anchorY=params.y;}
    }
    private GradientDrawable shape(int fill,int border,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius));
        if(border!=0)d.setStroke(dp(1),border);
        return d;
    }
    private LinearLayout column() {
        LinearLayout v=new LinearLayout(context);v.setOrientation(LinearLayout.VERTICAL);return v;
    }
    private LinearLayout row(LinearLayout parent) {
        LinearLayout v=new LinearLayout(context);v.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(v);return v;
    }
    private TextView label(LinearLayout parent,String text,int size,int color,boolean bold) {
        TextView v=new TextView(context);
        v.setText(text);v.setTextColor(color);v.setTextSize(size);v.setIncludeFontPadding(false);
        v.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        parent.addView(v);return v;
    }
    private void gap(LinearLayout parent,int size) {
        View space=new View(context);space.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        parent.addView(space,new LinearLayout.LayoutParams(dp(size),dp(size)));
    }
    private Button button(LinearLayout parent,String title,int color,Runnable click) {
        Button b=new Button(context);b.setText(title);b.setAllCaps(false);b.setTextSize(14);
        b.setTextColor(color);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setPadding(dp(9),dp(6),dp(9),dp(6));
        b.setStateListAnimator(null);b.setBackgroundTintList(null);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x448e8abc),shape(NativeStyle.BASE,NativeStyle.BORDER,12),null));
        b.setFilterTouchesWhenObscured(true);b.setOnClickListener(v->click.run());parent.addView(b);return b;
    }
    private void buildPill() {
        clearViews();
        pill=new LinearLayout(context);pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(shape(GLASS,BORDER,32));pill.setMinimumHeight(dp(55));
        pill.setPadding(dp(8),dp(5),dp(12),dp(5));
        signal=new Signal();pill.addView(signal,dp(35),dp(35));gap(pill,8);
        LinearLayout copy=column();pill.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        pillState=label(copy,"",11,NativeStyle.AQUA,true);
        pillState.setSingleLine();pillState.setEllipsize(TextUtils.TruncateAt.END);
        gap(copy,2);
        line=new CaptionLine();copy.addView(line,new LinearLayout.LayoutParams(-1,-2));
        TextView more=label(pill,"⌃",16,NativeStyle.MUTED,true);
        more.setPadding(dp(6),dp(3),0,0);
        pill.setFocusable(true);pill.setClickable(true);pill.setFilterTouchesWhenObscured(true);
        pill.setOnClickListener(v->expand());
        pill.setOnTouchListener(new View.OnTouchListener() {
            float startX,startY;int initialX,initialY;boolean moved;
            @Override public boolean onTouch(View v, MotionEvent event) {
                if(event.getPointerCount()!=1){moved=true;return true;}
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        startX=event.getRawX();startY=event.getRawY();initialX=anchorX;initialY=anchorY;moved=false;return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx=Math.round(event.getRawX()-startX),dy=Math.round(event.getRawY()-startY);
                        if(!moved && Math.hypot(dx,dy)>slop)moved=true;
                        if(moved){anchorX=initialX+dx;anchorY=initialY+dy;layout();}
                        return true;
                    case MotionEvent.ACTION_UP: if(!moved)v.performClick();return true;
                    case MotionEvent.ACTION_CANCEL: moved=true;return true;
                    default:return false;
                }
            }
        });
        frame.addView(pill,new FrameLayout.LayoutParams(-1,-2));displayState();
    }
    private void buildPanel() {
        clearViews();
        panel=new ScrollView(context);panel.setBackground(shape(PANEL,BORDER,20));
        LinearLayout body=column();body.setPadding(dp(14),dp(12),dp(14),dp(12));panel.addView(body);
        LinearLayout heading=row(body);
        signal=new Signal();heading.addView(signal,dp(34),dp(34));gap(heading,8);
        LinearLayout title=column();heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        label(title,"OmniDot",19,NativeStyle.INK,true);
        panelState=label(title,"",12,NativeStyle.AQUA,false);
        button(heading,"Collapse",NativeStyle.LILAC,this::collapse);
        gap(body,10);
        LinearLayout captionBox=column();
        captionBox.setPadding(dp(10),dp(9),dp(10),dp(9));
        captionBox.setBackground(shape(GLASS,0,10));body.addView(captionBox);
        line=new CaptionLine();captionBox.addView(line,new LinearLayout.LayoutParams(-1,-2));
        gap(body,10);
        LinearLayout controls=row(body);
        mic=button(controls,"Mute microphone",NativeStyle.INK,actions::toggleMute);
        mic.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));gap(controls,5);
        read=button(controls,"Read screen",NativeStyle.INK,actions::readScreen);
        read.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        gap(body,6);allow=button(body,"Allow current app",NativeStyle.LILAC,()->{
            if(allowPending)return;
            confirming=true;permissionMessage="";consentControls();displayState();layout();
        });
        consent=column();body.addView(consent);
        gap(body,6);handsFreeButton=button(body,"",NativeStyle.INK,actions::toggleHandsFree);
        approval=column();body.addView(approval);
        gap(body,8);button(body,"Stop voice",NativeStyle.DANGER,actions::stopVoice);
        frame.addView(panel,new FrameLayout.LayoutParams(-1,-1));
        consentControls();displayState();review();
    }
    private void consentControls() {
        consent.removeAllViews();
        if(confirming) {
            gap(consent,8);
            label(consent,"Allow the app currently open behind OmniDot for this session?",15,NativeStyle.INK,true);
            gap(consent,5);
            label(consent,"Selected control labels will be shared with voice. Hands-free mode can open or scroll the app. Taps require your review.",14,NativeStyle.MUTED,false);
            gap(consent,6);LinearLayout buttons=row(consent);
            Button confirm=button(buttons,"Allow app",NativeStyle.AQUA,()->{
                confirming=false;allowPending=true;permissionMessage="Checking the current app…";
                consentControls();displayState();layout();actions.allowCurrentApp();
            });
            confirm.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));gap(buttons,6);
            Button cancel=button(buttons,"Cancel",NativeStyle.MUTED,()->{confirming=false;consentControls();displayState();layout();});
            cancel.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        } else if(!permissionMessage.isEmpty()){
            gap(consent,6);TextView message=label(consent,permissionMessage,13,NativeStyle.MUTED,false);
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }
    }
    private void displayState() {
        String live=muted?"Microphone muted":state;
        String speaker=userCaption?"You":"OmniDot";
        String preview=caption.isEmpty() ? (taskId.isEmpty()?"Tap for voice controls":"Review the pending action") : caption;
        if(pill!=null){
            pillState.setText(taskId.isEmpty() ? (caption.isEmpty()?"OmniDot":speaker)+" · "+live : "Action needs review");
            pillState.setTextColor(taskId.isEmpty()?NativeStyle.AQUA:REVIEW);
            pill.setContentDescription("OmniDot voice. "+(taskId.isEmpty()?live:"Action needs review")+
                    (caption.isEmpty()?"":". "+speaker+": "+caption)+". Open voice controls.");
        }
        if(panel!=null){
            panelState.setText(live);
            mic.setText(muted?"Unmute microphone":"Mute microphone");
            boolean ready=!"Connecting".equals(state);
            read.setEnabled(ready);handsFreeButton.setEnabled(ready);
            allow.setEnabled(ready && !allowPending && !confirming);
            handsFreeButton.setText(handsFree ? "Disable hands-free opening, search and scrolling"
                    : "Allow hands-free opening, search and scrolling");
        }
        if(line!=null)line.setLine(expanded && !caption.isEmpty()?speaker+": "+caption:preview);
        if(signal!=null)signal.invalidate();
    }
    private void review() {
        approval.removeAllViews();if(taskId.isEmpty())return;
        final String shown=taskId;
        gap(approval,12);label(approval,"Review action",17,NativeStyle.INK,true);gap(approval,5);
        label(approval,description,15,NativeStyle.MUTED,false);gap(approval,6);
        button(approval,"Approve this action",NativeStyle.AQUA,()->actions.decide(shown,true));
        gap(approval,4);button(approval,"Deny",NativeStyle.DANGER,()->actions.decide(shown,false));
    }

    /** A one-pass caption crawl. The text is retained only in the live overlay. */
    private final class CaptionLine extends FrameLayout {
        private final TextView text;
        private ObjectAnimator animation;
        private int lastWidth=-1;
        private final Runnable scroll=this::startScroll;
        CaptionLine(){
            super(context);setClipChildren(true);setClipToPadding(true);
            text=new TextView(context);text.setTextSize(15);text.setTextColor(NativeStyle.INK);
            text.setIncludeFontPadding(false);text.setSingleLine(true);
            text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            addView(text,new LayoutParams(-2,-2));
        }
        void setLine(String value) {
            if(TextUtils.equals(value,text.getText()))return;
            cancelScroll();text.setTranslationX(0);text.setText(value);lastWidth=-1;requestLayout();
        }
        void cancelScroll(){removeCallbacks(scroll);if(animation!=null){animation.cancel();animation=null;}}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            text.measure(MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            setMeasuredDimension(resolveSize(text.getMeasuredWidth(),widthSpec),resolveSize(text.getMeasuredHeight(),heightSpec));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            text.layout(0,0,text.getMeasuredWidth(),getMeasuredHeight());
            if(lastWidth!=getWidth()){
                lastWidth=getWidth();cancelScroll();text.setTranslationX(0);postDelayed(scroll,650);
            }
        }
        private void startScroll(){
            int overflow=text.getMeasuredWidth()-getWidth();
            if(overflow<=0 || !isAttachedToWindow())return;
            animation=ObjectAnimator.ofFloat(text,View.TRANSLATION_X,0,-overflow);
            animation.setInterpolator(new LinearInterpolator());
            animation.setDuration(Math.max(400L,1000L*overflow/Math.max(1,dp(58))));
            animation.start();
        }
        @Override protected void onDetachedFromWindow(){cancelScroll();super.onDetachedFromWindow();}
    }
    private final class Signal extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Shader fill=new LinearGradient(2,3,34,32,NativeStyle.AQUA,NativeStyle.LILAC,Shader.TileMode.CLAMP);
        Signal(){super(context);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas c){
            float scale=Math.min(getWidth(),getHeight())/36f;c.save();c.scale(scale,scale);
            p.setStyle(Paint.Style.FILL);p.setShader(fill);c.drawCircle(18,18,16,p);p.setShader(null);
            p.setColor(NativeStyle.DARK_INK);p.setStrokeWidth(2.4f);p.setStrokeCap(Paint.Cap.ROUND);
            int[] heights=muted?new int[]{2,2,2,2}:new int[]{6,16,10,4};
            for(int i=0;i<heights.length;i++){float x=11+i*4.5f,h=heights[i]/2f;c.drawLine(x,18-h,x,18+h,p);}
            c.restore();
        }
    }
}
