package com.lee.rokidos;
import android.app.*;
import android.content.*;
import android.os.*;
import org.json.*;
import java.lang.ref.WeakReference;
public final class MaxHudService extends Service {
 static volatile MaxHudReceiver inbox;
 static volatile String status="等待連線";
 static WeakReference<HomeActivity> current=new WeakReference<>(null);
 static boolean enabled(Context c){return c.getSharedPreferences("hud33",0).getBoolean("on",false);}
 static void start(Context c){if(enabled(c))try{c.startForegroundService(new Intent(c,MaxHudService.class));}catch(RuntimeException e){status="背景服務不可用";}}
 private volatile boolean alive;private HandlerThread thread;private Handler worker;
 private final Handler ui=new Handler(Looper.getMainLooper());
 public IBinder onBind(Intent i){return null;}
 public int onStartCommand(Intent i,int f,int id){
  if(!enabled(this)){stopSelf();return START_NOT_STICKY;}
  if(alive)return START_STICKY;
  getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("maxhud33","MAX 回覆",NotificationManager.IMPORTANCE_LOW));
  startForeground(338,new Notification.Builder(this,"maxhud33").setSmallIcon(android.R.drawable.stat_notify_chat).setContentTitle("LeeOS · MAX 通知接收中").setOngoing(true).build());
  AIQueue.configure(this);alive=true;thread=new HandlerThread("MaxHUD");thread.start();worker=new Handler(thread.getLooper());worker.post(this::poll);ui.post(drainTicker);return START_STICKY;
 }
 private final Runnable drainTicker=new Runnable(){public void run(){
  if(!alive||!enabled(MaxHudService.this))return;
  HomeActivity a=current.get();if(a==null||!a.stockUiActive())StockNotification.drain(MaxHudService.this,inbox);
  ui.postDelayed(this,1000);
 }};
 private String cursor;
 private void poll(){
  if(!alive||!enabled(this))return;int delay=4500;
  try{
   DirectAIClient d=AIQueue.direct();if(d==null||!d.selected())throw new java.io.IOException();
   if(cursor==null){JSONObject sub=d.hud("subscribe",new JSONObject());cursor=sub.getString("cursor");
    if(inbox==null)inbox=new MaxHudReceiver(new AndroidMaxHudCheckpoint(this),"max-local",sub.getLong("ack_seq"));}
   status="已連線";
   JSONArray batch=d.hud("wait",new JSONObject().put("cursor",cursor).put("limit",1)).getJSONArray("events");
   if(!alive||!enabled(this))return;
   if(d.hudUsesWait())delay=100;
   if(batch.length()>0&&alive&&enabled(this)){
    JSONObject x=batch.getJSONObject(0);MaxHudReceiver.Event e=new MaxHudReceiver.Event(false,x.getString("conversation_id"),x.getString("event_id"),x.getLong("seq"),x.getString("cursor"),x.getLong("created_ms"),x.getString("text"));
    MaxHudReceiver.Receipt rc=inbox.receive(e,System.currentTimeMillis());
    if(rc!=MaxHudReceiver.Receipt.COMMITTED_ACK&&rc!=MaxHudReceiver.Receipt.DUPLICATE_ACK&&rc!=MaxHudReceiver.Receipt.STALE_ACK)throw new java.io.IOException();
    if(rc==MaxHudReceiver.Receipt.COMMITTED_ACK)ui.post(()->{HomeActivity a=current.get();if(alive&&a!=null)a.maxArrival();});
    cursor=d.hud("ack",new JSONObject().put("seq",e.seq).put("event_id",e.eventId).put("cursor",e.cursor)).getString("cursor");delay=500;
   }
   ui.post(()->{HomeActivity a=current.get();if(alive&&(a==null||!a.stockUiActive()))StockNotification.drain(this,inbox);});
   status="已連線";
  }catch(Exception e){status="等待私人中繼";cursor=null;delay=12000;}
  if(alive)worker.postDelayed(this::poll,delay);
 }
 public void onDestroy(){StockNotification.clear(this);alive=false;ui.removeCallbacksAndMessages(null);if(thread!=null)thread.quitSafely();stopForeground(true);super.onDestroy();}
}
