package com.lee.rokidos;
public final class SpeechEndDetectorTest {
 public static void main(String[] args) {
  SpeechEndDetector s=new SpeechEndDetector(); s.start(0);
  assert s.sample(100,200)==0; assert s.sample(500,1300)==0;
  assert s.sample(600,1500)==0; assert s.sample(700,1200)==0;
  assert s.sample(1699,200)==0; assert s.sample(1700,200)==1;
  s.start(0); assert s.sample(4499,150)==0; assert s.sample(4500,150)==2;
  s.start(0); assert s.sample(6000,-1)==0;
  s.start(0); assert s.sample(6000,0)==0;
  System.out.println("SpeechEndDetector tests passed");
 }
}
