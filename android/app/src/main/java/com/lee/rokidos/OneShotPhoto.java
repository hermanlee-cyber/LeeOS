package com.lee.rokidos;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaActionSound;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Size;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.text.SimpleDateFormat;

/** One explicit foreground shutter; bounded unsaved RAM-only metering frames, one saved original JPEG. */
final class OneShotPhoto {
    interface Result {void done(String message);}
    private final Context context;
    private final Result result;
    private final HandlerThread thread=new HandlerThread("LeeOS-Shutter");
    private Handler worker;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader,meterReader;
    private CameraCharacteristics characteristics;
    private boolean captureStarted;private long meteringStarted;private int meteringFrames;
    private boolean aeReady,awbReady,aeUnknown=true,awbUnknown=true;
    private MediaActionSound sound;
    private boolean finished;
    OneShotPhoto(Context c,Result r){context=c.getApplicationContext();result=r;}
    void start(){
        thread.start();worker=new Handler(thread.getLooper());
        worker.postDelayed(()->finish("拍照逾時，未儲存照片"),10000);
        worker.post(this::open);
    }
    void cancel(){if(worker!=null)worker.post(()->finish("已取消拍攝"));}
    private void open(){
        try{
            CameraManager m=(CameraManager)context.getSystemService(Context.CAMERA_SERVICE);
            String id=null;
            for(String candidate:m.getCameraIdList()){
                Integer facing=m.getCameraCharacteristics(candidate).get(CameraCharacteristics.LENS_FACING);
                if(id==null)id=candidate;
                if(facing!=null&&facing==CameraCharacteristics.LENS_FACING_BACK){id=candidate;break;}
            }
            if(id==null){finish("系統未偵測到相機");return;}
            CameraCharacteristics ch=m.getCameraCharacteristics(id);characteristics=ch;
            StreamConfigurationMap map=ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes=map==null?null:map.getOutputSizes(ImageFormat.JPEG);
            Size best=null;
            if(sizes!=null)for(Size size:sizes)if(best==null||(long)size.getWidth()*size.getHeight()>(long)best.getWidth()*best.getHeight())best=size;
            if(best==null){finish("相機未提供 JPEG");return;}
            Size[] meters=map.getOutputSizes(ImageFormat.YUV_420_888);Size meter=null;
            if(meters!=null)for(Size x:meters){
                if((long)x.getWidth()*x.getHeight()>1920L*1080L)continue;
                if(meter==null||Math.abs((long)x.getWidth()*x.getHeight()-640L*480L)<Math.abs((long)meter.getWidth()*meter.getHeight()-640L*480L))meter=x;
            }
            if(meter==null){finish("相機未提供曝光預熱模式");return;}
            Integer orientation=ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
            final int rotation=orientation==null?0:orientation;
            reader=ImageReader.newInstance(best.getWidth(),best.getHeight(),ImageFormat.JPEG,1);
            reader.setOnImageAvailableListener(this::save,worker);
            meterReader=ImageReader.newInstance(meter.getWidth(),meter.getHeight(),ImageFormat.YUV_420_888,2);
            // Metering frames are discarded immediately. Pixel bytes are never accessed, stored or uploaded.
            meterReader.setOnImageAvailableListener(source->{try(Image unused=source.acquireLatestImage()){}catch(RuntimeException ignored){}},worker);
            sound=new MediaActionSound();sound.load(MediaActionSound.SHUTTER_CLICK);
            m.openCamera(id,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice d){if(finished){d.close();return;}camera=d;configure(rotation);}
                @Override public void onDisconnected(CameraDevice d){d.close();finish("相機已斷線");}
                @Override public void onError(CameraDevice d,int error){d.close();finish("相機錯誤："+error);}
            },worker);
        }catch(Exception e){finish("無法使用相機："+e.getClass().getSimpleName());}
    }
    private static boolean has(int[] values,int wanted){if(values!=null)for(int v:values)if(v==wanted)return true;return false;}
    private void apply3A(CaptureRequest.Builder b){
        b.set(CaptureRequest.CONTROL_MODE,CameraMetadata.CONTROL_MODE_AUTO);
        if(has(characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES),CaptureRequest.CONTROL_AE_MODE_ON))
            b.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON);
        if(has(characteristics.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES),CaptureRequest.CONTROL_AWB_MODE_AUTO))
            b.set(CaptureRequest.CONTROL_AWB_MODE,CaptureRequest.CONTROL_AWB_MODE_AUTO);
        if(has(characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES),CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE))
            b.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
    }
    private void configure(final int rotation){
        try{
            camera.createCaptureSession(Arrays.asList(reader.getSurface(),meterReader.getSurface()),new CameraCaptureSession.StateCallback(){
                @Override public void onConfigured(CameraCaptureSession s){
                    if(finished){s.close();return;} session=s;
                    try{
                        CaptureRequest.Builder b=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        b.addTarget(meterReader.getSurface());apply3A(b);
                        meteringStarted=SystemClock.elapsedRealtime();
                        s.setRepeatingRequest(b.build(),new CameraCaptureSession.CaptureCallback(){
                            @Override public void onCaptureCompleted(CameraCaptureSession cs,CaptureRequest req,TotalCaptureResult data){
                                if(finished||captureStarted)return;
                                meteringFrames++;
                                Integer ae=data.get(CaptureResult.CONTROL_AE_STATE),awb=data.get(CaptureResult.CONTROL_AWB_STATE);
                                aeUnknown=ae==null;awbUnknown=awb==null;
                                aeReady=ae!=null&&(ae==CaptureResult.CONTROL_AE_STATE_CONVERGED||ae==CaptureResult.CONTROL_AE_STATE_LOCKED||ae==CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED);
                                awbReady=awb!=null&&(awb==CaptureResult.CONTROL_AWB_STATE_CONVERGED||awb==CaptureResult.CONTROL_AWB_STATE_LOCKED);
                                if(CameraWarmupPolicy.ready(SystemClock.elapsedRealtime()-meteringStarted,meteringFrames,aeReady,awbReady,aeUnknown,awbUnknown))takeStill(rotation);
                            }
                            @Override public void onCaptureFailed(CameraCaptureSession cs,CaptureRequest req,CaptureFailure f){/* bounded timeout still applies */}
                        },worker);
                        worker.postDelayed(()->{if(!finished&&!captureStarted){if(meteringFrames>=3)takeStill(rotation);else finish("相機自動曝光未就緒，未拍照");}},CameraWarmupPolicy.MAX_MS+200);
                    }catch(Exception e){finish("相機曝光預熱失敗："+e.getClass().getSimpleName());}
                }
                @Override public void onConfigureFailed(CameraCaptureSession s){s.close();finish("相機不支援預熱與原圖同時配置");}
            },worker);
        }catch(Exception e){finish("相機工作階段建立失敗");}
    }
    private void takeStill(int rotation){
        if(finished||captureStarted)return;
        captureStarted=true;
        try{
            // Stop metering requests; take exactly one original JPEG with the same 3A settings.
            session.stopRepeating();
            CaptureRequest.Builder b=camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(reader.getSurface());apply3A(b);
            if(aeReady&&Boolean.TRUE.equals(characteristics.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE)))b.set(CaptureRequest.CONTROL_AE_LOCK,true);
            if(awbReady&&Boolean.TRUE.equals(characteristics.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE)))b.set(CaptureRequest.CONTROL_AWB_LOCK,true);
            b.set(CaptureRequest.JPEG_ORIENTATION,rotation);
            b.set(CaptureRequest.JPEG_QUALITY,(byte)95);
            android.util.Log.i("LeeOSShutter","metering frames="+meteringFrames+" elapsedMs="+(SystemClock.elapsedRealtime()-meteringStarted)+" aeReady="+aeReady+" awbReady="+awbReady);
            session.capture(b.build(),new CameraCaptureSession.CaptureCallback(){
                @Override public void onCaptureFailed(CameraCaptureSession s,CaptureRequest r,CaptureFailure f){finish("相機未完成拍攝");}
            },worker);
        }catch(Exception e){finish("拍攝失敗："+e.getClass().getSimpleName());}
    }
    private void save(ImageReader source){
        if(finished||!captureStarted)return;
        Uri uri=null;
        ContentResolver resolver=context.getContentResolver();
        try(Image image=source.acquireNextImage()){
            if(image==null)throw new IllegalStateException();
            ByteBuffer buffer=image.getPlanes()[0].getBuffer();
            if(buffer.remaining()<4)throw new IllegalStateException();
            byte[] jpeg=new byte[buffer.remaining()];buffer.get(jpeg);
            if((jpeg[0]&255)!=255||(jpeg[1]&255)!=216)throw new IllegalStateException("invalid JPEG");
            ContentValues v=new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME,"LeeOS_"+new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date())+".jpg");
            v.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
            v.put(MediaStore.Images.Media.RELATIVE_PATH,"DCIM/LeeOS");
            v.put(MediaStore.Images.Media.IS_PENDING,1);
            uri=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
            if(uri==null)throw new IllegalStateException();
            try(OutputStream out=resolver.openOutputStream(uri)){if(out==null)throw new IllegalStateException();out.write(jpeg);}
            v.clear();v.put(MediaStore.Images.Media.IS_PENDING,0);
            if(resolver.update(uri,v,null,null)!=1)throw new IllegalStateException();
            Uri saved=uri;uri=null;
            if(sound!=null)sound.play(MediaActionSound.SHUTTER_CLICK);
            try{PhotoJournal.enqueue(context,saved,jpeg);finish("已拍照 · 原始照片保留，等待手機同步");}
            catch(Exception e){finish("已拍照 · 同步佇列未登錄，原檔仍保留");}
        }catch(Exception e){if(uri!=null)try{resolver.delete(uri,null,null);}catch(Exception ignored){}finish("照片儲存失敗："+e.getClass().getSimpleName());}
    }
    private void finish(String message){
        if(finished)return;finished=true;
        // Keep queued asynchronous close/open callbacks alive briefly; a late open closes immediately.
        if(session!=null)try{session.close();}catch(Exception ignored){}
        if(camera!=null)try{camera.close();}catch(Exception ignored){}
        if(reader!=null)try{reader.close();}catch(Exception ignored){}
        if(meterReader!=null)try{meterReader.close();}catch(Exception ignored){}
        if(sound!=null)try{sound.release();}catch(Exception ignored){}
        result.done(message);worker.postDelayed(thread::quitSafely,2000);
    }
}
