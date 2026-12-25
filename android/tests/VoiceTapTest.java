package com.lee.rokidos;
public class VoiceTapTest {
 public static void main(String[] args){
   assert VoiceTap.finish(true,100,180);
   assert VoiceTap.finish(true,100,100);
   assert !VoiceTap.finish(true,-1,180);
   assert !VoiceTap.finish(true,100,750);
   assert !VoiceTap.finish(false,100,180);
   assert !VoiceTap.finish(true,180,100);
   System.out.println("Immediate new tap, release-only and long hold tests passed");
 }
}
