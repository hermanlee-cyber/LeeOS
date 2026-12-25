package com.lee.rokidos;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import java.util.UUID;

/** Explicitly selected bonded phone only. No notification text, network transport, or background capture. */
public final class AncsService extends Service {
    private static final UUID ANCS=UUID.fromString("7905f431-b5ce-4e99-a40f-4b1e122d00d0");
    private static final UUID NS=UUID.fromString("9fbf120d-6301-42d9-8c58-25e699a21dbd");
    private static final UUID CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final int ID=61;
    private static String state="iPhone 通知未啟動", notice="";
    private static long expires;private static Runnable listener;
    static String status(){return state;}
    static String freshNotice(long now){return now<expires?notice:"";}
    static long remaining(long now){return Math.max(0,expires-now);}
    static void listen(Runnable r){listener=r;}
    static void unlisten(Runnable r){if(listener==r)listener=null;}
    static boolean allowed(Context c){return Build.VERSION.SDK_INT>=31&&c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED&&c.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)==PackageManager.PERMISSION_GRANTED;}
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AncsEvent.Session events=new AncsEvent.Session();
    private BluetoothAdapter adapter;private BluetoothDevice phone;private BluetoothGatt client;private BluetoothLeAdvertiser advertiser;
    private boolean running,subscribed;private int count,run;
    private final AdvertiseCallback ad=new AdvertiseCallback(){};
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||"stop".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        String addr=i.getStringExtra("device");if(!allowed(this)||addr==null||!BluetoothAdapter.checkBluetoothAddress(addr)){stopSelf();return START_NOT_STICKY;}
        try{
            BluetoothManager bm=getSystemService(BluetoothManager.class);adapter=bm==null?null:bm.getAdapter();
            BluetoothDevice d=adapter==null?null:adapter.getRemoteDevice(addr);
            if(d==null||d.getBondState()!=BluetoothDevice.BOND_BONDED){stopSelf();return START_NOT_STICKY;}
            if(running&&d.equals(phone))return START_NOT_STICKY;
            main.removeCallbacksAndMessages(null);disconnect();
            phone=d;running=true;count=0;notice="";expires=0;
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("leeos_ancs","LeeOS iPhone 通知",NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,ID,new Intent(this,AncsService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            startForeground(ID,new Notification.Builder(this,"leeos_ancs").setContentTitle("LeeOS iPhone 通知接收").setContentText("已啟用 · 僅接收新通知類別").setSmallIcon(android.R.drawable.stat_notify_chat).setOngoing(true).addAction(new Notification.Action.Builder(null,"停止",stop).build()).build());
            connect();
        }catch(RuntimeException e){stopSelf();}
        return START_NOT_STICKY;
    }
    private void connect(){
        if(!running)return;
        if(!allowed(this)||phone==null||phone.getBondState()!=BluetoothDevice.BOND_BONDED){stopSelf();return;}
        if(adapter==null||!adapter.isEnabled()){retry();return;}
        disconnect();int attempt=++run;state="正在連線 iPhone";
        try{
            advertiser=adapter.getBluetoothLeAdvertiser();
            if(advertiser!=null)advertiser.startAdvertising(new AdvertiseSettings.Builder().setConnectable(true).setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER).build(),new AdvertiseData.Builder().addServiceSolicitationUuid(new ParcelUuid(ANCS)).build(),ad);
            client=phone.connectGatt(this,false,callback,BluetoothDevice.TRANSPORT_LE);
            if(client==null){retry();return;}
        }catch(RuntimeException e){retry();return;}
        main.postDelayed(()->{if(running&&run==attempt&&!subscribed)retry();},30000);
    }
    private void retry(){disconnect();state="等待 iPhone 重新連線／通知授權";int ticket=++run;main.postDelayed(()->{if(running&&run==ticket)connect();},15000);}
    private boolean current(BluetoothGatt g){return running&&g==client&&phone!=null&&phone.equals(g.getDevice());}
    private void stopAd(){if(advertiser!=null)try{advertiser.stopAdvertising(ad);}catch(RuntimeException ignored){}advertiser=null;}
    private void disconnect(){subscribed=false;events.clear();BluetoothGatt g=client;client=null;if(g!=null)try{g.disconnect();g.close();}catch(RuntimeException ignored){}stopAd();}
    private void discover(BluetoothGatt g){if(current(g))try{subscribed=false;events.clear();if(!g.discoverServices())retry();}catch(RuntimeException e){retry();}}
    private final BluetoothGattCallback callback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int result,int state){main.post(()->{if(!current(g))return;if(result==BluetoothGatt.GATT_SUCCESS&&state==BluetoothProfile.STATE_CONNECTED)discover(g);else retry();});}
        @Override public void onServiceChanged(BluetoothGatt g){main.post(()->discover(g));}
        @Override public void onServicesDiscovered(BluetoothGatt g,int result){main.post(()->{
            if(!current(g))return;
            try{BluetoothGattService service=result==BluetoothGatt.GATT_SUCCESS?g.getService(ANCS):null;if(service==null){state="請在 iPhone 允許分享系統通知";return;}
                BluetoothGattCharacteristic n=service.getCharacteristic(NS);BluetoothGattDescriptor d=n==null?null:n.getDescriptor(CCCD);
                if(d==null||!g.setCharacteristicNotification(n,true)){retry();return;}
                d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);if(!g.writeDescriptor(d))retry();
            }catch(RuntimeException e){retry();}
        });}
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int code){main.post(()->{
            if(!current(g)||!NS.equals(d.getCharacteristic().getUuid()))return;
            if(code==BluetoothGatt.GATT_SUCCESS){subscribed=true;state="通知已訂閱 · 收到 "+count+" 次";stopAd();}else retry();
        });}
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){
            if(!NS.equals(c.getUuid()))return;byte[] raw=c.getValue();byte[] copy=raw==null?null:raw.clone();
            main.post(()->{if(!current(g)||!subscribed)return;AncsEvent event=AncsEvent.parse(copy);if(!events.shouldShow(event))return;
                count++;state="通知已訂閱 · 收到 "+count+" 次";notice="iPhone · "+event.label()+"（"+event.count+"）";expires=SystemClock.elapsedRealtime()+8000;
                android.util.Log.i("LeeOSANCS","new event received count="+count);
                if(listener!=null)listener.run();
            });
        }
    };
    @Override public void onDestroy(){running=false;run++;main.removeCallbacksAndMessages(null);disconnect();state="iPhone 通知未啟動";notice="";expires=0;if(listener!=null)listener.run();stopForeground(true);super.onDestroy();}
}
