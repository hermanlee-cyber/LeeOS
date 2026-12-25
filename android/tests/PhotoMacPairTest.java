package com.lee.rokidos;
public class PhotoMacPairTest{
  static void bad(String s){try{PhotoMacPair.parse(s);throw new AssertionError("accepted invalid");}catch(IllegalArgumentException expected){}}
  public static void main(String[] args){
    String pin=new String(new char[64]).replace('\0','a');
    String token=new String(new char[64]).replace('\0','b');
    String base="LEEOSPHOTO1:192.0.2.10:9444:"+pin+":"+token+":";
    PhotoMacPair p=PhotoMacPair.parse(base+"mock");assert p.mock&&p.pin.equals(pin)&&p.token.equals(token);
    assert !PhotoMacPair.parse(base+"real").mock;
    bad(base+"other");bad(base.replace("192.0.2.10","8.8.8.8")+"real");bad(base.replace("9444","8766")+"real");
    bad(base.replace(token,token.substring(1))+"real");bad("WIFI:T:WPA;S:x;P:x;;");bad(base+"real:extra");
    System.out.println("PASS: independent photo token, fixed private Mac, mode separation, malformed QR rejection");
  }
}
