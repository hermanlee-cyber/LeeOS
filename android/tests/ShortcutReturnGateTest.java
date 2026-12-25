package com.lee.rokidos;
public class ShortcutReturnGateTest {
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){
  ShortcutReturnGate g=new ShortcutReturnGate();
  check(g.begin(0)<0);g.lost(10);long t=g.begin(100);check(t>=0);check(g.begin(101)<0);check(g.finish(t,150));check(!g.finish(t,151));
  g.lost(200);long t2=g.begin(300);g.lost(301);check(!g.finish(t2,302));long t3=g.begin(305);g.cancel();check(!g.finish(t3,306));
  g.lost(400);check(g.begin(20401)<0);g.lost(21000);long t4=g.begin(22000);check(!g.finish(t4,26001));
  System.out.println("ShortcutReturnGate: PASS");
 }
}
