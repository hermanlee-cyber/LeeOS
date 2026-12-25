package com.lee.rokidos;

import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import org.json.JSONObject;

/** One-shot, non-recording network request; caller rechecks foreground and permissions. */
final class ShortcutHandoff {
    private static final String ENDPOINT="https://leeos.example.invalid:9445/v1/handoff/claim";
    private final ShortcutReturnGate gate=new ShortcutReturnGate();
    void lost(long now){gate.lost(now);}
    void cancel(){gate.cancel();}
    void onReturn(long now,Runnable callback){
        final long ticket=gate.begin(now);
        if(ticket<0)return;
        new Thread(()->{
            try{
                HttpsURLConnection c=(HttpsURLConnection)new URL(ENDPOINT).openConnection();
                try{
                    c.setConnectTimeout(1500);c.setReadTimeout(1500);c.setInstanceFollowRedirects(false);
                    c.setRequestMethod("POST");c.setDoOutput(true);c.setFixedLengthStreamingMode(2);
                    c.setRequestProperty("Content-Type","application/json");
                    try(java.io.OutputStream out=c.getOutputStream()){out.write(new byte[]{123,125});}
                    if(c.getResponseCode()!=200)return;
                    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                    try(InputStream in=c.getInputStream()){int b;while((b=in.read())!=-1){if(bytes.size()>=512)return;bytes.write(b);}}
                    JSONObject reply=new JSONObject(bytes.toString("UTF-8"));
                    if("leeos-shortcut-claim".equals(reply.optString("kind"))&&reply.optBoolean("listen"))new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{if(gate.finish(ticket,android.os.SystemClock.elapsedRealtime()))callback.run();});
                }finally{c.disconnect();}
            }catch(Exception ignored){}
        },"LeeOS-shortcut-handoff").start();
    }
}
