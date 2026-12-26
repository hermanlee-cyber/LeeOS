package com.lee.rokidos;
import android.content.*;
/** Only resume already enabled services after a normal unlocked boot. No recording or permissions on boot. */
public final class StockBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i){
        if(i==null||!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()))return;
        MaxHudService.start(c);
        StockPhotoSyncService.startIfEnabled(c);
    }
}
