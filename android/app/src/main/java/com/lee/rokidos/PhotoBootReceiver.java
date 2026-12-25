package com.lee.rokidos;
import android.content.*;
/** Restore only a previously owner-enabled local photo service after an actual LeeOS boot. */
public final class PhotoBootReceiver extends BroadcastReceiver{
 @Override public void onReceive(Context c,Intent i){
  if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) PhotoMacPushService.startIfEnabled(c);
  if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())&&BlePhotoService.desired(c)){
   try{c.startForegroundService(new Intent(c,BlePhotoService.class));}catch(RuntimeException ignored){}
  }
 }
}
