package com.lee.rokidos;
final class AncsEventTest {
  public static void main(String[] args){
   AncsEvent.Session s=new AncsEvent.Session();
   byte[] b={0,0,4,2,1,2,3,4}; AncsEvent e=AncsEvent.parse(b);
   assert e!=null&&e.category==4&&e.count==2&&e.uid==0x04030201L;
   assert s.shouldShow(e); assert !s.shouldShow(e);
   b[0]=2;assert !s.shouldShow(AncsEvent.parse(b));b[0]=0;assert s.shouldShow(AncsEvent.parse(b));
   b[4]=2;b[1]=4;assert !s.shouldShow(AncsEvent.parse(b));b[1]=1;assert !s.shouldShow(AncsEvent.parse(b));
   b[1]=0;b[0]=1;assert !s.shouldShow(AncsEvent.parse(b));b[0]=3;assert AncsEvent.parse(b)==null;
   assert AncsEvent.parse(new byte[7])==null;assert AncsEvent.parse(null)==null;
   s.clear();assert s.shouldShow(e);
   System.out.println("ANCS event parser/dedupe/clear/silent/preexisting: PASS");
  }
}
