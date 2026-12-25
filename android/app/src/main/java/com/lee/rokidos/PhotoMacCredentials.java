package com.lee.rokidos;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.*;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
final class PhotoMacCredentials {
    private static final String PREF="leeos_photo_mac_v1",KEY="LeeOSPhotoMac-v1";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,0);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false)&&prefs(c).contains("sealed")&&prefs(c).contains("iv");}
    static void stop(Context c){prefs(c).edit().putBoolean("enabled",false).commit();}
    static void enable(Context c)throws IOException {if(!prefs(c).contains("sealed")||!prefs(c).edit().putBoolean("enabled",true).commit())throw new IOException("pair first");}
    static void forget(Context c){prefs(c).edit().clear().commit();}
    private static SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        java.security.Key k=ks.getKey(KEY,null);if(k instanceof SecretKey)return (SecretKey)k;
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return g.generateKey();
    }
    static void save(Context c,PhotoMacPair p)throws Exception{
        Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.ENCRYPT_MODE,key());
        String sealed=Base64.encodeToString(x.doFinal((p.pin+":"+p.token+":"+(p.mock?"mock":"real")).getBytes(StandardCharsets.US_ASCII)),Base64.NO_WRAP);
        if(!prefs(c).edit().putString("sealed",sealed).putString("iv",Base64.encodeToString(x.getIV(),Base64.NO_WRAP)).putBoolean("enabled",false).commit())throw new IOException("pairing");
    }
    static PhotoMacPair read(Context c)throws Exception{
        SharedPreferences p=prefs(c);
        Cipher x=Cipher.getInstance("AES/GCM/NoPadding");
        x.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),Base64.NO_WRAP)));
        String raw=new String(x.doFinal(Base64.decode(p.getString("sealed",""),Base64.NO_WRAP)),StandardCharsets.US_ASCII);
        return PhotoMacPair.parse("LEEOSPHOTO1:"+PhotoMacPair.HOST+":"+PhotoMacPair.PORT+":"+raw);
    }
    static boolean paired(Context c){return prefs(c).contains("sealed");}
}
