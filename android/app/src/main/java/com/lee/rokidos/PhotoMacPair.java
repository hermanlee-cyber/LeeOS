package com.lee.rokidos;
import java.nio.charset.StandardCharsets;

/** Strict owner-scanned pairing with an independently scoped photo secret. */
final class PhotoMacPair {
    static final String HOST="192.0.2.10";static final int PORT=9444;
    final String pin,token;final boolean mock;
    PhotoMacPair(String pin,String token,boolean mock){this.pin=pin;this.token=token;this.mock=mock;}
    static PhotoMacPair parse(String data){
        if(data==null||data.length()>220)throw new IllegalArgumentException("不是 LeeOS 照片配對碼");
        String[] p=data.split(":",-1);
        if(p.length!=6||!"LEEOSPHOTO1".equals(p[0])||!HOST.equals(p[1])||!"9444".equals(p[2])||!p[3].matches("[0-9a-f]{64}")||!p[4].matches("[0-9a-f]{64}")||!("mock".equals(p[5])||"real".equals(p[5])))
            throw new IllegalArgumentException("不是指定 Mac 的照片配對碼");
        return new PhotoMacPair(p[3],p[4],"mock".equals(p[5]));
    }
}
