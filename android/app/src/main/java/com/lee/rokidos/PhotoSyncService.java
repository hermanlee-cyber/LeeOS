package com.lee.rokidos;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.security.keystore.*;
import org.json.JSONObject;
import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.*;
import javax.net.ssl.*;
import javax.security.auth.x500.X500Principal;

/** Explicitly enabled local-only photo receiver endpoint. It cannot activate camera, read arbitrary files, or execute commands. */
public final class PhotoSyncService extends Service {
    private static final int PORT=9443, NOTIFICATION_ID=43;
    private static final String ALIAS="leeos-photo-sync-tls-v1";
    private static volatile String state="尚未啟動", host, token, certPin;
    private volatile boolean running;private volatile SSLServerSocket listener;private volatile SSLSocket current;private Thread thread;
    static String status(){return state;}
    static String[] pairing(){String h=host,t=token,p=certPin;return h!=null&&t!=null&&p!=null?new String[]{h,t,p}:null;}
    static void forgetToken(Context c){c.getSharedPreferences("leeos_photo_pair",MODE_PRIVATE).edit().remove("token").commit();token=null;}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&"stop".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("leeos_photo_sync","LeeOS 照片同步",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,PhotoSyncService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n=new Notification.Builder(this,"leeos_photo_sync").setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("LeeOS 照片同步")
            .setContentText("區域網路傳輸已啟用；僅限排隊的本人照片").setOngoing(true).addAction(new Notification.Action.Builder(null,"停止同步",stop).build()).build();
        startForeground(NOTIFICATION_ID,n);
        running=true;state="正在啟動同步";
        thread=new Thread(this::serve,"LeeOS-TLS-PhotoSync");thread.start();return START_NOT_STICKY;
    }
    @Override public void onDestroy(){
        running=false;host=null;certPin=null;token=null;state="同步已停止";
        try{if(current!=null)current.close();}catch(Exception ignored){}
        try{if(listener!=null)listener.close();}catch(Exception ignored){}
        stopForeground(true);super.onDestroy();
    }
    private static boolean privateIP(Inet4Address i){byte[] b=i.getAddress();int a=b[0]&255,c=b[1]&255;return a==10||(a==172&&c>=16&&c<=31)||(a==192&&c==168)||(a==169&&c==254);}
    private Inet4Address wifi(){
        ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities cap=cm.getNetworkCapabilities(n);LinkProperties lp=cm.getLinkProperties(n);
            if(cap==null||lp==null||!cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))continue;
            for(LinkAddress la:lp.getLinkAddresses())if(la.getAddress() instanceof Inet4Address&&privateIP((Inet4Address)la.getAddress()))return (Inet4Address)la.getAddress();
        }return null;
    }
    private SSLContext tls()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias(ALIAS)){
            KeyPairGenerator g=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
            Calendar until=Calendar.getInstance();until.add(Calendar.YEAR,5);
            g.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256)
                .setCertificateSubject(new X500Principal("CN=LeeOS Local Photo Sync")).setCertificateSerialNumber(BigInteger.ONE)
                .setCertificateNotBefore(new Date(System.currentTimeMillis()-86400000L)).setCertificateNotAfter(until.getTime()).build());g.generateKeyPair();
        }
        certPin=PhotoJournal.hex(MessageDigest.getInstance("SHA-256").digest(ks.getCertificate(ALIAS).getEncoded()));
        KeyManagerFactory kmf=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());kmf.init(ks,null);
        SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(kmf.getKeyManagers(),null,new SecureRandom());return ctx;
    }
    private String obtainToken()throws Exception{
        SharedPreferences p=getSharedPreferences("leeos_photo_pair",MODE_PRIVATE);String s=p.getString("token",null);
        if(s!=null&&s.matches("[a-f0-9]{64}"))return s;byte[] b=new byte[32];new SecureRandom().nextBytes(b);s=PhotoJournal.hex(b);
        if(!p.edit().putString("token",s).commit())throw new IOException("pairing");return s;
    }
    private void serve(){
        boolean failed=false;
        try{
            Inet4Address address=wifi();if(address==null)throw new IOException("無 Wi-Fi 私有 IP");
            SSLContext ctx=tls();token=obtainToken();
            if(!running)return;
            listener=(SSLServerSocket)ctx.getServerSocketFactory().createServerSocket();
            listener.bind(new InetSocketAddress(address,PORT));listener.setSoTimeout(2000);
            List<String> supported=Arrays.asList(listener.getSupportedProtocols());ArrayList<String> best=new ArrayList<>();
            if(supported.contains("TLSv1.3"))best.add("TLSv1.3");if(supported.contains("TLSv1.2"))best.add("TLSv1.2");
            if(best.isEmpty())throw new IOException("TLS");listener.setEnabledProtocols(best.toArray(new String[0]));
            host=address.getHostAddress();state="同步已開啟 · "+host;
            while(running){
                if(!address.equals(wifi()))throw new IOException("Wi-Fi 已變更，請重新啟動同步");
                try(SSLSocket socket=(SSLSocket)listener.accept()){
                    current=socket;socket.setSoTimeout(5000);
                    if(socket.getInetAddress() instanceof Inet4Address&&privateIP((Inet4Address)socket.getInetAddress())){
                        socket.startHandshake();handle(socket);
                    }
                }catch(SocketTimeoutException ignored){}catch(SSLException ignored){}catch(IOException ignored){}finally{current=null;}
            }
        }catch(Exception e){if(running){state="同步未啟動："+e.getClass().getSimpleName();failed=true;}}
        finally{
            running=false;host=null;certPin=null;token=null;
            try{if(listener!=null)listener.close();}catch(Exception ignored){}
            listener=null;if(failed){final String error=state;new Handler(Looper.getMainLooper()).post(()->{stopSelf();state=error;});}
        }
    }
    private static String line(InputStream in)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();for(int i=0;i<2048;i++){
            int x=in.read();if(x<0)throw new EOFException();if(x=='\n')return b.toString("US-ASCII").replace("\r","");
            if(x<32&&x!='\r'&&x!='\t')throw new IOException("header");b.write(x);
        }throw new IOException("line limit");
    }
    private void handle(SSLSocket socket)throws IOException{
        InputStream in=new BufferedInputStream(socket.getInputStream());OutputStream out=new BufferedOutputStream(socket.getOutputStream());String[] req=line(in).split(" ");
        if(req.length!=3||!req[2].equals("HTTP/1.1")){reply(out,400,"text/plain",new byte[0]);return;}
        Map<String,String> headers=new HashMap<>();boolean ended=false;
        for(int i=0;i<20;i++){String h=line(in);if(h.isEmpty()){ended=true;break;}int k=h.indexOf(':');if(k<1)throw new IOException("header");String name=h.substring(0,k).toLowerCase(Locale.US);if(headers.containsKey(name))throw new IOException("duplicate");headers.put(name,h.substring(k+1).trim());}
        if(!ended||headers.containsKey("transfer-encoding")||!"0".equals(headers.containsKey("content-length")?headers.get("content-length"):"0")){reply(out,400,"text/plain",new byte[0]);return;}
        String auth=headers.get("authorization"),expected="Bearer "+token;
        if(token==null||auth==null||!MessageDigest.isEqual(auth.getBytes(StandardCharsets.US_ASCII),expected.getBytes(StandardCharsets.US_ASCII))){reply(out,401,"text/plain",new byte[0]);return;}
        try{
            if("GET".equals(req[0])&&"/v1/queue".equals(req[1])){reply(out,200,"application/json",PhotoJournal.list(this));return;}
            String prefix="GET".equals(req[0])?"/v1/photo/":"POST".equals(req[0])?"/v1/ack/":"";
            if(prefix.isEmpty()||!req[1].startsWith(prefix)){reply(out,404,"text/plain",new byte[0]);return;}
            String id=req[1].substring(prefix.length());if(!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")){reply(out,404,"text/plain",new byte[0]);return;}
            if("POST".equals(req[0])){if(PhotoJournal.ack(this,id))reply(out,200,"application/json","{\"ok\":true}".getBytes(StandardCharsets.UTF_8));else reply(out,500,"text/plain",new byte[0]);return;}
            JSONObject row=PhotoJournal.get(this,id);if(row==null){reply(out,404,"text/plain",new byte[0]);return;}
            int size=row.getInt("byteCount");if(size<4||size>32*1024*1024){reply(out,500,"text/plain",new byte[0]);return;}
            // No URI supplied by network caller; only internally registered owner-created data.
            try(InputStream source=getContentResolver().openInputStream(Uri.parse(row.getString("uri")))){
                if(source==null){reply(out,404,"text/plain",new byte[0]);return;}head(out,200,"image/jpeg",size);byte[] buf=new byte[8192];int remaining=size;
                while(remaining>0){int n=source.read(buf,0,Math.min(buf.length,remaining));if(n<0)throw new EOFException();out.write(buf,0,n);remaining-=n;}out.flush();
            }
        }catch(Exception e){throw new IOException("request failed",e);}
    }
    private static void head(OutputStream out,int code,String type,int length)throws IOException{
        out.write(("HTTP/1.1 "+code+" "+(code==200?"OK":"Error")+"\r\nContent-Type: "+type+"\r\nContent-Length: "+length+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
    }
    private static void reply(OutputStream out,int code,String type,byte[] data)throws IOException{head(out,code,type,data.length);out.write(data);out.flush();}
}
