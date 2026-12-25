package com.lee.rokidos;

import android.app.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Owner-enabled, authenticated BLE L2CAP photo delivery. No Wi-Fi or public server. */
public final class BlePhotoService extends Service {
    static final UUID SERVICE=UUID.fromString("b7f5f1a1-5296-4d2c-965c-86cb4c73f474");
    static final UUID PSM=UUID.fromString("b7f5f1a2-5296-4d2c-965c-86cb4c73f474");
    static final UUID QUEUE=UUID.fromString("b7f5f1a3-5296-4d2c-965c-86cb4c73f474");
    static final UUID HELLO=UUID.fromString("b7f5f1a4-5296-4d2c-965c-86cb4c73f474");
    static final UUID COMMAND=UUID.fromString("b7f5f1a5-5296-4d2c-965c-86cb4c73f474");
    static final UUID RESPONSE=UUID.fromString("b7f5f1a6-5296-4d2c-965c-86cb4c73f474");
    static final UUID CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    static final int MAX=32*1024*1024+1024;
    private static volatile String state="未啟動", activeCode;
    private static final SecureRandom random=new SecureRandom();
    private BluetoothAdapter adapter;private BluetoothGattServer gatt;private BluetoothLeAdvertiser advertiser;
    private volatile BluetoothServerSocket server;private volatile BluetoothSocket peer;
    private static volatile BlePhotoService instance;
    private volatile BluetoothDevice authenticated, subscriber;
    private BluetoothGattCharacteristic notifyQueue,notifyResponse;
    private final ExecutorService gattWorker=Executors.newSingleThreadExecutor();
    private final GattPipe pipe=new GattPipe();
    private volatile boolean running;private volatile long lastProgress;private byte[] token;
    private final ScheduledExecutorService watchdog=Executors.newSingleThreadScheduledExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock transferWake;
    private void keepAwake(){try{if(transferWake==null){PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);transferWake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"LeeOS:BLEPhoto");transferWake.setReferenceCounted(false);}transferWake.acquire(10*60*1000L);}catch(Exception ignored){}}
    private void releaseAwake(){try{if(transferWake!=null&&transferWake.isHeld())transferWake.release();}catch(Exception ignored){}}

    private final AdvertiseCallback advertising=new AdvertiseCallback(){
        @Override public void onStartSuccess(AdvertiseSettings s){state="BLE 傳輸可用 · 等待 iPhone";android.util.Log.i("LeeOSBLE","advertising ready");}
        @Override public void onStartFailure(int code){if(code==AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED){android.util.Log.i("LeeOSBLE","advertising already active");return;}fail("BLE 廣播失敗："+code);}
    };
    private final BluetoothGattServerCallback callback=new BluetoothGattServerCallback(){
        @Override public void onServiceAdded(int status,BluetoothGattService s){
            if(status!=BluetoothGatt.GATT_SUCCESS){fail("GATT 服務建立失敗");return;}
            advertise(false);
        }
        @Override public void onCharacteristicReadRequest(BluetoothDevice device,int requestId,int offset,BluetoothGattCharacteristic characteristic){
            ui.post(()->{
                if(HELLO.equals(characteristic.getUuid()))pipe.hello(device,requestId,offset);
                else gatt.sendResponse(device,requestId,BluetoothGatt.GATT_FAILURE,offset,null);
            });
        }
        @Override public void onCharacteristicWriteRequest(BluetoothDevice device,int requestId,BluetoothGattCharacteristic characteristic,boolean preparedWrite,boolean responseNeeded,int offset,byte[] value){
            byte[] copy=value.clone();
            ui.post(()->{
                boolean ok=COMMAND.equals(characteristic.getUuid())&&!preparedWrite&&offset==0&&pipe.part(device,copy);
                if(responseNeeded)gatt.sendResponse(device,requestId,ok?BluetoothGatt.GATT_SUCCESS:BluetoothGatt.GATT_FAILURE,0,null);
            });
        }
        @Override public void onDescriptorWriteRequest(BluetoothDevice device,int requestId,BluetoothGattDescriptor descriptor,boolean preparedWrite,boolean responseNeeded,int offset,byte[] value){
            byte[] copy=value.clone();
            ui.post(()->{
                int status=BluetoothGatt.GATT_FAILURE;
                if(CCCD.equals(descriptor.getUuid())&&!preparedWrite&&offset==0){
                    UUID c=descriptor.getCharacteristic().getUuid();
                    boolean enable=Arrays.equals(copy,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE), disable=Arrays.equals(copy,BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE);
                    if(RESPONSE.equals(c)&&(enable||disable)){pipe.responseSubscribed=enable?device:null;status=BluetoothGatt.GATT_SUCCESS;}
                    else if(QUEUE.equals(c)&&(enable||disable)){subscriber=enable?device:null;status=BluetoothGatt.GATT_SUCCESS;}
                }
                if(responseNeeded)gatt.sendResponse(device,requestId,status,0,null);
            });
        }
        @Override public void onMtuChanged(BluetoothDevice device,int mtu){ui.post(()->pipe.mtu.put(device,Math.max(23,Math.min(247,mtu))));}
        @Override public void onNotificationSent(BluetoothDevice device,int status){ui.post(()->pipe.sent(device,status));}
        @Override public void onPhyUpdate(BluetoothDevice device,int txPhy,int rxPhy,int status){android.util.Log.i("LeeOSBLE","GATT PHY tx="+txPhy+" rx="+rxPhy+" status="+status);}

        @Override public void onConnectionStateChange(BluetoothDevice device,int status,int newState){
            android.util.Log.i("LeeOSBLE","GATT state="+newState);
            if(newState==BluetoothProfile.STATE_DISCONNECTED){
                ui.post(()->{pipe.disconnect(device);if(device.equals(subscriber))subscriber=null;});
                if(running)ui.postDelayed(()->advertise(true),500);
            }
        }
    };
    private void advertise(boolean restart){
        if(!running||advertiser==null)return;
        try{
            if(restart)advertiser.stopAdvertising(advertising);
            AdvertiseSettings settings=new AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER).setConnectable(true).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_LOW).build();
            AdvertiseData data=new AdvertiseData.Builder().addServiceUuid(new ParcelUuid(SERVICE)).setIncludeDeviceName(false).build();
            advertiser.startAdvertising(settings,data,advertising);
        }catch(Exception e){fail("BLE 廣播不可用");}
    }
    private synchronized void refreshListener()throws IOException{
        BluetoothServerSocket old=server;server=null;
        if(old!=null)try{old.close();}catch(IOException ignored){}
        if(!running)return;
        BluetoothServerSocket fresh=adapter.listenUsingL2capChannel();
        if(!running){fresh.close();return;}server=fresh;
        android.util.Log.i("LeeOSBLE","new PSM="+fresh.getPsm());
    }
    static void signalNewPhoto(){
        BlePhotoService i=instance;
        if(i!=null)i.ui.post(()->i.pipe.notifyQueueIfIdle());
    }
    static String status(){return state;}
    static boolean isRunning(){BlePhotoService i=instance;return i!=null&&i.running;}
    static boolean desired(Context c){return c.getSharedPreferences("leeos_ble_pair",MODE_PRIVATE).getBoolean("enabled",false);}
    static void want(Context c,boolean enabled){c.getSharedPreferences("leeos_ble_pair",MODE_PRIVATE).edit().putBoolean("enabled",enabled).apply();}
    static String pairCode(Context c){return activeCode;}
    static void forget(Context c){want(c,false);c.getSharedPreferences("leeos_ble_pair",MODE_PRIVATE).edit().remove("secret").commit();activeCode=null;}
    private void fail(String msg){state=msg;ui.post(()->stopSelf());}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&"stop".equals(i.getAction())){want(this,false);stopSelf();return START_NOT_STICKY;}if(!desired(this)){stopSelf();return START_NOT_STICKY;}if(running)return START_STICKY;
        if(Build.VERSION.SDK_INT<29){state="需 Android 10 以上";stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);nm.createNotificationChannel(new NotificationChannel("leeos_ble_photo","LeeOS 藍牙照片",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,BlePhotoService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(44,new Notification.Builder(this,"leeos_ble_photo").setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("LeeOS 藍牙照片同步").setContentText("等待已配對 iPhone · 無網路相機").setOngoing(true).addAction(new Notification.Action.Builder(null,"停止",stop).build()).build());
        running=true;instance=this;state="BLE 服務啟動中";
        watchdog.scheduleAtFixedRate(()->{BluetoothSocket p=peer;if(p!=null&&SystemClock.elapsedRealtime()-lastProgress>60000)try{p.close();}catch(Exception ignored){}},5,5,TimeUnit.SECONDS);
        new Thread(this::run,"LeeOS-BLE-L2CAP").start();return START_STICKY;
    }
    private byte[] secret()throws Exception{
        SharedPreferences p=getSharedPreferences("leeos_ble_pair",MODE_PRIVATE);String s=p.getString("secret",null);
        if(s==null||!s.matches("[0-9a-f]{64}")){byte[] b=new byte[32];random.nextBytes(b);s=PhotoJournal.hex(b);if(!p.edit().putString("secret",s).commit())throw new IOException();}
        byte[] bytes=new byte[32];for(int j=0;j<32;j++)bytes[j]=(byte)Integer.parseInt(s.substring(j*2,j*2+2),16);
        activeCode="BLE1:"+s;return bytes;
    }
    private void run(){
        try{
            BluetoothManager manager=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);adapter=manager.getAdapter();
            if(adapter==null||!adapter.isEnabled())throw new IOException("bluetooth disabled");
            advertiser=adapter.getBluetoothLeAdvertiser();if(advertiser==null)throw new IOException("advertise unsupported");
            token=secret();
            gatt=manager.openGattServer(this,callback);if(gatt==null)throw new IOException("gatt server");
            BluetoothGattService service=new BluetoothGattService(SERVICE,BluetoothGattService.SERVICE_TYPE_PRIMARY);
            service.addCharacteristic(new BluetoothGattCharacteristic(HELLO,BluetoothGattCharacteristic.PROPERTY_READ,BluetoothGattCharacteristic.PERMISSION_READ));
            service.addCharacteristic(new BluetoothGattCharacteristic(COMMAND,BluetoothGattCharacteristic.PROPERTY_WRITE,BluetoothGattCharacteristic.PERMISSION_WRITE));
            notifyResponse=new BluetoothGattCharacteristic(RESPONSE,BluetoothGattCharacteristic.PROPERTY_NOTIFY,0);
            notifyResponse.addDescriptor(new BluetoothGattDescriptor(CCCD,BluetoothGattDescriptor.PERMISSION_READ|BluetoothGattDescriptor.PERMISSION_WRITE));
            service.addCharacteristic(notifyResponse);
            notifyQueue=new BluetoothGattCharacteristic(QUEUE,BluetoothGattCharacteristic.PROPERTY_NOTIFY,0);
            notifyQueue.addDescriptor(new BluetoothGattDescriptor(CCCD,BluetoothGattDescriptor.PERMISSION_READ|BluetoothGattDescriptor.PERMISSION_WRITE));
            service.addCharacteristic(notifyQueue);
            if(!gatt.addService(service))throw new IOException("gatt add");
            // GATT notifications carry authenticated ciphertext; no L2CAP listener needed.
            state="等待 iPhone GATT 配對";

        }catch(Exception e){if(running)fail("BLE GATT 無法啟動："+e.getClass().getSimpleName());}
    }
    private byte[] key(String direction,byte[] challenge)throws Exception{
        Mac h=Mac.getInstance("HmacSHA256");h.init(new SecretKeySpec(token,"HmacSHA256"));
        h.update(("LeeOS-BLE-v1:"+direction).getBytes(StandardCharsets.US_ASCII));return h.doFinal(challenge);
    }
    private static byte[] aad(long seq){return ByteBuffer.allocate(8).putLong(seq).array();}
    private static byte[] seal(byte[] key,long seq,byte[] data)throws Exception{
        byte[] nonce=new byte[12];random.nextBytes(nonce);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));c.updateAAD(aad(seq));byte[] encrypted=c.doFinal(data);ByteBuffer b=ByteBuffer.allocate(12+encrypted.length);b.put(nonce).put(encrypted);return b.array();
    }
    private static byte[] open(byte[] key,long seq,byte[] blob)throws Exception{
        if(blob.length<28)throw new IOException("frame");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(blob,0,12)));c.updateAAD(aad(seq));return c.doFinal(Arrays.copyOfRange(blob,12,blob.length));
    }
    private void exchange(BluetoothSocket socket)throws Exception{
        DataInputStream in=new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        DataOutputStream out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        byte[] challenge=new byte[32];random.nextBytes(challenge);out.write(new byte[]{'L','B','0','1'});out.write(challenge);out.flush();
        byte[] incoming=key("client",challenge),outgoing=key("server",challenge);long seq=0;
        while(running){
            int n=in.readInt();if(n<28||n>1024)throw new IOException("request limit");byte[] b=new byte[n];in.readFully(b);
            byte[] plain=open(incoming,seq,b);authenticated=socket.getRemoteDevice();if(seq==0)android.util.Log.i("LeeOSBLE","authenticated");lastProgress=SystemClock.elapsedRealtime();state="BLE 已驗證配對";
            JSONObject command=new JSONObject(new String(plain,StandardCharsets.UTF_8));byte[] result=command(command);
            byte[] encrypted=seal(outgoing,seq,result);out.writeInt(encrypted.length);
            for(int i=0;i<encrypted.length;i+=8192){int count=Math.min(8192,encrypted.length-i);out.write(encrypted,i,count);out.flush();lastProgress=SystemClock.elapsedRealtime();}
            seq++;if(seq>100000)throw new IOException("session limit");
        }
    }
    private static byte[] payload(int type,byte[] body){ByteBuffer b=ByteBuffer.allocate(1+body.length);b.put((byte)type).put(body);return b.array();}
    private byte[] command(JSONObject c)throws Exception{
        String op=c.optString("op");
        if("list".equals(op))return payload(0,PhotoJournal.list(this));
        if("ai_pending".equals(op))return payload(0,AIQueue.poll().toString().getBytes(StandardCharsets.UTF_8));
        String id=c.optString("id");if(!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))return payload(2,new byte[0]);
        if("ai_audio".equals(op)){byte[] audio=AIQueue.audio(id);return audio==null?payload(2,new byte[0]):payload(1,audio);}
        if("ai_status".equals(op))return payload(AIQueue.progress(id,c.optString("state"))?0:2,new byte[0]);
        if("ai_result_part".equals(op))return payload(AIQueue.resultPart(id,c.optString("answer"),c.optString("ok"),c.optInt("part",-1),c.optInt("total",-1))?0:2,new byte[0]);
        if("ai_result".equals(op))return payload(AIQueue.result(id,c.optString("answer"),c.optString("ok"))?0:2,new byte[0]);
        if("ack".equals(op))return payload(PhotoJournal.ack(this,id)?0:2,"{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
        if(!"get".equals(op))return payload(2,new byte[0]);
        JSONObject row=PhotoJournal.get(this,id);if(row==null)return payload(2,new byte[0]);
        int n=row.getInt("byteCount");if(n<4||n>32*1024*1024)return payload(2,new byte[0]);
        byte[] bytes=new byte[n];try(InputStream s=getContentResolver().openInputStream(Uri.parse(row.getString("uri")))){if(s==null)return payload(2,new byte[0]);new DataInputStream(s).readFully(bytes);}
        return payload(1,bytes);
    }
    /** One authenticated GATT session; notifications serialized with offset validation on phone. */
    private final class GattPipe {
        BluetoothDevice device,responseSubscribed;
        final Map<BluetoothDevice,Integer> mtu=new HashMap<>();
        byte[] challenge,rxKey,txKey,tx,deferred;
        ByteArrayOutputStream commandParts=new ByteArrayOutputStream();
        int generation=0,offset=0,lastChunk=0,pendingKind=0,retries=0,observedPayload=20,loggedProgress=0;
        long pendingSince=0;
        final Runnable notificationTimeout=new Runnable(){public void run(){
            if(pendingKind!=1){timerArmed=false;return;}
            long remaining=15000-(SystemClock.elapsedRealtime()-pendingSince);
            if(remaining<=0)abortTx();else ui.postDelayed(this,remaining);
        }};
        boolean timerArmed=false;
        void cancelNotificationTimer(){ui.removeCallbacks(notificationTimeout);timerArmed=false;}

        long seq=0;
        boolean busy=false,authenticatedSession=false,queuePending=false;

        void hello(BluetoothDevice peer,int requestId,int off){
            if(gatt==null||!running)return;
            if(off<0||off>20 || (device!=null&&!device.equals(peer))){
                gatt.sendResponse(peer,requestId,BluetoothGatt.GATT_FAILURE,off,null);return;
            }
            try{
                if(off==0){
                    if(Build.VERSION.SDK_INT>=26&&adapter!=null&&adapter.isLe2MPhySupported()){
                        try{gatt.setPreferredPhy(peer,BluetoothDevice.PHY_LE_2M_MASK,BluetoothDevice.PHY_LE_2M_MASK,BluetoothDevice.PHY_OPTION_NO_PREFERRED);android.util.Log.i("LeeOSBLE","GATT requested preferred 2M PHY");}catch(Exception ignored){}
                    }else{android.util.Log.i("LeeOSBLE","GATT 2M PHY unavailable");}
                    releaseAwake();cancelNotificationTimer();observedPayload=20;device=peer;generation++;busy=false;authenticatedSession=false;seq=0;tx=null;deferred=null;pendingKind=0;offset=0;queuePending=false;
                    challenge=new byte[16];commandParts.reset();random.nextBytes(challenge);rxKey=key("client",challenge);txKey=key("server",challenge);
                    android.util.Log.i("LeeOSBLE","GATT challenge issued");
                    state="GATT 已連線，等待加密驗證";
                }
                if(challenge==null){gatt.sendResponse(peer,requestId,BluetoothGatt.GATT_FAILURE,off,null);return;}
                ByteBuffer b=ByteBuffer.allocate(20);b.put(new byte[]{'L','B','0','2'}).put(challenge);
                byte[] hello=b.array();int size=Math.min(hello.length-off,mtu.getOrDefault(peer,23)-1);
                gatt.sendResponse(peer,requestId,BluetoothGatt.GATT_SUCCESS,off,Arrays.copyOfRange(hello,off,off+size));
            }catch(Exception e){gatt.sendResponse(peer,requestId,BluetoothGatt.GATT_FAILURE,off,null);}
        }

        boolean part(BluetoothDevice peer,byte[] packet){
            if(!running||device==null||!device.equals(peer)||!peer.equals(responseSubscribed)||packet.length<5||packet.length>250)return false;
            ByteBuffer input=ByteBuffer.wrap(packet);int off=input.getInt();if(off<0||off!=commandParts.size())return false;
            byte[] payload=new byte[input.remaining()];input.get(payload);
            if(commandParts.size()+payload.length>1028){commandParts.reset();return false;}
            commandParts.write(payload,0,payload.length);observedPayload=Math.max(observedPayload,Math.min(244,packet.length));
            byte[] frame=commandParts.toByteArray();
            if(frame.length<4)return true;
            int n=ByteBuffer.wrap(frame).getInt();if(n<28||n>1024||frame.length>n+4){commandParts.reset();return false;}
            if(frame.length<n+4)return true;
            commandParts.reset();android.util.Log.i("LeeOSBLE","GATT command complete");
            return submit(peer,Arrays.copyOfRange(frame,4,frame.length));
        }
        boolean submit(BluetoothDevice peer,byte[] bytes){
            if(!running||device==null||!device.equals(peer)||!peer.equals(responseSubscribed)||rxKey==null||bytes.length<28||bytes.length>1024)return false;
            if(busy){
                // iPhone may issue its next command after the last notification arrives, before Android's callback.
                if(tx!=null&&pendingKind==1&&offset+lastChunk>=tx.length&&deferred==null){deferred=bytes;return true;}
                return false;
            }
            busy=true;int g=generation;long requestSeq=seq;byte[] inKey=rxKey,outKey=txKey;
            gattWorker.execute(()->{
                try{
                    byte[] plain=open(inKey,requestSeq,bytes);
                    JSONObject request=new JSONObject(new String(plain,StandardCharsets.UTF_8));
                    byte[] result=command(request);
                    byte[] encrypted=seal(outKey,requestSeq,result);
                    byte[] frame=ByteBuffer.allocate(4+encrypted.length).putInt(encrypted.length).put(encrypted).array();
                    ui.post(()->{
                        if(g!=generation||!running||!peer.equals(device))return;
                        authenticatedSession=true;state="GATT 加密已驗證";String op=request.optString("op");android.util.Log.i("LeeOSBLE","GATT authenticated op="+(Arrays.asList("list","get","ack","ai_pending","ai_result","ai_status","ai_audio","ai_result_part").contains(op)?op:"other"));
                        tx=frame;offset=0;lastChunk=0;retries=0;loggedProgress=0;keepAwake();android.util.Log.i("LeeOSBLE","GATT tx begin bytes="+frame.length+" capacity="+Math.max(observedPayload,mtu.getOrDefault(device,23)-3));sendNext();
                    });
                }catch(Exception e){ui.post(()->{if(g==generation){busy=false;state="GATT 驗證或請求失敗";android.util.Log.i("LeeOSBLE","GATT request failed "+e.getClass().getSimpleName());}});}
            });
            return true;
        }

        void sendNext(){
            if(!running||device==null||gatt==null||tx==null||pendingKind!=0)return;
            if(offset>=tx.length){finishTx();return;}
            int capacity=Math.max(observedPayload,Math.max(20,mtu.getOrDefault(device,23)-3));
            lastChunk=Math.min(capacity-4,tx.length-offset);
            byte[] packet=ByteBuffer.allocate(4+lastChunk).putInt(offset).put(tx,offset,lastChunk).array();
            notifyResponse.setValue(packet);pendingKind=1;
            try{
                if(!gatt.notifyCharacteristicChanged(device,notifyResponse,false)){pendingKind=0;if(++retries<=4){ui.postDelayed(this::sendNext,75);return;}abortTx();}
                else {pendingSince=SystemClock.elapsedRealtime();if(!timerArmed){timerArmed=true;ui.postDelayed(notificationTimeout,15000);}}
            }catch(Exception e){pendingKind=0;abortTx();}
        }
        void sent(BluetoothDevice peer,int status){
            if(device==null||!device.equals(peer))return;
            int kind=pendingKind;pendingKind=0;
            if(kind==1){if(tx==null||status!=BluetoothGatt.GATT_SUCCESS){abortTx();return;}offset+=lastChunk;retries=0;if(offset-loggedProgress>=65536){loggedProgress=offset;state="GATT 已傳 "+(100L*offset/tx.length)+"%";android.util.Log.i("LeeOSBLE","GATT tx progress "+offset+"/"+tx.length);}if(offset>=tx.length)finishTx();else sendNext();}
            else if(kind==2 && tx!=null)sendNext();
        }
        void finishTx(){
            cancelNotificationTimer();releaseAwake();android.util.Log.i("LeeOSBLE","GATT tx complete bytes="+(tx==null?0:tx.length));seq++;tx=null;offset=0;busy=false;pendingKind=0;
            byte[] d=deferred;deferred=null;
            if(d!=null){submit(device,d);return;}
            if(queuePending)notifyQueueIfIdle();
        }
        void abortTx(){cancelNotificationTimer();releaseAwake();tx=null;deferred=null;busy=false;pendingKind=0;state="GATT 傳輸中斷，原始照片保留";android.util.Log.i("LeeOSBLE","GATT notification failed");}
        void notifyQueueIfIdle(){
            if(!running||!authenticatedSession||device==null||!device.equals(subscriber)||notifyQueue==null||gatt==null)return;
            if(busy||pendingKind!=0){queuePending=true;return;}queuePending=false;
            try{notifyQueue.setValue(new byte[]{1});pendingKind=2;if(!gatt.notifyCharacteristicChanged(device,notifyQueue,false))pendingKind=0;}catch(Exception e){pendingKind=0;}
        }
        void disconnect(BluetoothDevice peer){
            mtu.remove(peer);
            if(peer.equals(responseSubscribed))responseSubscribed=null;
            if(peer.equals(device)){cancelNotificationTimer();releaseAwake();generation++;device=null;challenge=null;rxKey=null;txKey=null;tx=null;deferred=null;commandParts.reset();busy=false;authenticatedSession=false;pendingKind=0;seq=0;state="GATT 斷線，等待重新連線";}
        }
    }
    @Override public void onDestroy(){
        pipe.cancelNotificationTimer();releaseAwake();running=false;activeCode=null;authenticated=null;subscriber=null;if(instance==this)instance=null;watchdog.shutdownNow();gattWorker.shutdownNow();
        try{if(peer!=null)peer.close();}catch(Exception ignored){}
        try{if(server!=null)server.close();}catch(Exception ignored){}
        try{if(advertiser!=null)advertiser.stopAdvertising(advertising);}catch(Exception ignored){}
        try{if(gatt!=null)gatt.close();}catch(Exception ignored){}
        if(!state.contains("失敗")&&!state.contains("無法"))state="BLE 同步已停止";stopForeground(true);super.onDestroy();
    }
}
