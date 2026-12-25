package com.lee.rokidos;
public class WifiQrDataTest {
 static void check(boolean v){if(!v)throw new AssertionError();}
 static void bad(String v){try{WifiQrData.parse(v);throw new AssertionError("accepted invalid QR");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args){
  WifiQrData q=WifiQrData.parse("WIFI:T:WPA;S:Test\\;Cafe;P:fake\\\\pass12;H:true;;");check(q.ssid.equals("Test;Cafe")&&q.password.equals("fake\\pass12")&&q.hidden&&q.security.equals("WPA2"));
  check(WifiQrData.parse("WIFI:T:nopass;S:測試網路;;").security.equals("OPEN"));
  check(WifiQrData.parse("WIFI:T:SAE;S:Test;P:fakepass123;;").security.equals("WPA3"));
  check(WifiQrData.quoted("a\\b\"c").equals("\"a\\\\b\\\"c\""));
  bad("https://example.com");bad("WIFI:T:WPA;S:Test;P:short;;");bad("WIFI:T:WPA2-EAP;S:test;;");bad("WIFI:T:nopass;S:a;S:b;;");bad("WIFI:T:nopass;S:a;P:secret;;");bad("WIFI:T:nopass;S:a;X:ignored;;");bad("WIFI:T:nopass;S:a;");bad("WIFI:T:nopass;S:a\n;;");
  System.out.println("Wi-Fi QR parser: PASS");
 }
}
