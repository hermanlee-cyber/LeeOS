package com.lee.rokidos;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.Manifest;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothAdapter;
import android.media.AudioManager;
import android.os.SystemClock;
import android.bluetooth.BluetoothProfile;
import android.provider.MediaStore;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** LeeOS is a removable, local-only launcher test. No sensor or network transmission. */
public final class HomeActivity extends Activity {
    private static final int INK=Color.rgb(149,255,172), MUTED=Color.rgb(90,180,111), BLACK=Color.BLACK;
    private static final ComponentName DIAGNOSTICS=new ComponentName("com.lee.rokidtest","com.lee.rokidtest.MainActivity");
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final NavDebounce debounce=new NavDebounce();
    private final TapGesture tap=new TapGesture();
    private View pendingView;
    private long centerDown=-1;
    private long lastAIHold=-10000;
    private OneShotPhoto photo;
    private WifiQrScanner wifiQrScanner;private WifiQrData wifiQrPending;private int wifiQrGeneration;
    private static final int WIFI_QR_CAMERA=51,WIFI_QR_ADD=52,PHOTO_MAC_QR_CAMERA=53;
    private PhotoMacQrScanner photoMacScanner;private PhotoMacPair photoMacPending;private int photoMacGeneration;
    private boolean pairingRequest;
    private TextView maxStrip;
    private final MaxNoticePager noticePager=new MaxNoticePager();
    private final NavDebounce noticeDebounce=new NavDebounce();
    private boolean noticeTouch; private float noticeTouchX,noticeTouchY;
    private boolean noticeVisible(){return maxStrip!=null&&maxStrip.getVisibility()==View.VISIBLE;}
    private void showNoticePage(){
        maxStrip.setText(noticePager.current());maxStrip.setVisibility(View.VISIBLE);
        maxStrip.setKeepScreenOn(true);
        ui.removeCallbacks(maxOff);ui.postDelayed(maxOff,MaxHudReceiver.DISPLAY_MS);
    }
    private void pageNotice(int direction,long time,int repeats) {
        if(noticeDebounce.accept(direction,time,repeats)){
            noticePager.move(direction);
            cancelTap();showNoticePage();
        }
    }
    private void setNoticeText(String text){
        int width=Math.max(1,((View)maxStrip.getParent()).getWidth()-maxStrip.getPaddingLeft()-maxStrip.getPaddingRight());
        if(width<=1)width=Math.max(1,getResources().getDisplayMetrics().widthPixels-maxStrip.getPaddingLeft()-maxStrip.getPaddingRight());
        android.text.StaticLayout layout=android.text.StaticLayout.Builder.obtain(text,0,text.length(),maxStrip.getPaint(),width)
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
            .setBreakStrategy(maxStrip.getBreakStrategy()).setHyphenationFrequency(maxStrip.getHyphenationFrequency()).build();
        int[] ends=new int[layout.getLineCount()];
        for(int i=0;i<ends.length;i++)ends[i]=layout.getLineEnd(i);
        noticePager.set(text,ends);showNoticePage();
    }
    private final MaxHudLifecycle maxLife=new MaxHudLifecycle();
    private final MaxNoticePresentation maxVisual=new MaxNoticePresentation();
    private View maxSavedFocus;
    private void applyMaxPresentation(){
        if(shell==null)return;
        if(maxVisual.hideHome()){
            if(shell.getVisibility()==View.VISIBLE){maxSavedFocus=getCurrentFocus();shell.setVisibility(View.INVISIBLE);}
        }else if(shell.getVisibility()!=View.VISIBLE){
            shell.setVisibility(View.VISIBLE);
            View previous=maxSavedFocus;maxSavedFocus=null;
            if(previous!=null&&previous.isShown()&&options.contains(previous))previous.requestFocus();
        }
    }
    private android.os.PowerManager power(){return getSystemService(android.os.PowerManager.class);}
    private boolean canPop(){return ("home".equals(page)||("aiResult".equals(page)&&SystemClock.elapsedRealtime()>=aiReadUntil))&&!AIQueue.hasPending()&&photo==null&&wifiQrScanner==null&&(voiceRecorder==null||!voiceRecorder.active());}
    private final android.content.BroadcastReceiver maxScreen=new android.content.BroadcastReceiver(){public void onReceive(android.content.Context c,Intent i){maxLife.screenOff(power().isInteractive(),SystemClock.elapsedRealtime());if(!power().isInteractive()){handoff.cancel();hideMax();}}};
    private void armMax(){if(MaxHudService.enabled(this)&&getSharedPreferences("hud33",0).getBoolean("wake",false)&&maxLife.foreground())maxLife.arm(SystemClock.elapsedRealtime(),Long.MAX_VALUE,power().isInteractive());}
    private void clearMaxStrip(){noticePager.clear();if(maxStrip!=null){maxStrip.setVisibility(View.GONE);maxStrip.setKeepScreenOn(false);maxStrip.setText("");}}
    private void hideMax(){ui.removeCallbacks(maxOff);ui.removeCallbacks(maxWakeTimeout);clearMaxStrip();maxVisual.cancel();applyMaxPresentation();}
    private final Runnable maxWakeTimeout=()->{
        if(maxVisual.pendingWake()){maxVisual.dismissAfterDisplay();applyMaxPresentation();}
    };
    void maxArrival(){
      if(!MaxHudService.enabled(this)||!canPop())return;
      if(!active&&maxLife.mayWake(power().isInteractive(),false,SystemClock.elapsedRealtime())&&!getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()){
        if(!maxVisual.beginOwnWake())return;
        applyMaxPresentation(); // blank the old page before requesting the already-authorized wake
        ui.removeCallbacks(maxWakeTimeout);ui.postDelayed(maxWakeTimeout,8000);
        try{power().newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK|android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,"LeeOS:MaxHUD").acquire(8000);}catch(RuntimeException ignored){hideMax();}
      }else renderMax();
    }
    private void renderMax(){
      if(!active||!MaxHudService.enabled(this)||!maxLife.foreground()||!canPop()||maxStrip.getVisibility()==View.VISIBLE)return;
      MaxHudReceiver q=MaxHudService.inbox;if(q==null||q.pendingCount()==0)return;
      try{MaxHudReceiver.Display msg=q.nextDisplay(new MaxHudReceiver.Gate(true,power().isInteractive(),false,false,false,false),System.currentTimeMillis(),SystemClock.elapsedRealtime());
        if(msg!=null){ui.removeCallbacks(maxWakeTimeout);maxVisual.show();applyMaxPresentation();
          setNoticeText(msg.text);}
      }catch(java.io.IOException ignored){}
    }
    private final Runnable maxOff=()->{clearMaxStrip();maxVisual.dismissAfterDisplay();applyMaxPresentation();};
    private final ShortcutHandoff handoff=new ShortcutHandoff();
    private boolean shortcutHadFocus;
    private boolean handoffEnabled(){return getSharedPreferences("shortcut_handoff",0).getBoolean("enabled",true);}
    private boolean handoffReady(){return handoffEnabled()&&active&&hasWindowFocus()&&"home".equals(page)&&power().isInteractive()&&!getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()&&!AIQueue.hasPending()&&!noticeVisible()&&wifiQrScanner==null&&photoMacScanner==null&&voiceRecorder==null&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED&&AIQueue.canAsk();}
    private void tryShortcutReturn(){
        if(!handoffReady())return;
        handoff.onReturn(SystemClock.elapsedRealtime(),()->{
            if(handoffReady())startAIFromHold();
        });
    }
    @Override public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);maxLife.windowFocus(f);if(f){shortcutHadFocus=true;armMax();renderMax();tryShortcutReturn();}else {if(shortcutHadFocus&&handoffEnabled()&&"home".equals(page)&&power().isInteractive())handoff.lost(SystemClock.elapsedRealtime());else if(shortcutHadFocus)handoff.cancel();shortcutHadFocus=false;hideMax();}}
    @Override protected void onUserLeaveHint(){maxLife.userLeft();super.onUserLeaveHint();}
    @Override protected void onStop(){maxLife.stopped(power().isInteractive());super.onStop();}
    private int brightness=-1;
    private String deviceParent="home", bluetoothParent="home";
    private final Runnable confirmTap=()->{
        View selected=pendingView;pendingView=null;
        if(tap.single(SystemClock.uptimeMillis()) && this.active && selected!=null && this.options.contains(selected) && selected==getCurrentFocus())selected.performClick();
    };
    private final List<View> options=new ArrayList<>();
    private LinearLayout shell,menu,contentPanel;
    private View hudSpacer,dividerView;private TextView brandView,hudAnswer;
    private android.graphics.drawable.Drawable normalScrollBackground,normalMenuBackground;
    private boolean compactAI;private String compactNotice="";
    private ScrollView scroll;
    private LinearLayout homeMenu;
    private TextView clock,status,footer;
    private String page="home";
    private boolean active;
    boolean stockUiActive(){return active;}
    // Keep the HUD visible only for a question made on this screen, with a bounded deadline.
    private final MaxFollow maxFollow=new MaxFollow();
    private void refreshMaxFollow(){
        if(!active||!"aiResult".equals(page)||AIQueue.hasPending())return;
        DirectAIClient d=AIQueue.direct(); long now=SystemClock.elapsedRealtime();
        if(d==null||!d.selected()||!maxFollow.due(now))return;
        String req=maxFollow.id;
        d.follow(req,maxFollow.cursor,(ok,raw)->ui.post(()->{
            if(!active||!"aiResult".equals(page)){maxFollow.busy=false;return;}
            String update=maxFollow.receive(req,ok?raw:"",SystemClock.elapsedRealtime());
            android.util.Log.i("LeeOSFollow","transport="+ok+" result="+maxFollow.diagnostic+" newDisplay="+(update!=null&&!update.equals(shownAnswer)));
            if(update!=null&&!update.equals(shownAnswer))openAIAnswer(update);
        }));
    }
    private static final long HUD_VISIBLE_MS=8000L;
    private long aiWaitUntil=0,aiReadUntil=0;
    private final Runnable hideHUD=()->{if("aiResult".equals(page)){hudAnswer.setVisibility(View.INVISIBLE);footer.setVisibility(View.INVISIBLE);aiReadUntil=0;refreshDisplayPolicy();finish();}};
    private void scheduleHUDHide(){ui.removeCallbacks(hideHUD);ui.postDelayed(hideHUD,HUD_VISIBLE_MS);}
    private final Runnable answerArrival=()->ui.post(this::onAIAnswerArrived);
    private void refreshDisplayPolicy(){
        long now=SystemClock.elapsedRealtime();
        boolean recording=voiceRecorder!=null&&voiceRecorder.active();
        boolean waiting="ai".equals(page)&&AIQueue.hasPending()&&now<aiWaitUntil;
        boolean reading="aiResult".equals(page)&&(now<aiReadUntil||maxFollow.live(now));
        if(active&&(recording||waiting||reading||wifiQrScanner!=null||photoMacScanner!=null))getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void markQuestion(){aiWaitUntil=SystemClock.elapsedRealtime()+180000;refreshDisplayPolicy();}
    // Only an authenticated local send receipt for the current voice question may sleep.
    // Never lock over another app, after the user left, or on a failed send.
    private boolean completeSlackSubmit(){
        if(!AIQueue.takeSlackSubmitted())return false;
        if(!"ai".equals(page))return true;
        boolean maySleep=active&&hasWindowFocus()&&power().isInteractive()&&!AIQueue.hasPending();
        showHome();
        if(maySleep&&LockActionService.ready())sleepHome();
        else if(maySleep)footer.setText("已送出 · 熄屏服務未開啟");
        return true;
    }
    private void onAIAnswerArrived(){
        if(completeSlackSubmit())return;
        if(!"ai".equals(page)||aiWaitUntil<=SystemClock.elapsedRealtime())return;
        if(!active){
            // A screen timeout may have paused the Activity. Wake only this pending owner question;
            // never launch an Activity over another app or wake after leaving the AI page.
            android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);
            try{if(pm!=null&&!pm.isInteractive()){
                android.os.PowerManager.WakeLock w=pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK|android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP|android.os.PowerManager.ON_AFTER_RELEASE,"LeeOS:AIAnswer");
                w.acquire(HUD_VISIBLE_MS);
            }}catch(RuntimeException ignored){}
        }
        if(active)refreshAI();
    }
    private final Runnable ticker=new Runnable(){public void run(){if(!active)return;refreshStatus();refreshAI();renderMax();if(!MaxHudService.enabled(HomeActivity.this))refreshMaxFollow();refreshDisplayPolicy();ui.postDelayed(this,1000);}};

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        immerse();
        shell=new LinearLayout(this); shell.setOrientation(LinearLayout.VERTICAL);shell.setBackgroundColor(BLACK);shell.setPadding(dp(12),dp(8),dp(12),dp(8));
        brandView=label("LEE OS",14,true,INK);brandView.setLetterSpacing(0.16f);shell.addView(brandView);
        clock=label("",32,true,INK);clock.setGravity(Gravity.CENTER_VERTICAL);shell.addView(clock);
        status=label("",12,false,MUTED);shell.addView(status);
        dividerView=new View(this);dividerView.setBackgroundColor(MUTED);LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(-1,dp(1));dl.setMargins(0,dp(5),0,dp(5));shell.addView(dividerView,dl);
        hudSpacer=new View(this);hudSpacer.setBackgroundColor(BLACK);hudSpacer.setVisibility(View.GONE);shell.addView(hudSpacer,new LinearLayout.LayoutParams(-1,0,2));
        contentPanel=new LinearLayout(this);contentPanel.setOrientation(LinearLayout.VERTICAL);contentPanel.setBackgroundColor(BLACK);shell.addView(contentPanel,new LinearLayout.LayoutParams(-1,0,1));
        scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);menu=new LinearLayout(this);menu.setOrientation(LinearLayout.VERTICAL);scroll.addView(menu);normalScrollBackground=scroll.getBackground();normalMenuBackground=menu.getBackground();
        contentPanel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        homeMenu=new LinearLayout(this);homeMenu.setOrientation(LinearLayout.HORIZONTAL);homeMenu.setGravity(Gravity.BOTTOM);homeMenu.setPadding(0,0,0,dp(6));homeMenu.setVisibility(View.GONE);
        contentPanel.addView(homeMenu,new LinearLayout.LayoutParams(-1,0,1));
        hudAnswer=label("",16,false,INK);hudAnswer.setGravity(Gravity.TOP);hudAnswer.setPadding(dp(2),dp(4),dp(2),dp(4));hudAnswer.setLineSpacing(dp(2),1f);hudAnswer.setBackgroundColor(Color.TRANSPARENT);hudAnswer.setVisibility(View.GONE);contentPanel.addView(hudAnswer,new LinearLayout.LayoutParams(-1,0,1));
        footer=label("",11,false,MUTED);footer.setGravity(Gravity.CENTER_VERTICAL);contentPanel.addView(footer);
        android.widget.FrameLayout root=new android.widget.FrameLayout(this);root.setBackgroundColor(BLACK);root.addView(shell,new android.widget.FrameLayout.LayoutParams(-1,-1));
        maxStrip=label("",12,true,INK);maxStrip.setBackgroundColor(BLACK);maxStrip.setGravity(Gravity.CENTER);maxStrip.setSingleLine(false);maxStrip.setHorizontallyScrolling(false);maxStrip.setMaxLines(4);maxStrip.setLineSpacing(dp(1),1f);maxStrip.setEllipsize(android.text.TextUtils.TruncateAt.END);maxStrip.setVisibility(View.GONE);root.addView(maxStrip,new android.widget.FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        registerReceiver(maxScreen,new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF));
        setContentView(root);
        brightness=getPreferences(MODE_PRIVATE).getInt("hudBrightness",-1);
        applyBrightness();AIQueue.configure(this);AIQueue.listen(answerArrival);showHome();StockShortcut.publish(this);if(StockShortcut.isOpen(getIntent()))showAI();
    }
    private int dp(float s){return Math.round(getResources().getDisplayMetrics().density*s);}
    private TextView label(String s,int sp,boolean bold,int color){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(sp);t.setGravity(Gravity.CENTER_VERTICAL);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setIncludeFontPadding(false);t.setPadding(0,dp(3),0,dp(3));return t;}
    private GradientDrawable border(int fill,int edge){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(4));d.setStroke(dp(1),edge);return d;}
    private void reset(String screen,String title,String hint){
        if(!"aiResult".equals(screen))maxFollow.stop();
        hideMax();cancelTap();ui.removeCallbacks(hideHUD);footer.setVisibility(View.VISIBLE);if("photoMacScan".equals(page)&&!"photoMacScan".equals(screen))cancelPhotoMacScan();if("photoMacConfirm".equals(page)&&!"photoMacConfirm".equals(screen))photoMacPending=null;if("wifiQrScan".equals(page)&&!"wifiQrScan".equals(screen))cancelWifiQr();if("wifiQrConfirm".equals(page)&&!"wifiQrConfirm".equals(screen))wifiQrPending=null;page=screen;if(!"ai".equals(screen)){aiWaitUntil=0;}if(!"aiResult".equals(screen)){aiReadUntil=0;}refreshDisplayPolicy();
        boolean home="home".equals(screen);boolean lower=compactAI&&("ai".equals(screen)||"aiResult".equals(screen));
        brandView.setVisibility(lower?View.GONE:View.VISIBLE);dividerView.setVisibility(lower?View.GONE:View.VISIBLE);hudSpacer.setVisibility(lower?View.VISIBLE:View.GONE);
        LinearLayout.LayoutParams spacerParams=(LinearLayout.LayoutParams)hudSpacer.getLayoutParams();spacerParams.weight=lower?7:0;hudSpacer.setLayoutParams(spacerParams);LinearLayout.LayoutParams panelParams=(LinearLayout.LayoutParams)contentPanel.getLayoutParams();panelParams.weight=lower?2:1;contentPanel.setLayoutParams(panelParams);
        // On the optical HUD, black is unlit. No visible grey card behind text.
        if(lower){scroll.setBackgroundColor(Color.TRANSPARENT);menu.setBackgroundColor(Color.TRANSPARENT);footer.setBackgroundColor(Color.TRANSPARENT);contentPanel.setBackgroundColor(Color.TRANSPARENT);}
        else{scroll.setBackground(normalScrollBackground);menu.setBackground(normalMenuBackground);footer.setBackgroundColor(Color.TRANSPARENT);contentPanel.setBackgroundColor(BLACK);}
        scroll.setVisibility(lower||home?View.GONE:View.VISIBLE);homeMenu.setVisibility(home?View.VISIBLE:View.GONE);hudAnswer.setText("");hudAnswer.setVisibility(lower?View.VISIBLE:View.GONE);
        clock.setVisibility((lower||"aiResult".equals(screen))?View.GONE:View.VISIBLE);status.setVisibility((lower||"aiResult".equals(screen))?View.GONE:View.VISIBLE);
        footer.setTextSize(lower&&"ai".equals(screen)?15:11);footer.setTextColor(lower&&"ai".equals(screen)?INK:MUTED);footer.setGravity(lower?Gravity.CENTER:Gravity.CENTER_VERTICAL);options.clear();menu.removeAllViews();homeMenu.removeAllViews();scroll.scrollTo(0,0);footer.setText(hint);
        if(title!=null){TextView heading=label(title,13,true,INK);menu.addView(heading);}
        refreshStatus();
    }
    private void row(String name,Runnable action){
        boolean home="home".equals(page);TextView t=label(name,home?14:15,true,INK);if(home)t.setGravity(Gravity.CENTER);t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);t.setPadding(dp(home?2:9),0,dp(home?2:9),0);t.setFocusable(true);t.setFocusableInTouchMode(true);t.setClickable(true);
        StateListDrawable bg=new StateListDrawable();bg.addState(new int[]{android.R.attr.state_focused},border(Color.rgb(16,55,27),INK));bg.addState(new int[]{android.R.attr.state_pressed},border(Color.rgb(16,55,27),INK));bg.addState(new int[]{},border(BLACK,Color.rgb(43,88,50)));t.setBackground(bg);
        LinearLayout.LayoutParams lp=home?new LinearLayout.LayoutParams(0,dp(44),1f):new LinearLayout.LayoutParams(-1,dp(32));
        if(home){lp.setMargins(dp(2),0,dp(2),0);homeMenu.addView(t,lp);}else{lp.setMargins(0,dp(2),0,dp(2));menu.addView(t,lp);}options.add(t);
        t.setOnClickListener(v->action.run());
        t.setOnFocusChangeListener((v,focus)->{if(focus)v.requestRectangleOnScreen(new android.graphics.Rect(0,0,v.getWidth(),v.getHeight()),false);});
    }
    private void focusFirst(){focusAt(0);}
    private void focusAt(int i){if(i>=0&&i<options.size())options.get(i).requestFocus();}
    private void info(String s){TextView t=label(s,13,false,INK);t.setPadding(dp(4),dp(6),dp(4),dp(7));menu.addView(t);}
    private void showHome(){
        cancelVoice();compactAI=false;compactNotice="";reset("home",null,"單擊確認 · 雙擊熄屏 · 長按 AI");
        row("語音提問",this::startVoiceFromHome);
        row("設定",this::showSettings);
        focusFirst();
    }
    // Explicit click on the focused home entry uses the established compact listening path.
    // Never start a microphone from a background activity or external intent.
    private void startVoiceFromHome(){
        if(!"home".equals(page)||!active||!hasWindowFocus()||!power().isInteractive()
           ||getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())return;
        startAIFromHold();
    }
    private TextView aiStateLabel;private String shownAnswer="";private final List<String> answerPages=new ArrayList<>();private int answerPage=0;
    private VoiceRecorder voiceRecorder;
    private final SpeechEndDetector speechEnd=new SpeechEndDetector();
    private final Runnable voiceLimit=()->finishVoice();
    private final Runnable speechTick=new Runnable(){public void run(){
        if(!active||voiceRecorder==null||!voiceRecorder.active())return;
        int state=speechEnd.sample(SystemClock.elapsedRealtime(),voiceRecorder.amplitude());
        if(state==SpeechEndDetector.COMPLETE){finishVoice();return;}
        if(state==SpeechEndDetector.NO_SPEECH){cancelVoice();compactNotice="未偵測到語音 · 長按重試";showAI();return;}
        ui.postDelayed(this,100);
    }};
    private void startAIFromHold(){
        cancelTap();centerDown=-1;long now=SystemClock.uptimeMillis();
        if(now-lastAIHold<650)return;lastAIHold=now;
        if(!active)return;
        if(wifiQrScanner!=null||photoMacScanner!=null){footer.setText("請先取消 QR 掃描");return;}
        if(voiceRecorder!=null&&voiceRecorder.active())return;
        compactAI=true;compactNotice="";
        if(AIQueue.hasPending()){showAI();return;}
        shownAnswer=AIQueue.answer();showAI();toggleVoice();
    }
    private void refreshAI(){
        if(completeSlackSubmit())return;
        if(!"ai".equals(page)||aiStateLabel==null)return;
        if(compactAI){
            String state=voiceRecorder!=null&&voiceRecorder.active()?"聆聽中…":AIQueue.hasPending()?"處理中…":!compactNotice.isEmpty()?compactNotice:"長按 AI 提問";
            aiStateLabel.setText(state);
        }else aiStateLabel.setText(voiceRecorder!=null&&voiceRecorder.active()?"錄音中 · 請對眼鏡說話\n說完自動送出，最多 12 秒":AIQueue.status());
        String reply=AIQueue.answer();
        if(!reply.isEmpty()&&!reply.equals(shownAnswer)&&!(voiceRecorder!=null&&voiceRecorder.active())){DirectAIClient d=AIQueue.direct();maxFollow.begin(!MaxHudService.enabled(this)&&d!=null&&d.selected()?d.followId():"",SystemClock.elapsedRealtime());android.util.Log.i("LeeOSFollow","sessionStarted="+maxFollow.live(SystemClock.elapsedRealtime()));shownAnswer=reply;openAIAnswer(reply);}
    }
    private void openAIAnswer(String text){
        if(text==null||text.isEmpty())return;
        shownAnswer=text;compactAI=true;compactNotice="";paginate(text,answerPages,true);answerPage=0;showAIResult();
    }
    private void paginate(String text,List<String> pages){paginate(text,pages,false);}
    private void paginate(String text,List<String> pages,boolean lower){
        pages.clear();
        android.text.TextPaint paint=new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(16*getResources().getDisplayMetrics().scaledDensity);
        int width=Math.max(dp(100),getResources().getDisplayMetrics().widthPixels-dp(34));
        android.text.StaticLayout layout=android.text.StaticLayout.Builder.obtain(text,0,text.length(),paint,width)
            .setIncludePad(false).setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL).build();
        int lineHeight=Math.max(dp(20),layout.getLineBottom(0)-layout.getLineTop(0));
        int lines=lower?HudGeometry.pageLines(getResources().getDisplayMetrics().heightPixels,dp(16),dp(39),lineHeight):Math.max(3,Math.min(8,(Math.max(scroll.getHeight(),dp(160))-dp(24))/lineHeight));
        for(int first=0;first<layout.getLineCount();first+=lines){int last=Math.min(layout.getLineCount()-1,first+lines-1);pages.add(text.substring(layout.getLineStart(first),layout.getLineEnd(last)));}
        if(pages.isEmpty())pages.add(text);
    }
    private void showAIResult(){
        if(answerPages.isEmpty()){showAI();return;}
        compactAI=true;aiReadUntil=SystemClock.elapsedRealtime()+HUD_VISIBLE_MS;reset("aiResult",null,"");
        hudAnswer.setText(answerPages.get(answerPage));
        footer.setText((answerPage+1)+"/"+answerPages.size()+" · 前後翻頁");scheduleHUDHide();
    }
    private void submitAI(String value){
        if(!AIQueue.canAsk()){footer.setText("Max 需要私人 Wi-Fi 配對");return;}
        if(AIQueue.submit(value)){markQuestion();shownAnswer="";footer.setText("問題已送出 · "+AIQueue.route());refreshAI();}
        else footer.setText("目前有問題處理中，或文字太長");
    }
    private void showAI(){
        if(compactAI){
            reset("ai",null,"");aiStateLabel=footer;refreshAI();return;
        }
        reset("ai","AI 助理 · "+(AIQueue.maxMode()?"Max":"Hermes"),"單擊確認 · 雙擊返回");
        info("AI 路徑："+AIQueue.route()+" → Mac\n無需 USB；Wi-Fi 外出需要私人 VPN 路徑");
        aiStateLabel=label(AIQueue.status(),13,false,INK);menu.addView(aiStateLabel);
        row(voiceRecorder!=null&&voiceRecorder.active()?"結束錄音並送出":"語音提問",this::toggleVoice);
        row("測試 AI 回覆",()->submitAI("只回答：LeeOS AI 已連線。"));
        row("AI 連線設定",this::showAIRoute);
        row("文字提問",this::aiInput);
        row("取消目前問題",()->{cancelVoice();AIQueue.cancel();aiWaitUntil=0;refreshDisplayPolicy();shownAnswer=AIQueue.answer();showAI();});
        if(!AIQueue.answer().isEmpty())row("閱讀最新回答",()->openAIAnswer(AIQueue.answer()));
        row("返回首頁",this::showHome);refreshAI();focusFirst();
    }
    private void toggleVoice(){
        if(voiceRecorder!=null&&voiceRecorder.active()){finishVoice();return;}
        if(AIQueue.hasPending()){footer.setText("目前有問題處理中");return;}
        if(!AIQueue.canAsk()){compactNotice="Max 需要私人 Wi-Fi 配對";showAI();return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            compactNotice="授權後再長按 AI";requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},45);footer.setText(compactNotice);return;
        }
        compactAI=true;compactNotice="";
        voiceRecorder=new VoiceRecorder();
        try{voiceRecorder.start(this,()->ui.post(this::finishVoice));speechEnd.start(SystemClock.elapsedRealtime());getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);ui.postDelayed(voiceLimit,12000);ui.postDelayed(speechTick,100);showAI();}
        catch(Exception e){voiceRecorder.cancel();voiceRecorder=null;compactNotice="眼鏡麥克風無法啟動";showAI();}
    }
    private void finishVoice(){
        if(voiceRecorder==null||!voiceRecorder.active())return;
        ui.removeCallbacks(voiceLimit);ui.removeCallbacks(speechTick);java.io.File clip=voiceRecorder.finish();voiceRecorder=null;boolean accepted=clip!=null&&AIQueue.submitVoice(clip);if(accepted){markQuestion();shownAnswer="";}else refreshDisplayPolicy();if(!accepted&&clip!=null)clip.delete();
        if("ai".equals(page)){compactNotice=accepted?"":"錄音太短 · 長按重試";showAI();if(!compactAI)footer.setText(accepted?"錄音已送出 · "+AIQueue.route():"錄音太短或未成功");}
    }
    private void cancelVoice(){
        ui.removeCallbacks(voiceLimit);ui.removeCallbacks(speechTick);if(voiceRecorder!=null){voiceRecorder.cancel();voiceRecorder=null;}refreshDisplayPolicy();
    }
    private void showAIRoute(){
        reset("aiRoute","AI 連線設定","需先與個人 Mac 配對");
        DirectAIClient d=AIQueue.direct();
        info("目前："+(AIQueue.maxMode()?"Max":"Hermes")+" · "+AIQueue.route()+"\n私人 Wi-Fi 不需 iPhone App；外出需眼鏡本身可連私人 VPN。");
        if(d==null){info("私人 Wi-Fi 憑證或金鑰庫尚不可用");}
        else{
            row("使用 Max（不自動備援）",()->{if(!AIQueue.hasPending()){d.selectAssistant(true);showAIRoute();}});
            row("使用 Hermes（手動切換）",()->{if(!AIQueue.hasPending()){d.selectAssistant(false);showAIRoute();}});
            row("配對私人 Wi-Fi AI",()->pairDirect(d));
            if(d.paired())row("使用 Wi-Fi AI",()->{if(!AIQueue.hasPending()){d.select(true);showAIRoute();}});
            if(d.paired())row("清除 Wi-Fi 配對",()->{if(!AIQueue.hasPending())new android.app.AlertDialog.Builder(this).setMessage("清除眼鏡上的私人 AI 配對？").setNegativeButton("取消",null).setPositiveButton("清除",(a,b)->{d.forget();showAIRoute();}).show();});
        }
        row("返回 AI",this::showAI);focusFirst();
    }
    private void pairDirect(DirectAIClient d){
        if(AIQueue.hasPending()){footer.setText("請先完成目前問題");return;}
        android.widget.EditText edit=new android.widget.EditText(this);
        edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8)});
        new android.app.AlertDialog.Builder(this).setTitle("Mac 顯示的八位配對碼").setView(edit).setNegativeButton("取消",null).setPositiveButton("配對",(a,b)->{
            String pin=edit.getText().toString();edit.setText("");footer.setText("正在驗證私人連線…");
            d.pair(pin,(ok,msg)->ui.post(()->{if(!active||!"aiRoute".equals(page))return;showAIRoute();footer.setText(msg);}));
        }).show();
    }
    private void aiInput(){
        android.widget.EditText edit=new android.widget.EditText(this);edit.setHint("輸入要問 AI 的問題");edit.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("向 LeeOS AI 發問").setView(edit).setNegativeButton("取消",null).setPositiveButton("送出",(d,w)->submitAI(edit.getText().toString())).create();
        dialog.show();edit.requestFocus();if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
    private void showPhoto(){
        reset("photo","相機／相簿","單擊確認 · 雙擊返回");
        row("拍一張照片",this::takePhoto);
        row("開啟系統相機",this::openCamera);
        row("Mac 自動上傳",this::showPhotoMac);
        row("iPhone 照片同步",this::showPhotoSync);
        row("開啟系統相簿",()->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,MediaStore.Images.Media.EXTERNAL_CONTENT_URI));}
            catch(ActivityNotFoundException | SecurityException ex){footer.setText("目前無可用的相簿介面。");}
        });
        info("照片保存至眼鏡 DCIM/LeeOS。\n可選 Mac 自動上傳或 iPhone 同步（先配對）。\n只傳本人拍攝並已排隊的原圖。");
        row("返回首頁",this::showHome);focusFirst();
    }
    private void showPhotoMac(){
        reset("photoMac","原廠照片自動上傳","Wi-Fi／Tailscale 加密 · 雙擊返回");
        info(StockPhotoSyncService.status()+"\n"+(StockPhotoScope.configured()?"已確認原廠來源":"原廠照片來源待確認")+"\n"+(PhotoMacCredentials.paired(this)?"Mac 已配對":"Mac 未配對"));
        row("掃描 Mac 專用配對碼",this::startPhotoMacQr);
        if(StockPhotoSyncService.enabled(this))row("停止自動上傳",()->{StockPhotoSyncService.disable(this);stopService(new Intent(this,StockPhotoSyncService.class));showPhotoMac();});
        else row("啟用原廠新照片上傳",()->{
            if(!StockPhotoScope.configured()){footer.setText("尚未確認原廠相機儲存位置");return;}
            if(!PhotoMacCredentials.paired(this)){footer.setText("需先完成 Mac 照片配對");return;}
            if(!StockPhotoSyncService.allowed(this)){
                requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,Manifest.permission.ACCESS_MEDIA_LOCATION},64);return;
            }
            try{StockPhotoSyncService.enable(this);showPhotoMac();}catch(Exception e){footer.setText("啟用未完成");}
        });
        if(StockPhotoSyncService.enabled(this)){
            if(StockPhotoSyncService.videoEnabled(this))row("停止影片同步",()->{StockPhotoSyncService.disableVideo(this);showPhotoMac();});
            else row("啟用影片同步（含最近一段）",()->{
                try{if(StockPhotoSyncService.enableVideo(this))showPhotoMac();else footer.setText("請先啟用照片同步");}
                catch(Exception e){footer.setText("影片同步未啟用");}
            });
            info("影片：Movies/Camera/ 原廠格式 MP4，包含最近30分鐘內最後一段與後續新影片，最大512 MB。保留原始影音、不轉碼。");
        }
        info("只傳啟用後 DCIM/Camera/ 原廠格式的新 JPEG。原廠未記錄作者，同路徑且符合格式的照片亦可能同步；不讀舊相簿、不刪來源。");
        row("返回設定",this::showSettings);focusFirst();
    }
    private void cancelPhotoMacScan(){
        photoMacGeneration++;PhotoMacQrScanner q=photoMacScanner;photoMacScanner=null;
        if(q!=null)q.cancel();photoMacPending=null;refreshDisplayPolicy();
    }
    private void startPhotoMacQr(){
        if(!active||photo!=null||wifiQrScanner!=null||photoMacScanner!=null||AIQueue.hasPending()||(voiceRecorder!=null&&voiceRecorder.active())){footer.setText("請先完成相機或 AI 操作");return;}
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},PHOTO_MAC_QR_CAMERA);return;}
        reset("photoMacScan","掃描 Mac 配對碼","禁止分享配對碼 · 30 秒內掃描");
        info("對準本人 Mac 顯示的 LeeOS 照片專用 QR。\n只掃配對碼，不儲存或上傳掃描影像。");
        row("取消",this::showPhotoMac);focusFirst();
        final int generation=++photoMacGeneration;
        photoMacScanner=new PhotoMacQrScanner(this,(pair,msg)->runOnUiThread(()->{
            if(!active||generation!=photoMacGeneration||!"photoMacScan".equals(page))return;
            photoMacScanner=null;refreshDisplayPolicy();
            if(pair==null){showPhotoMac();footer.setText(msg);return;}
            reset("photoMacConfirm","確認 Mac 配對","單擊確認 · 雙擊取消");
            photoMacPending=pair;
            info("Mac 私人 Tailscale連線\n"+(pair.mock?"合成測試：只傳測試圖、不傳真實照片":"正式：只傳已排隊的本人原圖"));
            row("確認並保存配對",()->{
                PhotoMacPair data=photoMacPending;if(data==null)return;
                try{StockPhotoSyncService.disable(this);stopService(new Intent(this,StockPhotoSyncService.class));PhotoMacCredentials.stop(this);PhotoMacCredentials.save(this,data);showPhotoMac();footer.setText("配對已保存，請選啟用自動上傳");}catch(Exception e){footer.setText("配對未保存");}
            });
            row("取消",this::showPhotoMac);focusFirst();
        }));
        refreshDisplayPolicy();photoMacScanner.start();
    }
    private void showPhotoSync(){
        reset("sync","iPhone 照片同步","Wi-Fi 本機加密傳輸 · 雙擊返回");
        info(PhotoSyncService.status()+"\n待收照片："+PhotoJournal.count(this));
        row("開啟藍牙直接傳輸",this::showBleSync);
        row("開始 Wi-Fi 同步服務",()->{
            if(PhotoMacCredentials.enabled(this)){footer.setText("請先停止 Mac 自動上傳");return;}
            startForegroundService(new Intent(this,PhotoSyncService.class));
            footer.setText("正在啟動；請稍後選顯示配對資料");
        });
        row("顯示配對資料",this::showPhotoPairing);
        row("加入測試圖（不使用相機）",()->{try{PhotoJournal.addTestImage(this);footer.setText("已加入合成測試圖，可在 iPhone 同步");}catch(Exception e){footer.setText("無法建立測試圖");}});
        row("停止同步服務",()->{stopService(new Intent(this,PhotoSyncService.class));showPhotoSync();});
        row("更換密鑰（解除舊配對）",()->{stopService(new Intent(this,PhotoSyncService.class));PhotoSyncService.forgetToken(this);footer.setText("舊配對已失效；重新開啟同步服務");});
        row("返回相機／相簿",this::showPhoto);focusFirst();
    }
    private void showBleSync(){
        reset("bleSync","藍牙直接傳輸","無需手機熱點 · 雙擊返回");
        info(BlePhotoService.status()+"\n待收照片："+PhotoJournal.count(this)+"\n"+(BlePhotoService.desired(this)?"已啟用自動傳輸":"未啟用自動傳輸"));
        row("啟動藍牙照片傳輸",()->{
            if(PhotoMacCredentials.enabled(this)){footer.setText("請先停止 Mac 自動上傳");return;}
            if(Build.VERSION.SDK_INT>=31&&(checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)!=PackageManager.PERMISSION_GRANTED)){
                requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_ADVERTISE},24);return;
            }
            if(Build.VERSION.SDK_INT<29){footer.setText("此功能需 Android 10 以上");return;}
            BlePhotoService.want(this,true);
            if(BlePhotoService.isRunning()){footer.setText("BLE 已啟動；"+BlePhotoService.status());return;}
            startForegroundService(new Intent(this,BlePhotoService.class));footer.setText("正在啟動，請稍後查看配對碼");
            ui.postDelayed(()->{if(active&&"bleSync".equals(page))showBleSync();},1500);
        });
        row("顯示／複製 BLE 配對碼",()->{
            String code=BlePhotoService.pairCode(this);
            if(code==null){footer.setText("請先啟動藍牙照片傳輸");return;}
            reset("blePair","BLE 配對碼（勿分享）","雙擊返回");
            info(code);
            row("複製配對碼",()->{ClipboardManager cb=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(ClipData.newPlainText("LeeOS BLE pairing",code));footer.setText("僅貼到自己的 iPhone LeeOS App");});row("返回",this::showBleSync);focusFirst();
        });
        row("刷新連線狀態",this::showBleSync);
        row("加入合成測試圖",()->{try{PhotoJournal.addTestImage(this);footer.setText("已加入測試圖，未開相機");}catch(Exception e){footer.setText("測試圖建立失敗");}});
        row("停止藍牙傳輸",()->{BlePhotoService.want(this,false);stopService(new Intent(this,BlePhotoService.class));showBleSync();});
        row("更換 BLE 密鑰",()->{stopService(new Intent(this,BlePhotoService.class));BlePhotoService.forget(this);footer.setText("已解除舊配對");});
        row("返回同步",this::showPhotoSync);focusFirst();
    }
    private void showPhotoPairing(){
        String[] data=PhotoSyncService.pairing();
        if(data==null){footer.setText("同步未啟動；請確認 Wi-Fi 已連線");return;}
        reset("syncPair","配對資料（勿分享）","雙擊返回");
        info("眼鏡 IP："+data[0]+"\n配對密鑰："+data[1]+"\n憑證指紋："+data[2]);
        row("複製配對碼",()->{
            ClipboardManager cb=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            cb.setPrimaryClip(ClipData.newPlainText("LeeOS pairing","LEE1:"+data[0]+":"+data[1]+":"+data[2]));
            footer.setText("已複製；僅貼到你自己的 LeeOS iPhone App");
        });
        row("返回同步",this::showPhotoSync);focusFirst();
    }
    private String btStatus(){
        try{
            if(Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)return "尚未授予藍牙連線權限";
            BluetoothManager manager=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
            BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
            if(adapter==null)return "此裝置無藍牙";
            if(!adapter.isEnabled())return "藍牙已關閉";
            return "藍牙已開啟 · "+(adapter.getScanMode()==BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE?"可被搜尋":"未開啟可見模式")+"\n已配對 "+adapter.getBondedDevices().size()+" 部（不代表目前連線）";
        }catch(SecurityException e){return "藍牙權限未授予";}
    }
    private void showBluetooth(){
        if(!"bluetooth".equals(page))bluetoothParent="settings".equals(page)?"settings":"home";
        reset("bluetooth","藍牙耳機","單擊確認 · 雙擊返回");
        info(btStatus()+"\n音樂／通話使用原廠藍牙硬體服務。");
        if(Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){
            row("授權藍牙連線",()->requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},20));
        }
        row("音量調整",this::showAudio);
        row("讓 iPhone 搜尋（120 秒）",this::startPairing);
        row("系統配對設定",()->openAndroidSetting(Settings.ACTION_BLUETOOTH_SETTINGS));
        info("長按觸控板：啟動個人 AI。");
        row("返回",this::backOrSleep);focusFirst();
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] p,int[] results){
        super.onRequestPermissionsResult(requestCode,p,results);
        if(requestCode==20 && "bluetooth".equals(page))showBluetooth();
        if(requestCode==21){pairingRequest=false;if(checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)==PackageManager.PERMISSION_GRANTED)startPairing();else footer.setText("未授予藍牙可見性權限");}
        if(requestCode==64&&"photoMac".equals(page)){showPhotoMac();footer.setText(StockPhotoSyncService.allowed(this)?"已授權，請選啟用":"未授權原圖讀取");}
        if(requestCode==PHOTO_MAC_QR_CAMERA){footer.setText(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED?"相機已授權，請再選一次配對掃描。":"未授權相機");}
        if(requestCode==WIFI_QR_CAMERA){footer.setText(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED?"相機已授權，請再選一次掃描。":"未授予相機權限");}
        if(requestCode==24){footer.setText("請再次選擇啟動藍牙照片傳輸");}
        if(requestCode==22){footer.setText(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED?"相機權限已允許；請再按快門。":"未授予相機權限");}
    }
    private AudioManager audio(){return (AudioManager)getSystemService(AUDIO_SERVICE);}
    private String audioParent="settings";
    private void showAudio(){
        if(!"audio".equals(page))audioParent=page;
        reset("audio","音量","單擊確認 · 雙擊返回");
        AudioManager a=audio();
        info(a==null?"無音訊服務":"媒體音量："+a.getStreamVolume(AudioManager.STREAM_MUSIC)+" / "+a.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        row("音量 +",()->{if(a!=null)a.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,0);showAudio();focusAt(0);});
        row("音量 −",()->{if(a!=null)a.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,0);showAudio();focusAt(1);});
        row("返回",this::backOrSleep);focusFirst();
    }
    private void applyBrightness(){
        WindowManager.LayoutParams lp=getWindow().getAttributes();lp.screenBrightness=brightness<0?-1f:brightness/100f;getWindow().setAttributes(lp);
        getPreferences(MODE_PRIVATE).edit().putInt("hudBrightness",brightness).apply();
    }
    private void showBrightness(){
        reset("brightness","LeeOS 顯示亮度","僅調整 LeeOS 畫面 · 雙擊返回");
        info(brightness<0?"亮度：系統預設":"亮度："+brightness+"%");
        row("亮度 +",()->{brightness=brightness<0?70:Math.min(100,brightness+10);applyBrightness();showBrightness();focusAt(0);});
        row("亮度 −",()->{brightness=brightness<0?50:Math.max(20,brightness-10);applyBrightness();showBrightness();focusAt(1);});
        row("恢復系統亮度",()->{brightness=-1;applyBrightness();showBrightness();focusAt(2);});
        row("返回設定",this::showSettings);focusFirst();
    }
    private void showNetwork(){
        reset("network","網路","單擊確認 · 雙擊返回");
        info(network()+"\n掃描 QR Code 連線，密碼不顯示、不上傳。");
        row("掃描 Wi-Fi QR Code",this::startWifiQr);
        row("連線 Wi-Fi（系統）",()->openAndroidSetting(Settings.ACTION_WIFI_SETTINGS));
        info(WifiKeepAliveService.status());
        row("開始熱點保活（15 分鐘）",()->{startForegroundService(new Intent(this,WifiKeepAliveService.class));footer.setText("每 30 秒檢查 Mac；不呼叫 AI");});
        row("停止熱點保活",()->{stopService(new Intent(this,WifiKeepAliveService.class));showNetwork();});
        row("返回設定",this::showSettings);focusFirst();
    }
    private void cancelWifiQr(){
        wifiQrGeneration++;WifiQrScanner w=wifiQrScanner;wifiQrScanner=null;
        if(w!=null)w.cancel();wifiQrPending=null;refreshDisplayPolicy();
    }
    private void startWifiQr(){
        if(!active||photo!=null||wifiQrScanner!=null||photoMacScanner!=null||AIQueue.hasPending()||(voiceRecorder!=null&&voiceRecorder.active())){footer.setText("請先完成目前的相機或 AI 操作");return;}
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},WIFI_QR_CAMERA);return;}
        reset("wifiQrScan","掃描 Wi-Fi QR Code","單點取消 · 雙擊返回");
        info("相機請對準 Wi-Fi QR Code\n約 15–30 公分，保持穩定\n30 秒未掃到會自動關閉相機。");row("取消掃描",this::showNetwork);focusFirst();
        final int gen=++wifiQrGeneration;
        wifiQrScanner=new WifiQrScanner(this,(data,message)->ui.post(()->{
            if(gen!=wifiQrGeneration||!active||!"wifiQrScan".equals(page))return;
            wifiQrScanner=null;refreshDisplayPolicy();
            if(data==null){showNetwork();footer.setText(message==null?"掃描失敗":message);return;}
            showWifiQrConfirm(data);
        }));
        wifiQrScanner.start();refreshDisplayPolicy();
    }
    private void showWifiQrConfirm(WifiQrData data){
        reset("wifiQrConfirm","確認 Wi-Fi 連線","請核對名稱後單擊確認 · 雙擊取消");wifiQrPending=data;
        info("網路："+data.ssid+"\n安全性："+data.security+(data.hidden?"（隱藏）":"")+(data.security.equals("OPEN")?"\n注意：此網路沒有密碼。":""));
        row("確認並連線",this::joinWifiQr);row("取消",this::showNetwork);focusFirst();
    }
    private void joinWifiQr(){
        final WifiQrData q=wifiQrPending;if(q==null)return;wifiQrPending=null;
        // This direct branch is only for the existing installed system launcher; ordinary apps use the standard Settings consent UI.
        try{
            android.net.wifi.WifiManager w=(android.net.wifi.WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
            int flags=getApplicationInfo().flags;
            if(w!=null&&(flags&(android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0&&w.isWifiEnabled()&&!q.security.equals("WPA3")){
                android.net.wifi.WifiConfiguration c=new android.net.wifi.WifiConfiguration();c.SSID=WifiQrData.quoted(q.ssid);c.hiddenSSID=q.hidden;
                if(q.security.equals("OPEN"))c.allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.NONE);
                else{c.allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.WPA_PSK);c.preSharedKey=q.password.matches("[0-9a-fA-F]{64}")?q.password:WifiQrData.quoted(q.password);}
                int id=w.addNetwork(c);
                if(id>=0&&w.enableNetwork(id,true)){showNetwork();footer.setText("已送出連線請求，等待 Wi-Fi…");verifyWifiJoin(w,id,SystemClock.elapsedRealtime()+15000);return;}
            }
        }catch(RuntimeException ignored){}
        // Android 11+ official saved-network dialog. User must approve, passwords remain on device.
        if(Build.VERSION.SDK_INT>=30){try{
            android.net.wifi.WifiNetworkSuggestion.Builder b=new android.net.wifi.WifiNetworkSuggestion.Builder().setSsid(q.ssid).setIsHiddenSsid(q.hidden);
            if(q.security.equals("WPA2"))b.setWpa2Passphrase(q.password);else if(q.security.equals("WPA3"))b.setWpa3Passphrase(q.password);
            ArrayList<android.net.wifi.WifiNetworkSuggestion> list=new ArrayList<>();list.add(b.build());
            Intent i=new Intent(Settings.ACTION_WIFI_ADD_NETWORKS);i.putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST,list);
            showNetwork();startActivityForResult(i,WIFI_QR_ADD);return;
        }catch(RuntimeException ignored){}}
        showNetwork();footer.setText("系統無法新增此 Wi-Fi，未回傳密碼。");
    }
    private void verifyWifiJoin(android.net.wifi.WifiManager w,int expected,long until){
        if(!active||!"network".equals(page))return;
        try{android.net.wifi.WifiInfo i=w.getConnectionInfo();if(i!=null&&i.getNetworkId()==expected&&i.getSupplicantState()==android.net.wifi.SupplicantState.COMPLETED){refreshStatus();footer.setText("已連上 Wi-Fi");return;}}catch(RuntimeException ignored){}
        if(SystemClock.elapsedRealtime()<until)ui.postDelayed(()->verifyWifiJoin(w,expected,until),1000);else footer.setText("尚未確認連線，請查看 Wi-Fi 設定");
    }
    private void showModule(String key,String title,String message){
        reset(key,title,"返回可回到 LeeOS 首頁");info(message);
        row("硬體測試",()->launch(DIAGNOSTICS,false));row("回 LeeOS",this::showHome);focusFirst();
    }
    private void showDevice(){
        reset("device","裝置資訊","離線模式  ·  不改系統設定");
        info("Android "+Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT+"\n"+getResources().getDisplayMetrics().widthPixels+" × "+getResources().getDisplayMetrics().heightPixels+" px\nLeeOS 0.4.42  ·  雙首頁\n"+battery()+"  ·  "+network()+"\nAI：眼鏡錄音，私人 Wi-Fi 或藍牙中繼。");
        row("回 LeeOS",this::showHome);focusFirst();
    }
    private void queryLaunchers(Map<String,ResolveInfo> found,String category){
        Intent query=new Intent(Intent.ACTION_MAIN).addCategory(category);
        for(ResolveInfo ri:getPackageManager().queryIntentActivities(query,0)){
            if(ri.activityInfo==null || ri.activityInfo.packageName.equals(getPackageName())
                    || ri.activityInfo.packageName.startsWith("com.rokid."))continue;
            String key=ri.activityInfo.packageName+"/"+ri.activityInfo.name;
            if(!found.containsKey(key))found.put(key,ri);
        }
    }
    private void showApps(){
        reset("apps","應用程式","前後滑動／輕點啟動  ·  返回首頁");
        row("← 回 LeeOS",this::showHome);
        try{
            Map<String,ResolveInfo> unique=new LinkedHashMap<>();queryLaunchers(unique,Intent.CATEGORY_LAUNCHER);queryLaunchers(unique,Intent.CATEGORY_LEANBACK_LAUNCHER);
            List<ResolveInfo> list=new ArrayList<>(unique.values());list.sort((a,b)->String.valueOf(a.loadLabel(getPackageManager())).compareToIgnoreCase(String.valueOf(b.loadLabel(getPackageManager()))));
            for(ResolveInfo ri:list){final ComponentName c=new ComponentName(ri.activityInfo.packageName,ri.activityInfo.name);String title=String.valueOf(ri.loadLabel(getPackageManager()));row(title,()->launch(c,false));}
            if(list.isEmpty())info("沒有其他 App 可啟動。");
        }catch(RuntimeException ex){info("無法讀取應用程式列表");}
        focusFirst();
    }
    private void launch(ComponentName component,boolean home){
        try{
            Intent i=new Intent(Intent.ACTION_MAIN).setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if(home)i.addCategory(Intent.CATEGORY_HOME);
            startActivity(i);
        }catch(ActivityNotFoundException | SecurityException ex){footer.setText("此功能無法開啟。");}
    }
    // The user's two launchers coexist. Opening the OEM home is not changing the default.
    private static final ComponentName ROKID_HOME=new ComponentName("com.rokid.os.sprite.launcher","com.rokid.os.sprite.launcher.main.SpriteMainActivity");
    private void showHomeSwitch(){
        reset("homeSwitch","切換首頁","單擊確認 · 雙擊返回");
        String current="尚未確認";
        try{
            ResolveInfo ri=getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY);
            if(ri!=null&&ri.activityInfo!=null){
                if(getPackageName().equals(ri.activityInfo.packageName))current="LeeOS";
                else if(ROKID_HOME.getPackageName().equals(ri.activityInfo.packageName))current="原廠 Rokid";
                else current="由系統選擇";
            }
        }catch(RuntimeException ignored){}
        info("預設首頁："+current+"\n兩個首頁獨立保留，不會移除任何 App 或資料。");
        row("開啟原廠首頁",this::openRokidHome);
        row("選擇預設首頁（系統）",()->openAndroidSetting(Settings.ACTION_HOME_SETTINGS));
        row("返回設定",this::showSettings);focusFirst();
    }
    private void openRokidHome(){
        try{
            android.content.pm.ActivityInfo a=getPackageManager().getActivityInfo(ROKID_HOME,0);
            if(!a.enabled||!a.exported||(a.applicationInfo.flags&(android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))==0){
                footer.setText("未找到可用的原廠首頁，未切換。");return;
            }
            launch(ROKID_HOME,false);
        }catch(PackageManager.NameNotFoundException|RuntimeException ex){footer.setText("原廠首頁目前無法開啟，未切換。");}
    }
    private void showSettings(){
        reset("settings","LeeOS 設定","單擊確認 · 雙擊返回");
        row("切換首頁",this::showHomeSwitch);
        row("網路",this::showNetwork);
        row("AI 助理選項",()->{compactAI=false;showAI();});
        row("原廠照片自動上傳",this::showPhotoMac);
        row("快捷交棒："+(handoffEnabled()?"開":"關"),()->{getSharedPreferences("shortcut_handoff",0).edit().putBoolean("enabled",!handoffEnabled()).apply();handoff.cancel();showSettings();});
        android.content.SharedPreferences pref=getSharedPreferences("hud33",0);
        boolean live=MaxHudService.enabled(this),wake=pref.getBoolean("wake",false);
        row("MAX 回覆通知："+(live?"開 · "+MaxHudService.status:"關"),()->{
          if(!live&&(AIQueue.direct()==null||!AIQueue.direct().selected())){footer.setText("請先配對私人 Wi-Fi AI");return;}
          pref.edit().putBoolean("on",!live).apply();if(live){maxLife.cancel();hideMax();stopService(new Intent(this,MaxHudService.class));}else{MaxHudService.start(this);armMax();}showSettings();});
        if(live)row("MAX 休眠喚醒："+(wake?"開":"關"),()->{pref.edit().putBoolean("wake",!wake).apply();if(wake)maxLife.cancel();else armMax();showSettings();});
        row("熄屏授權",this::requestScreenLock);
        row("顯示亮度",this::showBrightness);
        row("音量",this::showAudio);
        row("裝置資訊",()->{deviceParent="settings";showDevice();});
        row("原廠通知整合："+(StockNotification.enabled(this)?"開":"關"),()->{StockNotification.setEnabled(this,!StockNotification.enabled(this));showSettings();});
        row("測試原廠通知（合成）",()->{if(StockNotification.test(this))finish();else footer.setText("系統通知不可用");});
        row("開啟原廠首頁",this::openRokidHome);
        row("返回首頁",this::showHome);focusFirst();
    }
    private void openAndroidSetting(String action){
        try{startActivity(new Intent(action));}
        catch(ActivityNotFoundException | SecurityException ex){footer.setText("目前系統未提供此設定。");}
    }
    private void startPairing(){
        if(Build.VERSION.SDK_INT>=31 && (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED || checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)!=PackageManager.PERMISSION_GRANTED)){
            if(!pairingRequest){pairingRequest=true;requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_ADVERTISE},21);}return;
        }
        try{
            Intent i=new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120);startActivityForResult(i,23);
        }catch(ActivityNotFoundException | SecurityException ex){footer.setText("目前無法開啟配對可見模式");}
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==WIFI_QR_ADD){showNetwork();if(resultCode==RESULT_OK&&data!=null){ArrayList<Integer> codes=data.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST);footer.setText(codes!=null&&!codes.isEmpty()&&(codes.get(0)==Settings.ADD_WIFI_RESULT_SUCCESS||codes.get(0)==Settings.ADD_WIFI_RESULT_ALREADY_EXISTS)?"Wi-Fi 已新增，系統將嘗試連線":"Wi-Fi 新增未確認");}else footer.setText("已取消 Wi-Fi 新增");}
        if(requestCode==23 && "bluetooth".equals(page)){showBluetooth();footer.setText(resultCode>0?"已允許可見："+resultCode+" 秒；請在 iPhone 搜尋。":"未啟用可見模式");}
    }
    private void takePhoto(){
        if(!active)return;
        if(wifiQrScanner!=null||photoMacScanner!=null){footer.setText("請先完成 QR 掃描");return;}
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.CAMERA},22);return;
        }
        if(Build.VERSION.SDK_INT<29){footer.setText("此測試版需 Android 10 以上");return;}
        if(photo!=null){footer.setText("正在拍照，請稍候。");return;}
        footer.setText("正在拍一張照片…");
        photo=new OneShotPhoto(this,result->runOnUiThread(()->{photo=null;if(active)footer.setText(result);}));
        photo.start();
    }
    private void openCamera(){
        try{startActivity(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));}
        catch(ActivityNotFoundException | SecurityException ex){footer.setText("目前系統未提供相機介面。");}
    }
    private ComponentName admin(){return new ComponentName(this,ScreenLockAdmin.class);}
    private void requestScreenLock(){
        if(LockActionService.ready()){footer.setText("熄屏權限已啟用");return;}
        try{
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }catch(ActivityNotFoundException | SecurityException ex){footer.setText("此系統不提供熄屏授權");}
    }
    // Explicit foreground double tap only. No app launched or device policy set silently.
    private void sleepHome(){
        if(!active||!hasWindowFocus()||!"home".equals(page)||!power().isInteractive())return;
        if(!LockActionService.ready()){requestScreenLock();return;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean accepted=LockActionService.lockFromExplicitHomeGesture();
        android.util.Log.i("LeeOSSleep","systemLockAccepted="+accepted);
        if(!accepted)footer.setText("原廠不支援此熄屏動作");
    }
    private void backOrSleep(){
        if("photoMacScan".equals(page)||"photoMacConfirm".equals(page)){cancelPhotoMacScan();showPhotoMac();return;}
        if("photoMac".equals(page)){showSettings();return;}
        if("wifiQrScan".equals(page)||"wifiQrConfirm".equals(page)){cancelWifiQr();showNetwork();return;}
        if(compactAI&&("aiResult".equals(page)||"ai".equals(page))){if(AIQueue.hasPending())AIQueue.cancel();showHome();return;}
        if("aiRoute".equals(page)){compactAI=false;showAI();return;}
        if("blePair".equals(page)){showBleSync();return;}
        if("bleSync".equals(page)){showPhotoSync();return;}
        if("syncPair".equals(page)){showPhotoSync();return;}
        if("sync".equals(page)){showPhoto();return;}
        if("audio".equals(page)){if("bluetooth".equals(audioParent)){String parent=bluetoothParent;showBluetooth();bluetoothParent=parent;}else showSettings();return;}
        if("bluetooth".equals(page)&&"settings".equals(bluetoothParent)){showSettings();return;}
        if("homeSwitch".equals(page)||"brightness".equals(page)||"network".equals(page)||("device".equals(page)&&"settings".equals(deviceParent))){showSettings();return;}
        if(!"home".equals(page)){showHome();return;}
        sleepHome();
    }
    private void cancelTap(){ui.removeCallbacks(confirmTap);pendingView=null;tap.cancel();}
    private String battery(){
        Intent i=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(i==null)return "電量 --";
        int level=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=i.getIntExtra(BatteryManager.EXTRA_SCALE,100);
        int state=i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
        return level<0||scale<=0?"電量 --":"電量 "+(level*100/scale)+"%"+(state==BatteryManager.BATTERY_STATUS_CHARGING?" ↑":"");
    }
    private String network(){
        try{
            ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);Network n=cm.getActiveNetwork();NetworkCapabilities c=n==null?null:cm.getNetworkCapabilities(n);
            if(c==null)return "網路未連線";
            if(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return "Wi-Fi";
            if(c.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH))return "藍牙網路";
            if(c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))return "有線網路";
            return "網路已連線";
        }catch(RuntimeException e){return "網路未知";}
    }
    private void refreshStatus(){if(clock==null)return;Date now=new Date();clock.setText(new SimpleDateFormat("HH:mm",Locale.TAIWAN).format(now));status.setText(new SimpleDateFormat("MM/dd EEE",Locale.TAIWAN).format(now)+"  ·  "+battery()+"  ·  "+network());}
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int code=e.getKeyCode();
        String input=e.getDevice()==null?"":e.getDevice().getName();
        boolean next=code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean prev=code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_LEFT;
        // A navigation swipe must page the visible notice before ordinary key handling dismisses it.
        if(noticeVisible()&&"ROKID,PSOC-TP-R".equals(input)&&e.getScanCode()==204)return true;
        if(noticeVisible()&&(next||prev)&&!("qpnp_pon".equals(input)&&e.getScanCode()==139)&&!("ROKID,PSOC-TP-R".equals(input)&&e.getScanCode()==148)){
            if(e.getAction()==KeyEvent.ACTION_DOWN&&!e.isCanceled())pageNotice(next?1:-1,e.getEventTime(),e.getRepeatCount());
            return true;
        }
        if(e.getAction()==KeyEvent.ACTION_DOWN&&maxVisual.hideHome())hideMax();
        // Factory camera owns its physical key. LeeOS does not capture or consume it.
        if("qpnp_pon".equals(input) && e.getScanCode()==139)return super.dispatchKeyEvent(e);
        if("ROKID,PSOC-TP-R".equals(input) && e.getScanCode()==204)return true;
        if("ROKID,PSOC-TP-R".equals(input) && e.getScanCode()==148){
            if(HoldTrigger.begin(e.getAction()==KeyEvent.ACTION_DOWN,e.getRepeatCount(),e.isCanceled()))startAIFromHold();
            return true;
        }
        if(next||prev){if("aiResult".equals(page)){if(e.getAction()==KeyEvent.ACTION_DOWN&&debounce.accept(next?1:-1,e.getEventTime(),e.getRepeatCount())){cancelTap();int n=Math.max(0,Math.min(answerPages.size()-1,answerPage+(next?1:-1)));if(n!=answerPage||hudAnswer.getVisibility()!=View.VISIBLE){answerPage=n;showAIResult();}}return true;}if(e.getAction()==KeyEvent.ACTION_DOWN)cancelTap();if(e.getAction()==KeyEvent.ACTION_DOWN&&debounce.accept(next?1:-1,e.getEventTime(),e.getRepeatCount())&&!options.isEmpty()){
            int i=options.indexOf(getCurrentFocus());View v=options.get(i<0?0:(i+(next?1:-1)+options.size())%options.size());v.requestFocus();
            v.requestRectangleOnScreen(new android.graphics.Rect(0,0,v.getWidth(),v.getHeight()),false);
        }return true;}
        if(code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER||code==KeyEvent.KEYCODE_NUMPAD_ENTER){
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){centerDown=SystemClock.uptimeMillis();return true;}
            if(e.getAction()==KeyEvent.ACTION_UP&&e.getRepeatCount()==0){
                long down=centerDown;long now=SystemClock.uptimeMillis();long held=down<0?0:now-down;centerDown=-1;
                if(e.isCanceled())return true;
                if(VoiceTap.finish(voiceRecorder!=null&&voiceRecorder.active(),down,now)){cancelTap();finishVoice();return true;}
                if(held>=650){startAIFromHold();return true;}
                if(SystemClock.uptimeMillis()-lastAIHold<650)return true;
                int result=tap.center(SystemClock.uptimeMillis());
                if(result==1){ui.removeCallbacks(confirmTap);pendingView=getCurrentFocus();ui.postDelayed(confirmTap,TapGesture.WINDOW+10);}
                else if(result==2){cancelTap();backOrSleep();}
            }
            return true;
        }
        if(code==KeyEvent.KEYCODE_BACK){
            if(e.getAction()==KeyEvent.ACTION_UP){ui.removeCallbacks(confirmTap);pendingView=null;if(tap.back(SystemClock.uptimeMillis()))backOrSleep();}
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e){
        int action=e.getActionMasked();
        if(action==android.view.MotionEvent.ACTION_DOWN){
            noticeTouch=noticeVisible();
            if(noticeTouch){noticeTouchX=e.getX();noticeTouchY=e.getY();return true;}
            if(maxVisual.hideHome())hideMax();
        }
        if(noticeTouch){
            if(action==android.view.MotionEvent.ACTION_UP){
                noticeTouch=false;
                if(noticeVisible()){
                    float dx=e.getX()-noticeTouchX,dy=e.getY()-noticeTouchY;
                    float delta=Math.abs(dx)>=Math.abs(dy)?dx:dy;
                    if(Math.abs(delta)>=dp(24))pageNotice(delta<0?1:-1,e.getEventTime(),0);
                    else hideMax();
                }
            }else if(action==android.view.MotionEvent.ACTION_CANCEL)noticeTouch=false;
            return true;
        }
        return super.dispatchTouchEvent(e);
    }
    @Override public void onBackPressed(){hideMax();cancelTap();if(tap.back(SystemClock.uptimeMillis()))backOrSleep();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);if(StockShortcut.isOpen(i))showAI();}
    private void immerse(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);}
    @Override protected void onResume(){super.onResume();active=true;MaxHudService.current=new java.lang.ref.WeakReference<>(this);maxLife.resumed();maxLife.windowFocus(hasWindowFocus());armMax();MaxHudService.start(this);StockPhotoSyncService.startIfEnabled(this);immerse();if(("wifiQrScan".equals(page)&&wifiQrScanner==null)||("wifiQrConfirm".equals(page)&&wifiQrPending==null))showNetwork();ui.removeCallbacks(ticker);ticker.run();tryShortcutReturn();}
    @Override protected void onPause(){if(shortcutHadFocus&&handoffEnabled()&&"home".equals(page)&&power().isInteractive())handoff.lost(SystemClock.elapsedRealtime());maxLife.paused(power().isInteractive(),SystemClock.elapsedRealtime());hideMax();active=false;cancelWifiQr();cancelPhotoMacScan();cancelVoice();cancelTap();if(photo!=null)photo.cancel();ui.removeCallbacks(ticker);super.onPause();}
    @Override protected void onDestroy(){handoff.cancel();maxLife.destroyed();unregisterReceiver(maxScreen);ui.removeCallbacks(maxOff);ui.removeCallbacks(maxWakeTimeout);if(MaxHudService.current.get()==this)MaxHudService.current.clear();cancelWifiQr();cancelPhotoMacScan();AIQueue.unlisten(answerArrival);ui.removeCallbacks(ticker);super.onDestroy();}
}
