package com.lee.rokidos;
import android.content.Context;
import android.media.MediaRecorder;
import java.io.File;
import java.io.IOException;
import java.util.UUID;
/** Only an explicit owner press starts a bounded, temporary question recording. */
final class VoiceRecorder {
    private MediaRecorder recorder;private File file;private boolean started;
    boolean active(){return started;}
    int amplitude(){if(!started||recorder==null)return -1;try{return recorder.getMaxAmplitude();}catch(RuntimeException e){return -1;}}
    void start(Context ctx,Runnable limit)throws Exception{
        if(started)throw new IOException("already recording");
        File dir=new File(ctx.getCacheDir(),"leeos-ai-voice");if(!dir.exists()&&!dir.mkdirs())throw new IOException("cache unavailable");
        File[] old=dir.listFiles((d,n)->n.matches("[0-9a-f-]{36}\\.m4a"));
        if(old!=null)for(File f:old)if(System.currentTimeMillis()-f.lastModified()>3600000)f.delete();
        file=new File(dir,UUID.randomUUID().toString()+".m4a");
        recorder=new MediaRecorder();
        try{
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioChannels(1);recorder.setAudioSamplingRate(16000);recorder.setAudioEncodingBitRate(24000);
            recorder.setOutputFile(file.getAbsolutePath());
            recorder.setMaxDuration(15000);recorder.setMaxFileSize(96*1024);
            recorder.setOnInfoListener((r,what,extra)->{if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED||what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED)limit.run();});
            recorder.setOnErrorListener((r,what,extra)->limit.run());
            recorder.prepare();recorder.start();started=true;
        }catch(Exception e){cancel();throw e;}
    }
    File finish(){
        if(!started)return null;File out=file;boolean ok=false;
        try{recorder.stop();ok=out!=null&&out.length()>=1024&&out.length()<=96*1024;}catch(RuntimeException ignored){}
        try{recorder.release();}catch(Exception ignored){}
        started=false;recorder=null;file=null;
        if(ok)return out;if(out!=null)out.delete();return null;
    }
    void cancel(){
        if(recorder!=null){if(started)try{recorder.stop();}catch(Exception ignored){}try{recorder.release();}catch(Exception ignored){}}
        recorder=null;started=false;if(file!=null)file.delete();file=null;
    }
}
