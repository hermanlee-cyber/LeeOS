package com.lee.rokidos;
public final class MaxFollowTest {
 public static void main(String[] args){
  MaxFollow f=new MaxFollow(); f.begin("one",100);assert !f.due(2099);assert f.due(2100);assert !f.due(3000);
  String msg="__LEE_DOT_CAPTION__:0123456789abcdef:[MAX:one]第二則:回覆";
  assert "第二則:回覆".equals(f.receive("one",msg,2200));assert f.receive("one",msg,2300)==null;
  f.begin("two",3000);assert f.receive("one",msg,3100)==null;assert f.receive("two",msg,3200)==null;
  assert !f.due(603000);f.stop();assert !f.live(0);System.out.println("Max follow: delay, in-flight, match, duplicate, cross-request, expiry, stop OK");
 }
}
