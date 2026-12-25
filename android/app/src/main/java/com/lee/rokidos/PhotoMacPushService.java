package com.lee.rokidos;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import javax.net.ssl.*;

/** Upload only locally registered original JPEGs; pair and enable explicitly, never camera capture. */
public final class PhotoMacPushService extends Service{
    private static final Object SIGNAL=new Object();
    private static volatile String status="未啟用";
    private volatile boolean running;private Thread thread;
    private volatile HttpsURLConnection current;
    static void signal(){synchronized(SIGNAL){SIGNAL.notifyAll();}}
    static String status(){return status;}
    static void startIfEnabled(Context c){if(PhotoMacCredentials.enabled(c))try{c.startForegroundService(new Intent(c,PhotoMacPushService.class));}catch(RuntimeException ignored){}}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int f,int id){
        if(i!=null&&"stop".equals(i.getAction())){PhotoMacCredentials.stop(this);stopSelf();return START_NOT_STICKY;}
        if(!PhotoMacCredentials.enabled(this)){stopSelf();return START_NOT_STICKY;}
        if(running){signal();return START_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("leeos_mac_photo","LeeOS Mac 照片上傳",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,44,new Intent(this,PhotoMacPushService.class).setAction("stop"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        startForeground(44,new Notification.Builder(this,"leeos_mac_photo").setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("LeeOS Mac 原圖上傳").setContentText("只傳已排隊並配對的照片").setOngoing(true).addAction(new Notification.Action.Builder(null,"停止",stop).build()).build());
        running=true;thread=new Thread(this::work,"LeeOS-PhotoMac");thread.start();return START_STICKY;
    }
    @Override public void onDestroy(){running=false;HttpsURLConnection h=current;if(h!=null)h.disconnect();signal();status="已停止";stopForeground(true);super.onDestroy();}
    private void waitFor(long ms){synchronized(SIGNAL){try{SIGNAL.wait(ms);}catch(InterruptedException ignored){}}}
    private void work(){
        long retry=3000;
        while(running&&PhotoMacCredentials.enabled(this)){
            PowerManager.WakeLock lock=null;
            try{
                PhotoMacPair pair=PhotoMacCredentials.read(this);
                JSONObject row=PhotoJournal.nextMac(this,pair.mock);
                if(row==null){status=pair.mock?"測試配對 · 等待合成圖":"自動上傳中 · 等待新照片";waitFor(20000);continue;}
                lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"LeeOS:PhotoPush");lock.acquire(90000);
                status=pair.mock?"傳送合成測試圖":"正在傳送原圖";
                upload(pair,row);
                if(!running||!PhotoMacCredentials.enabled(this))break;
                if(!PhotoJournal.ack(this,row.getString("id")))throw new IOException("checkpoint");
                status="Mac 已驗證接收";retry=3000;
            }catch(Exception e){if(lock!=null&&lock.isHeld())lock.release();status="尚未送達，已保留原圖 · 自動重試";waitFor(retry);retry=Math.min(retry*2,120000);}
            finally{if(lock!=null&&lock.isHeld())lock.release();}
        }
        if(running)new Handler(Looper.getMainLooper()).post(this::stopSelf);
    }
    static SSLSocketFactory pinned(String pin)throws Exception{
        X509TrustManager tm=new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] c,String a)throws CertificateException{throw new CertificateException("client trust unused");}
            public void checkServerTrusted(X509Certificate[] c,String a)throws CertificateException{
                try{if(c==null||c.length<1)throw new CertificateException("empty");
                    c[0].checkValidity();String actual=PhotoJournal.hex(MessageDigest.getInstance("SHA-256").digest(c[0].getEncoded()));
                    if(!MessageDigest.isEqual(actual.getBytes(StandardCharsets.US_ASCII),pin.getBytes(StandardCharsets.US_ASCII)))throw new CertificateException("wrong cert");
                }catch(GeneralSecurityException e){throw new CertificateException("certificate rejected",e);}
            }
        };
        SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(null,new TrustManager[]{tm},null);return ctx.getSocketFactory();
    }
    private void upload(PhotoMacPair pair,JSONObject row)throws Exception{
        String id=row.getString("id"),hash=row.getString("sha256");int length=row.getInt("byteCount");
        if(!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")||!hash.matches("[0-9a-f]{64}")||length<4||length>32*1024*1024)throw new IOException("photo metadata");
        HttpsURLConnection h=(HttpsURLConnection)new URL("https://"+PhotoMacPair.HOST+":"+PhotoMacPair.PORT+"/v1/photo").openConnection();
        current=h;h.setSSLSocketFactory(pinned(pair.pin)); // hostname/IP SAN verification still enforced
        h.setInstanceFollowRedirects(false);h.setConnectTimeout(5000);h.setReadTimeout(30000);h.setUseCaches(false);
        h.setRequestMethod("POST");h.setDoOutput(true);h.setFixedLengthStreamingMode(length);
        h.setRequestProperty("Content-Type","image/jpeg");h.setRequestProperty("Authorization","Bearer "+pair.token);h.setRequestProperty("X-Photo-ID",id);h.setRequestProperty("X-Photo-SHA256",hash);h.setRequestProperty("X-Photo-Mode",pair.mock?"mock":"real");h.setRequestProperty("Connection","close");
        try{
            Uri uri=Uri.parse(row.getString("uri"));
            try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=h.getOutputStream()){
                if(in==null)throw new IOException("photo missing");
                byte[] buf=new byte[32768];int left=length;
                while(left>0){if(!running||!PhotoMacCredentials.enabled(this))throw new IOException("stopped");int n=in.read(buf,0,Math.min(left,buf.length));if(n<0)throw new EOFException();out.write(buf,0,n);left-=n;}
                if(in.read()!=-1)throw new IOException("photo changed");out.flush();
            }
            int code=h.getResponseCode();if(code!=200&&code!=201)throw new IOException("not received");
            try(InputStream in=h.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[1024];int n;while((n=in.read(b))!=-1){if(out.size()+n>4096)throw new IOException("receipt");out.write(b,0,n);}
                JSONObject ack=new JSONObject(out.toString("UTF-8"));
                if(!ack.optBoolean("stored")||!id.equals(ack.optString("id"))||!hash.equals(ack.optString("sha256"))||!((pair.mock?"mock":"real").equals(ack.optString("mode"))))throw new IOException("receipt mismatch");
            }
        }finally{h.disconnect();current=null;}
    }
}
