package com.lee.rokidos;
import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.Icon;
import java.util.Collections;
/** Register only a public Android shortcut; never calls a private or signature-only vendor action. */
final class StockShortcut {
    static final String ACTION="com.lee.rokidos.OPEN_MAX";
    static boolean isOpen(Intent i){return i!=null&&ACTION.equals(i.getAction());}
    static void publish(Context c){
        try{
            ShortcutManager m=c.getSystemService(ShortcutManager.class);
            if(m==null)return;
            Intent intent=new Intent(ACTION).setClass(c,HomeActivity.class);
            ShortcutInfo info=new ShortcutInfo.Builder(c,"leeos_max").setShortLabel("MAX助理")
                .setLongLabel("MAX 個人 AI 助理").setIcon(Icon.createWithResource(c,android.R.drawable.ic_btn_speak_now))
                .setIntent(intent).build();
            m.addDynamicShortcuts(Collections.singletonList(info));
        }catch(RuntimeException ignored){}
    }
}
