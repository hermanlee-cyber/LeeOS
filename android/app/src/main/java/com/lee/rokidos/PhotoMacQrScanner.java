package com.lee.rokidos;
import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Size;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Owner explicitly starts a bounded scan. Frames are RAM-only, never saved or uploaded. */
final class PhotoMacQrScanner {
    interface Callback {void done(PhotoMacPair data,String status);}
    private final Context context;private final Callback callback;
    private final HandlerThread thread=new HandlerThread("LeeOS-PhotoMacQR");
    private final AtomicBoolean ended=new AtomicBoolean(false);
    private Handler worker;private CameraDevice camera;private CameraCaptureSession session;private ImageReader reader;private long lastDecode;
    private final Runnable timeout=()->finish(null,"\u6383\u63cf\u903e\u6642");
    PhotoMacQrScanner(Context c,Callback cb){context=c.getApplicationContext();callback=cb;}
    void start(){thread.start();worker=new Handler(thread.getLooper());worker.postDelayed(timeout,30000);worker.post(this::open);}
    void cancel(){if(worker!=null)worker.post(()->finish(null,"已取消掃描"));}
    private void open(){
        if(ended.get())return;
        try{
            CameraManager cm=(CameraManager)context.getSystemService(Context.CAMERA_SERVICE);String id=null;Size chosen=null;
            for(String x:cm.getCameraIdList()){
                CameraCharacteristics c=cm.getCameraCharacteristics(x);StreamConfigurationMap m=c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                Size[] sizes=m==null?null:m.getOutputSizes(ImageFormat.YUV_420_888);if(sizes==null||sizes.length==0)continue;
                Integer lens=c.get(CameraCharacteristics.LENS_FACING);if(id!=null&&(lens==null||lens!=CameraCharacteristics.LENS_FACING_BACK))continue;
                Size candidate=Arrays.stream(sizes).min(Comparator.comparingLong(z->Math.abs((long)z.getWidth()*z.getHeight()-1280L*720L))).orElse(null);
                id=x;chosen=candidate;if(lens!=null&&lens==CameraCharacteristics.LENS_FACING_BACK)break;
            }
            if(id==null||chosen==null){finish(null,"相機沒有可用的掃碼畫面");return;}
            reader=ImageReader.newInstance(chosen.getWidth(),chosen.getHeight(),ImageFormat.YUV_420_888,2);reader.setOnImageAvailableListener(this::frame,worker);
            cm.openCamera(id,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice d){if(ended.get()){d.close();return;}camera=d;configure();}
                @Override public void onDisconnected(CameraDevice d){d.close();finish(null,"相機已斷線");}
                @Override public void onError(CameraDevice d,int err){d.close();finish(null,"相機未能啟動");}
            },worker);
        }catch(Exception e){finish(null,"無法使用相機");}
    }
    private void configure(){
        try{camera.createCaptureSession(Collections.singletonList(reader.getSurface()),new CameraCaptureSession.StateCallback(){
            @Override public void onConfigured(CameraCaptureSession s){if(ended.get()){s.close();return;}session=s;try{CaptureRequest.Builder b=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);b.addTarget(reader.getSurface());b.set(CaptureRequest.CONTROL_MODE,CameraMetadata.CONTROL_MODE_AUTO);s.setRepeatingRequest(b.build(),null,worker);}catch(Exception e){finish(null,"相機掃碼啟動失敗");}}
            @Override public void onConfigureFailed(CameraCaptureSession s){s.close();finish(null,"相機不支援掃碼模式");}
        },worker);}catch(Exception e){finish(null,"相機掃碼配置失敗");}
    }
    private void frame(ImageReader source){
        try(Image im=source.acquireLatestImage()){
            if(im==null||ended.get()||SystemClock.elapsedRealtime()-lastDecode<250)return;lastDecode=SystemClock.elapsedRealtime();
            int w=im.getWidth(),h=im.getHeight();if(w<=0||h<=0||(long)w*h>12000000)return;
            Image.Plane p=im.getPlanes()[0];ByteBuffer v=p.getBuffer();int stride=p.getRowStride(),pix=p.getPixelStride(),base=v.position();if(pix<=0||stride<=0)return;
            byte[] y=new byte[w*h];for(int r=0;r<h;r++){int at=base+r*stride;if(at+(w-1)*pix>=v.limit())return;if(pix==1){v.position(at);v.get(y,r*w,w);}else for(int x=0;x<w;x++)y[r*w+x]=v.get(at+x*pix);}
            PlanarYUVLuminanceSource lum=new PlanarYUVLuminanceSource(y,w,h,0,0,w,h,false);
            Map<DecodeHintType,Object> hints=new EnumMap<>(DecodeHintType.class);hints.put(DecodeHintType.POSSIBLE_FORMATS,Collections.singletonList(BarcodeFormat.QR_CODE));hints.put(DecodeHintType.TRY_HARDER,true);hints.put(DecodeHintType.CHARACTER_SET,"UTF-8");
            Result decoded=new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(lum)),hints);
            if(decoded.getBarcodeFormat()!=BarcodeFormat.QR_CODE)return;
            try{PhotoMacPair qr=PhotoMacPair.parse(decoded.getText());finish(qr,"掃描成功");}catch(IllegalArgumentException e){finish(null,e.getMessage());}
        }catch(NotFoundException ignored){}catch(RuntimeException ignored){}
    }
    private void finish(PhotoMacPair data,String status){
        if(!ended.compareAndSet(false,true))return;
        worker.removeCallbacks(timeout);
        if(session!=null){try{session.stopRepeating();}catch(Exception ignored){}session.close();session=null;}
        if(camera!=null){camera.close();camera=null;}
        if(reader!=null){reader.close();reader=null;}
        worker.postDelayed(thread::quitSafely,1000);callback.done(data,status);
    }
}
