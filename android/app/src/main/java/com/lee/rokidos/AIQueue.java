package com.lee.rokidos;
import org.json.JSONObject;
import java.util.UUID;
import java.io.*;
import java.security.MessageDigest;
import android.os.SystemClock;
import java.nio.charset.StandardCharsets;
/** Explicit owner questions only; relay is read/write via authenticated BLE. */
final class AIQueue {
    private static String id="",prompt="",kind="text",answer="",resultStatus="尚未發問";
    private static long lastPoll=0;private static String dotReply="";
    private static Runnable listener;
    private static DirectAIClient direct;
    private static boolean directPending=false,slackSubmitted=false;
    static synchronized boolean takeSlackSubmitted(){boolean x=slackSubmitted;slackSubmitted=false;return x;}
    static synchronized void configure(android.content.Context app){if(direct==null)try{direct=new DirectAIClient(app);}catch(Exception ignored){}}
    static synchronized DirectAIClient direct(){return direct;}
    static synchronized boolean maxMode(){return direct!=null&&"max".equals(direct.assistant());}
    static synchronized boolean canAsk(){return !maxMode()||(direct!=null&&direct.selected());}
    static synchronized String route(){return direct!=null&&direct.selected()?"私人 Wi-Fi":"iPhone 藍牙中繼";}
    private static synchronized boolean directStillPending(String request){return directPending&&id.equals(request);}
    private static synchronized void directResult(String requestId,boolean ok,String response){
        if(!directPending||!id.equals(requestId))return;
        // The existing result limit is bytes, not char count. Keep valid UTF-8.
        while(response.getBytes(StandardCharsets.UTF_8).length>6500)response=response.substring(0,response.offsetByCodePoints(response.length(),-1));
        directPending=false;result(requestId,response,ok?"1":"0");
    }
    static synchronized void listen(Runnable newListener){listener=newListener;}
    static synchronized void unlisten(Runnable oldListener){if(listener==oldListener)listener=null;}
    private static StringBuilder resultBuffer;private static int nextPart=0,totalParts=0;private static String partialOK="";
    private static File audio;private static String audioSha="";private static int audioSize=0;
    static synchronized String status(){
        boolean online=lastPoll>0&&SystemClock.elapsedRealtime()-lastPoll<18000;
        return (direct!=null&&direct.selected()?"私人 Wi-Fi AI":(online?"iPhone AI 中繼已連線":"等待 iPhone 背景喚醒"))+"\n"+resultStatus;
    }
    static synchronized String answer(){return answer;}
    static synchronized String takeDotReply(){String r=dotReply;dotReply="";return r;}
    static synchronized boolean submitDot(String cursor){
        if(!id.isEmpty()||(!cursor.isEmpty()&&!cursor.matches("[0-9a-f]{16}")))return false;
        clearParts();id=UUID.randomUUID().toString();prompt="__LEE_DOT_PULL__:"+cursor;kind="dot_caption";dotReply="";
        directPending=direct!=null&&direct.selected();
        if(directPending){String request=id;direct.ask(request,prompt,null,"",()->directStillPending(request),(ok,reply)->directResult(request,ok,reply));}
        else BlePhotoService.signalNewPhoto();return true;
    }
    static synchronized void cancelDot(){if("dot_caption".equals(kind)){directPending=false;clearParts();id="";prompt="";kind="text";BlePhotoService.signalNewPhoto();}dotReply="";}

