package com.lee.rokidos;
import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
/** Optional, user-enabled lock action. Never observes screen contents or key events. */
public final class LockActionService extends AccessibilityService {
    private static java.lang.ref.WeakReference<LockActionService> connected =
        new java.lang.ref.WeakReference<>(null);
    @Override protected void onServiceConnected(){
        android.accessibilityservice.AccessibilityServiceInfo info=getServiceInfo();
        info.eventTypes=0; info.flags=0; setServiceInfo(info);
        connected=new java.lang.ref.WeakReference<>(this);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){}
    @Override public void onInterrupt(){}
    @Override public void onDestroy(){if(connected.get()==this)connected.clear();super.onDestroy();}
    static boolean ready(){return android.os.Build.VERSION.SDK_INT>=28&&connected.get()!=null;}
    static boolean lockFromExplicitHomeGesture(){
        LockActionService s=connected.get();
        if(!ready()||s==null)return false;
        try{return s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);}
        catch(RuntimeException denied){return false;}
    }
}
