package com.lee.rokidos;
public final class MaxNoticePagerTest{
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 public static void main(String[] args){
  MaxNoticePager p=new MaxNoticePager();
  p.set("甲\n乙\n丙\n丁\n戊\n己",new int[]{2,4,6,8,10,11});
  check(p.size()==2&&p.current().equals("甲\n乙\n丙\n丁"),"first four lines, no fifth blank");
  check(!p.move(-1)&&p.move(1)&&p.current().equals("戊\n己"),"next and lower bound");
  check(!p.move(1)&&p.move(-1),"back and upper bound");
  p.set("甲乙丙丁戊己庚辛壬",new int[]{2,4,6,8,9});
  check(p.current().equals("甲乙丙丁戊己庚辛")&&p.move(1)&&p.current().equals("壬"),"soft wrap keeps all chars");
  p.set("短訊",new int[]{2});check(p.size()==1&&p.current().equals("短訊")&&!p.move(1),"new message resets page");
  p.clear();check(p.size()==0&&p.current().isEmpty(),"dismiss clears content");
  p.set("甲\r\n乙\r\n丙\r\n丁\r\n戊",new int[]{3,6,9,12,13});check(p.current().equals("甲\r\n乙\r\n丙\r\n丁")&&p.move(1)&&p.current().equals("戊"),"CRLF boundary");
  System.out.println("PASS: 4-line pages, directional bounds, reset/dismiss, soft wraps and CRLF");
 }
}
