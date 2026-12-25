package com.lee.rokidos;
public class MaxHudLifecycleTest {
 static void eq(boolean actual,boolean expected){if(actual!=expected)throw new AssertionError(actual+" != "+expected);}
 static MaxHudLifecycle armed(){MaxHudLifecycle l=new MaxHudLifecycle();l.resumed();l.windowFocus(true);eq(l.arm(1000,30000,true),true);return l;}
 public static void main(String[] args){
  MaxHudLifecycle l=armed();l.paused(true,2000);eq(l.mayWake(false,false,2050),false);l.screenOff(false,2090);l.stopped(false);eq(l.mayWake(false,false,2100),true);
  l=armed();l.screenOff(false,2000);eq(l.mayWake(false,false,2001),false);l.paused(false,2090);l.stopped(false);eq(l.mayWake(false,false,2100),true);
  l=armed();l.paused(false,2000);l.screenOff(false,2050);eq(l.mayWake(false,false,2100),true);
  l=armed();l.paused(true,2000);l.userLeft();l.screenOff(false,2050);eq(l.mayWake(false,false,2100),false);
  l=armed();l.paused(true,2000);l.stopped(true);l.screenOff(false,2050);eq(l.mayWake(false,false,2100),false);
  l=armed();l.paused(true,2000);l.screenOff(false,2501);eq(l.mayWake(false,false,2600),false);
  l=armed();l.screenOff(false,2000);l.userLeft();l.paused(false,2050);eq(l.mayWake(false,false,2100),false);
  l=armed();l.paused(true,2000);l.screenOff(false,2050);eq(l.mayWake(false,true,2100),false);eq(l.mayWake(true,false,2100),false);eq(l.mayWake(false,false,30000),false);
  l=new MaxHudLifecycle();l.resumed();l.windowFocus(false);eq(l.arm(1000,30000,true),false);
  l.resumed();l.windowFocus(true);l.paused(false,2000);l.screenOff(false,2050);eq(l.mayWake(false,false,2100),false);
  l=armed();l.paused(true,2000);l.screenOff(false,2050);l.cancel();eq(l.mayWake(false,false,2100),false);
  l=armed();l.paused(true,2000);l.screenOff(true,2050);eq(l.mayWake(false,false,2100),false);
  l=armed();l.windowFocus(false);l.paused(false,2000);l.screenOff(false,2010);eq(l.mayWake(false,false,2050),false);
  System.out.println("PASS: pause-before-screen-off, screen-off-before-pause, cancel/exit/other-app/interactive stop/timeout/busy/no opt-in denied");
 }
}
