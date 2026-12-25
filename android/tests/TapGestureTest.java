package com.lee.rokidos;
public final class TapGestureTest{
 static void check(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[] args){
  TapGesture t=new TapGesture();check(t.center(1000)==1);check(!t.single(1200));check(t.single(1330));
  check(t.center(2000)==1);check(t.center(2140)==2);check(!t.single(2400));check(!t.back(2200));
  check(t.center(3000)==1);check(t.back(3120));check(!t.single(3400));
  check(t.center(4000)==1);t.cancel();check(!t.single(4500));
  check(t.back(5000));check(!t.back(5001));check(t.back(5400));System.out.println("gesture tests passed");
 }
}
