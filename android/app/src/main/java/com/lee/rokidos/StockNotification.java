package com.lee.rokidos;
import android.app.*;
import android.content.*;
import android.os.*;
/** Public Android notification pipeline, opt-in. No overlay, no fake iPhone alert, no vendor-private IPC. */
final class StockNotification {
    static final String CHANNEL="leeos_stock_max_v1";
    static final int ID=339;
    static boolean enabled(Context c){return c.getSharedPreferences("stock_native_notice",0).getBoolean("enabled",false);}
    static void setEnabled(Context c,boolean enable){
        c.getSharedPreferences("stock_native_notice",0).edit().putBoolean("enabled",enable).apply();
        if(enable)channel(c);else clear(c);
    }
    private static NotificationManager channel(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel(CHANNEL,"MAX 回覆（原廠通知）",NotificationManager.IMPORTANCE_HIGH);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        ch.setSound(null,null);ch.enableVibration(false);ch.setShowBadge(false);n.createNotificationChannel(ch);
        return n;
    }
    static void clear(Context c){c.getSystemService(NotificationManager.class).cancel(ID);}
    static boolean test(Context c){
        NotificationManager n=channel(c);
        NotificationChannel ch=n.getNotificationChannel(CHANNEL);
        if(!StockNoticePolicy.mayPost(true,n.areNotificationsEnabled(),ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE,
             !c.getSystemService(KeyguardManager.class).isKeyguardLocked(),c.getSystemService(PowerManager.class).isInteractive()))return false;
        Notification item=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("MAX 原廠通知測試").setContentText("合成測試：若看到此訊息，原廠通知入口可用。")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setTimeoutAfter(MaxHudReceiver.DISPLAY_MS).setAutoCancel(true).build();
        n.notify(ID+1,item);return true;
    }
    static void drain(Context c,MaxHudReceiver q){
        if(q==null||!enabled(c)||!MaxHudService.enabled(c)||q.pendingCount()==0)return;
        NotificationManager n=channel(c);
        PowerManager p=c.getSystemService(PowerManager.class);
        KeyguardManager k=c.getSystemService(KeyguardManager.class);
        NotificationChannel ch=n.getNotificationChannel(CHANNEL);
        if(!StockNoticePolicy.mayPost(true,n.areNotificationsEnabled(),ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE,!k.isKeyguardLocked(),p.isInteractive()))return;
        // Durable claim uses the same existing queue and cursor, never a separate replay.
        try{
            MaxHudReceiver.Display msg=q.nextDisplay(new MaxHudReceiver.Gate(true,true,false,false,false,false),System.currentTimeMillis(),SystemClock.elapsedRealtime());
            if(msg==null)return;
            Intent intent=new Intent(StockShortcut.ACTION).setClass(c,HomeActivity.class);
            PendingIntent open=PendingIntent.getActivity(c,ID,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification publicVersion=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("MAX 新回覆").setVisibility(Notification.VISIBILITY_PUBLIC).build();
            Notification item=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("MAX").setContentText(msg.text).setStyle(new Notification.BigTextStyle().bigText(msg.text))
                .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicVersion)
                .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(MaxHudReceiver.DISPLAY_MS).build();
            n.notify(ID,item);
        }catch(java.io.IOException|RuntimeException ignored){}
    }
}
