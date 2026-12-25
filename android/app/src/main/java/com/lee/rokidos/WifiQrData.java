package com.lee.rokidos;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Strict Wi-Fi QR parser: no URLs, commands, logging, or password display. */
final class WifiQrData {
    final String ssid,security,password; final boolean hidden;
    WifiQrData(String s,String t,String p,boolean h){ssid=s;security=t;password=p;hidden=h;}
    static WifiQrData parse(String raw){
        if(raw==null||!raw.startsWith("WIFI:")||raw.length()>1024||!raw.endsWith(";;"))throw new IllegalArgumentException("非 Wi-Fi QR Code");
        Map<String,String> f=new HashMap<>();StringBuilder b=new StringBuilder();boolean esc=false;String key=null;
        for(int i=5;i<raw.length();i++){
            char c=raw.charAt(i);
            if(c<' '||c==127)throw new IllegalArgumentException("QR Code 含無效字元");
            if(esc){b.append(c);esc=false;continue;}
            if(c=='\\'){esc=true;continue;}
            if(c==':'&&key==null){key=b.toString();b.setLength(0);continue;}
            if(c==';'){
                if(key!=null){if(!key.matches("S|T|P|H")||f.put(key,b.toString())!=null)throw new IllegalArgumentException("QR Code 欄位不支援");key=null;}
                else if(b.length()!=0||i!=raw.length()-1)throw new IllegalArgumentException("QR Code 格式錯誤");
                b.setLength(0);continue;
            }
            b.append(c);
        }
        if(esc||key!=null||b.length()!=0)throw new IllegalArgumentException("QR Code 格式錯誤");
        String s=f.get("S"),t=f.getOrDefault("T","nopass"),p=f.getOrDefault("P",""),h=f.getOrDefault("H","false");
        if(s==null||s.isEmpty()||s.getBytes(StandardCharsets.UTF_8).length>32)throw new IllegalArgumentException("Wi-Fi 名稱不正確");
        if(!h.equalsIgnoreCase("true")&&!h.equalsIgnoreCase("false"))throw new IllegalArgumentException("隱藏網路設定錯誤");
        if(t.equalsIgnoreCase("nopass")){if(!p.isEmpty())throw new IllegalArgumentException("開放網路含密碼");t="OPEN";}
        else if(t.equalsIgnoreCase("WPA")||t.equalsIgnoreCase("WPA2")||t.equalsIgnoreCase("WPA/WPA2")){t="WPA2";if(!(p.matches("[0-9a-fA-F]{64}")||p.length()>=8&&p.length()<=63))throw new IllegalArgumentException("WPA 密碼格式錯誤");}
        else if(t.equalsIgnoreCase("SAE")||t.equalsIgnoreCase("WPA3")){t="WPA3";if(p.isEmpty()||p.length()>63)throw new IllegalArgumentException("WPA3 密碼格式錯誤");}
        else throw new IllegalArgumentException("不支援的 Wi-Fi 安全類型");
        return new WifiQrData(s,t,p,h.equalsIgnoreCase("true"));
    }
    static String quoted(String v){return "\""+v.replace("\\","\\\\").replace("\"","\\\"")+"\"";}
}
