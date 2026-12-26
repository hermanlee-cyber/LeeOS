package com.lee.rokidos;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** Owner-paired, private Wi-Fi transport. No public endpoints, ambient capture or automatic BLE fallback. */
final class DirectAIClient {
    private static final String[] HOSTS={"198.51.100.10","192.0.2.10"};
    private static final String KEY="LeeOSDirectAI-v1", PREF="leeos_direct_ai";
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    interface Callback { void finish(boolean ok,String text); }
    private final Context app;
    private final SharedPreferences prefs;
    private final javax.net.ssl.SSLSocketFactory tls;
    DirectAIClient(Context context)throws Exception{
        app=context.getApplicationContext();prefs=app.getSharedPreferences(PREF,Context.MODE_PRIVATE);
        if(!prefs.getBoolean("hermesDefault027",false))prefs.edit().putString("assistant","hermes").putBoolean("hermesDefault027",true).apply();
        int res=app.getResources().getIdentifier("leeos_ai_cert","raw",app.getPackageName());
        if(res==0)throw new IOException("missing owner public certificate");
        Certificate cert;
        try(InputStream in=app.getResources().openRawResource(res)){cert=CertificateFactory.getInstance("X.509").generateCertificate(in);}
        KeyStore ca=KeyStore.getInstance(KeyStore.getDefaultType());ca.load(null);ca.setCertificateEntry("owner-bridge",cert);
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(ca);
        SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(null,tm.getTrustManagers(),null);tls=ctx.getSocketFactory();
    }
    boolean paired(){return prefs.contains("sealed")&&prefs.contains("iv");}
    boolean selected(){return paired()&&prefs.getBoolean("direct",false);}
    String assistant(){return "hermes".equals(prefs.getString("assistant","hermes"))?"hermes":"max";}
    void selectAssistant(boolean max){prefs.edit().putString("assistant",max?"max":"hermes").apply();}
    void select(boolean value){prefs.edit().putBoolean("direct",value&&paired()).apply();}
    void forget(){prefs.edit().clear().apply();}
    private SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        java.security.Key existing=ks.getKey(KEY,null);
        if(existing instanceof SecretKey)return (SecretKey)existing;
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    private void saveToken(String token)throws Exception{
        if(!token.matches("[0-9a-f]{64}"))throw new IOException("invalid token");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        String sealed=Base64.encodeToString(c.doFinal(token.getBytes(StandardCharsets.US_ASCII)),Base64.NO_WRAP);
        String iv=Base64.encodeToString(c.getIV(),Base64.NO_WRAP);
        if(!prefs.edit().putString("sealed",sealed).putString("iv",iv).putBoolean("direct",true).commit())throw new IOException("cannot save pairing");
    }
    private String token()throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));
        String value=new String(c.doFinal(Base64.decode(prefs.getString("sealed",""),Base64.NO_WRAP)),StandardCharsets.US_ASCII);
        if(!value.matches("[0-9a-f]{64}"))throw new IOException("invalid token");
        return value;
    }
    private JSONObject call(String host,String path,JSONObject body,String bearer,int timeout)throws Exception{
        boolean allowed=false;for(String h:HOSTS)if(h.equals(host))allowed=true;
        if(!allowed||!(path.matches("/v1/hud/(grant|subscribe|events|ack|wait)")||("/health".equals(path)||"/pair".equals(path)||"/chat".equals(path)||"/voice".equals(path))))throw new IOException("unknown endpoint");
        HttpsURLConnection conn=(HttpsURLConnection)new URL("https://"+host+":8766"+path).openConnection();
        conn.setSSLSocketFactory(tls); // default hostname/IP SAN verification remains enabled
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(2500);conn.setReadTimeout(timeout);
        conn.setUseCaches(false);conn.setRequestProperty("Connection","close");
        try{
            if(body!=null){
                byte[] data=body.toString().getBytes(StandardCharsets.UTF_8);
                if(data.length>140000)throw new IOException("body too large");
                conn.setRequestMethod("POST");conn.setDoOutput(true);conn.setFixedLengthStreamingMode(data.length);
                conn.setRequestProperty("Content-Type","application/json");
                if(bearer!=null)conn.setRequestProperty("Authorization","Bearer "+bearer);
                try(OutputStream out=conn.getOutputStream()){out.write(data);}
            }
            int status=conn.getResponseCode();if(status>=300&&status<400)throw new IOException("redirect denied");
            InputStream raw=status>=200&&status<300?conn.getInputStream():conn.getErrorStream();
            if(raw==null){
                if(status>=400){
                    String error=status==401?("/pair".equals(path)?"配對碼不正確":"私人 AI 配對已失效，請重新配對"):"私人 AI 未完成（HTTP "+status+"）";
                    return new JSONObject().put("_http",status).put("error",error);
                }
                throw new IOException("empty response");
            }
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            try(InputStream in=raw){byte[] chunk=new byte[4096];int n;while((n=in.read(chunk))!=-1){if(buf.size()+n>24000)throw new IOException("reply too large");buf.write(chunk,0,n);}}
            JSONObject value=new JSONObject(new String(buf.toByteArray(),StandardCharsets.UTF_8));
            value.put("_http",status);return value;
        }finally{conn.disconnect();}
    }
    private String reachable()throws Exception{
        for(String host:HOSTS){try{JSONObject health=call(host,"/health",null,null,2500);
            if(health.optInt("_http")==200&&health.optBoolean("ready")&&"private-tls".equals(health.optString("transport")))return host;
        }catch(Exception ignored){}}
        throw new IOException("private bridge unavailable");
    }
    void pair(String pin,Callback callback){
        if(pin==null||!pin.matches("[0-9]{8}")){callback.finish(false,"請輸入 Mac 顯示的八位配對碼");return;}
        WORK.execute(()->{try{
            String host=reachable();
            JSONObject result=call(host,"/pair",new JSONObject().put("pin",pin),null,5000);
            if(result.optInt("_http")!=200){callback.finish(false,"配對未成功："+result.optString("error","請重新確認"));return;}
            saveToken(result.getString("token"));callback.finish(true,"Wi-Fi AI 已安全配對");
        }catch(Exception e){callback.finish(false,"找不到私人 Mac 或憑證不符。請檢查 Wi-Fi／眼鏡 VPN。");}});
    }
    private String hudHost,hudGrant;
    private boolean hudWaitUnsupported;
    private volatile boolean hudUsingWait;
    boolean hudUsesWait(){return hudUsingWait;}
    synchronized JSONObject hud(String op,JSONObject data)throws Exception{
        if(!selected()||!op.matches("subscribe|events|ack|wait"))throw new IOException("unavailable");
        try{
            if(hudGrant==null){hudHost=reachable();hudWaitUnsupported=false;hudGrant=call(hudHost,"/v1/hud/grant",new JSONObject(),token(),5000).getString("grant");}
            data.put("conversation_id","max-local").put("subscriber_id","eye");
            String route="wait".equals(op)&&hudWaitUnsupported?"events":op;
            JSONObject result=call(hudHost,"/v1/hud/"+route,data,hudGrant,"wait".equals(route)?30000:6500);
            if("wait".equals(route)&&result.optInt("_http")==404){hudWaitUnsupported=true;route="events";result=call(hudHost,"/v1/hud/events",data,hudGrant,6500);}
            if("wait".equals(op))hudUsingWait="wait".equals(route)&&result.optInt("_http")==200;
            if(result.optInt("_http")!=200)throw new IOException("HUD offline");return result;
        }catch(Exception e){hudGrant=null;throw e;}
    }
    private volatile String followId="";
    String followId(){return followId;}
    private final ExecutorService followWork=Executors.newSingleThreadExecutor();
    void follow(String request,String cursor,Callback cb){
        followWork.execute(()->{
            try{
                if(!selected()||!request.equals(followId)){cb.finish(false,"");return;}
                JSONObject body=new JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("prompt","__LEE_DOT_PULL__:"+cursor);
                JSONObject r=call(reachable(),"/chat",body,token(),5000);
                cb.finish(r.optInt("_http")==200 && request.equals(followId),r.optString("answer"));
            }catch(Exception ignored){cb.finish(false,"");}
        });
    }
    void ask(String id,String question,byte[] audio,String sha,java.util.function.BooleanSupplier stillPending,Callback callback){
        WORK.execute(()->{
            try{
                if(!stillPending.getAsBoolean())return;
                String host=reachable();String bearer=token();
                if(!stillPending.getAsBoolean())return;
                JSONObject body=new JSONObject().put("id",id).put("assistant",assistant()).put("followHud",true);String path;
                if(audio!=null){body.put("audio",Base64.encodeToString(audio,Base64.NO_WRAP)).put("sha256",sha).put("slackOnly",true).put("followHud",false);path="/voice";}
                else{body.put("prompt",question);path="/chat";}
                if(!stillPending.getAsBoolean())return;
                JSONObject result=call(host,path,body,bearer,155000);
                boolean ok=result.optInt("_http")==200;
                String reply=ok?result.optString("answer"):result.optString("error","AI 未回覆");
                if(ok&&"__LEE_MAX_SENT_SLACK__".equals(reply)&&!(audio!=null&&result.optBoolean("submitted")&&"max-relay-submitted".equals(result.optString("provider")))){ok=false;reply="中繼回執格式錯誤";}
                if(reply.isEmpty()){ok=false;reply="AI 沒有回覆文字";}
                if(!question.startsWith("__LEE_DOT_PULL__:")&&stillPending.getAsBoolean())
                    followId=ok&&"max-relay".equals(result.optString("provider"))?id:"";
                callback.finish(ok,reply);
            }catch(Exception e){callback.finish(false,"Wi-Fi AI 未完成，請檢查私人 Mac、眼鏡網路或額度。未轉送到 BLE。");}
        });
    }
}
