package com.lee.rokidos;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;

/** Opt-in only. Reads and sends finalized original JPEGs from the verified stock camera source. */
public final class StockPhotoSyncService extends Service {
    private static final String PREF="stock_photo_sync_v1",VOL=MediaStore.VOLUME_EXTERNAL_PRIMARY;
    private static final int LIMIT=32*1024*1024;
    private static volatile String status="未啟用";
    private volatile boolean running;
    private volatile HttpsURLConnection connection;
    private Thread worker;
    private final Object signal=new Object();
    private boolean changed;
    private final android.database.ContentObserver observer=new android.database.ContentObserver(new Handler(Looper.getMainLooper())){
        @Override public void onChange(boolean selfChange){synchronized(signal){changed=true;signal.notifyAll();}}
    };
    static SharedPreferences pref(Context c){return c.getSharedPreferences(PREF,0);}
    static String status(){return status;}
    static boolean allowed(Context c){return Build.VERSION.SDK_INT>=30&&Build.VERSION.SDK_INT<=32&&c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED&&c.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    static boolean enabled(Context c){return StockPhotoScope.configured()&&allowed(c)&&pref(c).getBoolean("enabled",false)&&PhotoMacCredentials.paired(c);}
    static void disable(Context c){pref(c).edit().putBoolean("enabled",false).commit();}
    static void enable(Context c)throws Exception{
        if(!StockPhotoScope.configured()||!allowed(c)||!PhotoMacCredentials.paired(c)||PhotoMacCredentials.read(c).mock)throw new IOException("source or permission");
        if(!pref(c).edit().putString("version",MediaStore.getVersion(c,VOL)).putLong("baseline",MediaStore.getGeneration(c,VOL))
            .putString("session",UUID.randomUUID().toString()).putBoolean("enabled",true).commit())throw new IOException("checkpoint");
        startIfEnabled(c);
    }
    static void startIfEnabled(Context c){if(enabled(c))try{c.startForegroundService(new Intent(c,StockPhotoSyncService.class));}catch(RuntimeException e){status="需開啟 LeeOS 啟動";}}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&"stop".equals(i.getAction())){disable(this);stopSelf();return START_NOT_STICKY;}
        if(!enabled(this)){stopSelf();return START_NOT_STICKY;}
        if(running)return START_STICKY;
        NotificationManager n=getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("stock_photo_sync","原廠相片自動同步",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,49,new Intent(this,StockPhotoSyncService.class).setAction("stop"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        startForeground(49,new Notification.Builder(this,"stock_photo_sync").setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("原廠新照片同步至 Mac").setOngoing(true).addAction(new Notification.Action.Builder(null,"停止",stop).build()).build());
        running=true;getContentResolver().registerContentObserver(MediaStore.Images.Media.getContentUri(VOL),true,observer);worker=new Thread(this::work,"StockPhotoSync");worker.start();return START_STICKY;
    }
    @Override public void onDestroy(){running=false;try{getContentResolver().unregisterContentObserver(observer);}catch(RuntimeException ignored){}synchronized(signal){signal.notifyAll();}HttpsURLConnection c=connection;if(c!=null)c.disconnect();if(worker!=null)worker.interrupt();stopForeground(true);super.onDestroy();}
    private boolean live(){return running&&enabled(this);}
    private File spool()throws IOException{
        String session=pref(this).getString("session","");
        if(!session.matches("[0-9a-f-]{36}"))throw new IOException("session");
        File f=new File(new File(getFilesDir(),"stock-photo-spool"),session);
        if(!f.isDirectory()&&!f.mkdirs())throw new IOException("spool");return f;
    }
    private SharedPreferences ack(){return getSharedPreferences("stock_photo_ack_"+pref(this).getString("session",""),0);}
    private void work(){
        int pause=30000;
        while(live()){
            PowerManager.WakeLock w=null;
            try{
                w=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"LeeOS:StockPhoto");
                w.acquire(120000);
                PhotoMacPair pair=PhotoMacCredentials.read(this);
                if(pair.mock)throw new IOException("real pairing required");
                String version=pref(this).getString("version","");
                if(!version.equals(MediaStore.getVersion(this,VOL))){
                    disable(this);status="相簿版本變更，已暫停，請重新啟用";break;
                }
                File dir=spool();
                scan(dir,version,pref(this).getLong("baseline",Long.MAX_VALUE));
                if(live())send(dir,pair);
                if(live())status="自動上傳 · 等待原廠新照片";
                pause=30000;
            }catch(Exception e){status="等待連線或照片尚未可讀 · 原檔保留";pause=Math.min(pause*2,120000);}
            finally{if(w!=null&&w.isHeld())w.release();}
            try{synchronized(signal){if(live()&&!changed)signal.wait(pause);changed=false;}}catch(InterruptedException ignored){}
        }
        if(running)new Handler(Looper.getMainLooper()).post(this::stopSelf);
    }
    private void scan(File dir,String version,long baseline)throws Exception{
        Uri coll=MediaStore.Images.Media.getContentUri(VOL);
        String[] cols={"_id","owner_package_name","relative_path","generation_added","is_pending","is_trashed","mime_type","_size"};
        String selection="owner_package_name=? AND relative_path=? AND generation_added>? AND is_pending=0 AND is_trashed=0 AND mime_type=?";
        String[] args={StockPhotoScope.OWNER,StockPhotoScope.PATH,Long.toString(baseline),"image/jpeg"};
        try(Cursor c=getContentResolver().query(coll,cols,selection,args,"generation_added ASC, _id ASC")){
            if(c==null)throw new IOException("media query");
            while(live()&&c.moveToNext()){
                long row=c.getLong(0),gen=c.getLong(3),size=c.getLong(7);
                if(!StockPhotoScope.eligible(c.getString(1),c.getString(2),StockPhotoScope.OWNER,StockPhotoScope.PATH,gen,baseline,c.getInt(4)!=0,c.getInt(5)!=0,c.getString(6))||size<4||size>LIMIT)continue;
                String id=StockPhotoScope.id(version,StockPhotoScope.OWNER,StockPhotoScope.PATH,gen,row);
                if(ack().getBoolean(id,false))continue;
                File out=new File(dir,id+".jpg");if(out.isFile())continue;
                File[] pending=dir.listFiles((d,n)->n.endsWith(".jpg"));
                long bytes=0;if(pending!=null)for(File f:pending)bytes+=f.length();
                if(pending==null||pending.length>=64||bytes+size>256L*1024*1024)break;
                Uri uri=MediaStore.setRequireOriginal(ContentUris.withAppendedId(coll,row));
                File temp=new File(dir,id+".partial");
                try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream os=new FileOutputStream(temp)){
                    if(in==null)throw new IOException("no original");
                    byte[] buf=new byte[32768];long count=0;int n;
                    while((n=in.read(buf))!=-1){if(!live()||count+n>LIMIT)throw new IOException("stopped");os.write(buf,0,n);count+=n;}
                    if(count!=size)throw new IOException("not finalized");
                    os.flush();os.getFD().sync();
                }catch(Exception e){temp.delete();continue;}
                if(!live()){temp.delete();break;}
                if(!temp.renameTo(out))throw new IOException("spool commit");
            }
        }
    }
    private void send(File dir,PhotoMacPair pair)throws Exception{
        File[] files=dir.listFiles((d,n)->n.matches("[0-9a-f-]{36}\\.jpg"));
        if(files==null)throw new IOException("spool");java.util.Arrays.sort(files);
        for(File f:files){
            if(!live())return;
            String id=f.getName().substring(0,36);
            if(ack().getBoolean(id,false)){f.delete();continue;}
            int len=(int)f.length();if(len<4||len>LIMIT)throw new IOException("size");
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(f)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}
            String hash=PhotoJournal.hex(md.digest());
            status="正在上傳原廠原圖";
            HttpsURLConnection h=(HttpsURLConnection)new URL("https://"+PhotoMacPair.HOST+":"+PhotoMacPair.PORT+"/v1/photo").openConnection();
            connection=h;h.setSSLSocketFactory(PhotoMacPushService.pinned(pair.pin));h.setInstanceFollowRedirects(false);h.setConnectTimeout(5000);h.setReadTimeout(30000);h.setUseCaches(false);h.setRequestMethod("POST");h.setDoOutput(true);h.setFixedLengthStreamingMode(len);
            h.setRequestProperty("Content-Type","image/jpeg");h.setRequestProperty("Authorization","Bearer "+pair.token);h.setRequestProperty("X-Photo-ID",id);h.setRequestProperty("X-Photo-SHA256",hash);h.setRequestProperty("X-Photo-Mode","real");
            try{
                try(InputStream in=new FileInputStream(f);OutputStream out=h.getOutputStream()){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){if(!live())throw new IOException("stopped");out.write(b,0,n);}}
                int code=h.getResponseCode();if(code!=200&&code!=201)throw new IOException("not accepted");
                try(InputStream in=h.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] b=new byte[1024];int n;while((n=in.read(b))!=-1){if(out.size()+n>4096)throw new IOException("receipt");out.write(b,0,n);}
                    JSONObject r=new JSONObject(out.toString("UTF-8"));
                    if(!r.optBoolean("stored")||!id.equals(r.optString("id"))||!hash.equals(r.optString("sha256"))||!"real".equals(r.optString("mode")))throw new IOException("mismatch");
                }
                if(!ack().edit().putBoolean(id,true).commit())throw new IOException("checkpoint");
                f.delete(); // ONLY private spool copy after verified Mac receipt; never source URI
                status="Mac 已收到原圖";
            }finally{connection=null;h.disconnect();}
        }
    }
}