    static synchronized boolean submit(String question){
        question=question.trim();if(question.isEmpty()||question.length()>500||!id.isEmpty()||!canAsk())return false;
        clearParts();slackSubmitted=false;id=UUID.randomUUID().toString();prompt=question;kind="text";answer="";
        directPending=direct!=null&&direct.selected();
        if(directPending){String request=id;resultStatus="正在連線私人 Wi-Fi AI";direct.ask(request,question,null,"",()->directStillPending(request),(ok,reply)->directResult(request,ok,reply));}
        else{resultStatus="等待 iPhone 轉送問題";BlePhotoService.signalNewPhoto();}return true;
    }
    static synchronized boolean hasPending(){return !id.isEmpty();}
    private static void clearParts(){resultBuffer=null;nextPart=0;totalParts=0;partialOK="";}
    private static void discardAudio(){if(audio!=null)audio.delete();audio=null;audioSha="";audioSize=0;}
    private static byte[] readAudio(File f)throws IOException{
        int n=(int)f.length();if(n<1024||n>96*1024)throw new IOException("recording length");byte[] b=new byte[n];try(DataInputStream in=new DataInputStream(new FileInputStream(f))){in.readFully(b);if(in.read()!=-1)throw new IOException("recording changed");}return b;
    }
    static synchronized boolean submitVoice(File file){
        if(!id.isEmpty()||file==null||!canAsk())return false;
        try{byte[] bytes=readAudio(file);discardAudio();audio=file;audioSize=bytes.length;audioSha=PhotoJournal.hex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(Exception e){file.delete();return false;}
        clearParts();slackSubmitted=false;id=UUID.randomUUID().toString();prompt="";kind="voice_blob";answer="";
        directPending=direct!=null&&direct.selected();
        if(directPending){
            String request=id;String sha=audioSha;resultStatus="錄音完成，傳送私人 Wi-Fi AI";
            try{byte[] bytes=readAudio(audio);direct.ask(request,"",bytes,sha,()->directStillPending(request),(ok,reply)->directResult(request,ok,reply));}
            catch(IOException e){cancel();return false;}
        }else{resultStatus="錄音完成，等待 iPhone 中繼";BlePhotoService.signalNewPhoto();}return true;
    }
    static synchronized byte[] audio(String requestId)throws IOException{
        if(directPending||id.isEmpty()||!id.equals(requestId)||!"voice_blob".equals(kind)||audio==null)return null;return readAudio(audio);
    }
    static synchronized boolean progress(String requestId,String state){
        if(directPending||id.isEmpty()||!id.equals(requestId))return false;
        if("uploading".equals(state))resultStatus="iPhone 正在轉傳錄音";
        else if("thinking".equals(state))resultStatus="Hermes 正在思考";
        else return false;
        lastPoll=SystemClock.elapsedRealtime();return true;
    }
    static synchronized JSONObject poll()throws Exception{
        lastPoll=SystemClock.elapsedRealtime();JSONObject r=new JSONObject();
        if(!id.isEmpty()&&!directPending){r.put("id",id).put("prompt",prompt).put("kind","dot_caption".equals(kind)?"text":kind);if("voice_blob".equals(kind)){r.put("audioBytes",audioSize).put("audioSha256",audioSha);}if("text".equals(kind))resultStatus="Hermes 正在處理問題";}else r.put("id","").put("prompt","").put("kind","text");
        return r;
    }
    static synchronized boolean result(String requestId,String text,String ok){
        if(directPending||id.isEmpty()||!id.equals(requestId)||text==null||text.trim().isEmpty()||text.getBytes(StandardCharsets.UTF_8).length>6500||!("1".equals(ok)||"0".equals(ok)))return false;
        discardAudio();clearParts();if("voice_blob".equals(kind)&&"1".equals(ok)&&"__LEE_MAX_SENT_SLACK__".equals(text)){slackSubmitted=true;answer="";resultStatus="已送出 · 回覆請看 Slack";}else if("dot_caption".equals(kind)){dotReply=text;}else{answer=text;resultStatus="1".equals(ok)?"AI 已回覆":"AI 未完成";}id="";prompt="";kind="text";lastPoll=SystemClock.elapsedRealtime();if(listener!=null)listener.run();return true;
    }
    static synchronized boolean resultPart(String id,String piece,String ok,int part,int total){
        if(directPending||!AIQueue.id.equals(id)||id.isEmpty()||piece==null||piece.getBytes(StandardCharsets.UTF_8).length>425||total<1||total>20||part<0||part>=total||!("1".equals(ok)||"0".equals(ok)))return false;
        if(part==0){resultBuffer=new StringBuilder();nextPart=0;totalParts=total;partialOK=ok;}
        if(resultBuffer==null||part!=nextPart||totalParts!=total||!partialOK.equals(ok))return false;
        resultBuffer.append(piece);nextPart++;
        if(resultBuffer.toString().getBytes(StandardCharsets.UTF_8).length>6500){clearParts();return false;}
        if(nextPart==totalParts){String message=resultBuffer.toString();return result(id,message,ok);}
        return true;
    }
    static synchronized void cancel(){directPending=false;discardAudio();clearParts();id="";prompt="";kind="text";resultStatus="已取消目前等待";BlePhotoService.signalNewPhoto(); }
}
