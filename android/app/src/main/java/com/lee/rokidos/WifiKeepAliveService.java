package com.lee.rokidos;
import android.app.*;
import android.content.*;
import android.net.*;
import android.net.wifi.WifiManager;
import android.os.*;
import java.net.URL;
import java.io.*;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** User-started 15-minute network diagnostic. No AI requests, ambient sensing, or credentials. */
public final class WifiKeepAliveService extends Service {
    private static final int NOTIFICATION_ID=59;
    private static volatile String state="熱點保活未啟動";
    private volatile boolean running;private long start;
    private volatile HttpsURLConnection active;
    private ScheduledExecutorService worker;
    private WifiManager.WifiLock wifiLock;
    private PowerManager.WakeLock cpuLock;
    private SSLSocketFactory tls;
    private int ok=0,failed=0;
    private final Handler main=new Handler(Looper.getMainLooper());
    static String status(){return state;}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&"stop".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("leeos_keepalive","LeeOS 熱點保活",NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION_ID,notification("15 分鐘測試 · 每 30 秒檢查 Mac"));
        try{
            WifiManager wifi=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
            wifiLock=wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF,"LeeOS:HotspotProbe");wifiLock.setReferenceCounted(false);wifiLock.acquire();
            PowerManager pm=getSystemService(PowerManager.class);
            cpuLock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"LeeOS:HotspotProbe");cpuLock.setReferenceCounted(false);cpuLock.acquire(KeepAlivePolicy.DURATION+10000);
            Certificate cert;int res=getResources().getIdentifier("leeos_ai_cert","raw",getPackageName());
            try(InputStream in=getResources().openRawResource(res)){cert=CertificateFactory.getInstance("X.509").generateCertificate(in);}
            KeyStore ca=KeyStore.getInstance(KeyStore.getDefaultType());ca.load(null);ca.setCertificateEntry("owner-bridge",cert);
            TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(ca);
            SSLContext ssl=SSLContext.getInstance("TLS");ssl.init(null,tm.getTrustManagers(),null);tls=ssl.getSocketFactory();
            running=true;start=SystemClock.elapsedRealtime();ok=0;failed=0;state="熱點保活測試中";
            worker=Executors.newSingleThreadScheduledExecutor();worker.execute(this::probe);main.postDelayed(()->stopSelf(),KeepAlivePolicy.DURATION);
        }catch(Exception e){state="熱點保活無法啟動";stopSelf();}
        return START_NOT_STICKY;
    }
    private Notification notification(String msg){
        PendingIntent stop=PendingIntent.getService(this,59,new Intent(this,WifiKeepAliveService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"leeos_keepalive").setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("LeeOS 熱點保活測試").setContentText(msg).setOngoing(true).addAction(new Notification.Action.Builder(null,"停止",stop).build()).build();
    }
    private boolean hasWifi(){
        ConnectivityManager cm=getSystemService(ConnectivityManager.class);if(cm==null)return false;
        for(Network n:cm.getAllNetworks()){NetworkCapabilities caps=cm.getNetworkCapabilities(n);if(caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return true;}
        return false;
    }
    private void probe(){
        if(!running||!KeepAlivePolicy.shouldProbe(SystemClock.elapsedRealtime(),start))return;
        boolean success=false;HttpsURLConnection c=null;
        try{
            if(hasWifi()){
                c=(HttpsURLConnection)new URL("https://192.0.2.10:8766/health").openConnection();active=c;
                c.setSSLSocketFactory(tls);c.setConnectTimeout(4000);c.setReadTimeout(4000);c.setRequestMethod("GET");c.setInstanceFollowRedirects(false);
                success=c.getResponseCode()==200; // transport test only, not AI readiness
            }
        }catch(Exception ignored){}finally{if(c!=null)c.disconnect();active=null;}
        if(!running)return;if(success)ok++;else failed++;
        state="熱點保活 · 成功 "+ok+" / 失敗 "+failed;
        android.util.Log.i("LeeOSKeepAlive","probe success="+success+" total="+(ok+failed));
        try{getSystemService(NotificationManager.class).notify(NOTIFICATION_ID,notification(state));}catch(RuntimeException ignored){}
        long delay=KeepAlivePolicy.untilNext(SystemClock.elapsedRealtime(),start);
        if(running&&delay>0)try{worker.schedule(this::probe,delay,TimeUnit.MILLISECONDS);}catch(RejectedExecutionException ignored){}
    }
    @Override public void onDestroy(){
        running=false;main.removeCallbacksAndMessages(null);HttpsURLConnection c=active;if(c!=null)c.disconnect();if(worker!=null)worker.shutdownNow();
        if(wifiLock!=null&&wifiLock.isHeld())wifiLock.release();if(cpuLock!=null&&cpuLock.isHeld())cpuLock.release();
        if(ok+failed>0)state="測試結束 · 成功 "+ok+" / 失敗 "+failed;
        stopForeground(true);super.onDestroy();
    }
}
