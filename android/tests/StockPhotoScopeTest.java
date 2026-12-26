package com.lee.rokidos;
public class StockPhotoScopeTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] v)throws Exception{
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Taipei"));
        String p="com.vendor.camera",f="DCIM/Camera/",n="img-20260101-220732-56-P0-0.jpg";
        long t=new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").parse("20260101-220733").getTime()/1000;
        check(!StockPhotoScope.configured());
        long vt=new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").parse("20260101-223119").getTime()/1000;
        String vn="vid-20260101-223112-3c.mp4";
        check(StockPhotoScope.videoEligible(null,"Movies/Camera/",108,107,false,false,"video/mp4",vn,vt,4449));
        check(!StockPhotoScope.videoEligible(null,"Movies/Camera/",108,108,false,false,"video/mp4",vn,vt,4449));
        check(!StockPhotoScope.videoEligible("com.other.app","Movies/Camera/",108,107,false,false,"video/mp4",vn,vt,4449));
        check(!StockPhotoScope.videoEligible(null,"Movies/Downloads/",108,107,false,false,"video/mp4",vn,vt,4449));
        check(!StockPhotoScope.videoEligible(null,"Movies/Camera/",108,107,true,false,"video/mp4",vn,vt,4449));
        check(!StockPhotoScope.videoEligible(null,"Movies/Camera/",108,107,false,false,"video/mp4",vn,vt+3600,4449));

        long t3=new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").parse("20260101-222043").getTime()/1000;
        check(StockPhotoScope.eligible(null,f,p,f,105,102,false,false,"image/jpeg","img-20260101-222043-a8-N0-9.jpg",t3));
        check(StockPhotoScope.eligible(null,f,p,f,105,102,false,false,"image/jpeg","img-20260101-222043-a8-N12-180.jpg",t3));
        check(!StockPhotoScope.eligible(null,f,p,f,105,102,false,false,"image/jpeg","img-20260101-222043-a8-X0-9.jpg",t3));

        long t2=new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").parse("20260101-221341").getTime()/1000;
        check(StockPhotoScope.eligible(null,f,p,f,104,102,false,false,"image/jpeg","img-20260101-221341-7f-P6-3.jpg",t2));
        check(StockPhotoScope.eligible(null,f,p,f,104,102,false,false,"image/jpeg","img-20260101-221341-7F-P6-3.jpg",t2));
        check(!StockPhotoScope.eligible(null,f,p,f,104,102,false,false,"image/jpeg","img-20260101-221341-zz-P6-3.jpg",t2));

        check(StockPhotoScope.eligible(p,f,p,f,11,10,false,false,"image/jpeg",n,t));
        check(StockPhotoScope.eligible(null,f,p,f,11,10,false,false,"image/jpeg",n,t));
        check(!StockPhotoScope.eligible(p,f,p,f,10,10,false,false,"image/jpeg",n,t));
        check(!StockPhotoScope.eligible("com.other.app",f,p,f,11,10,false,false,"image/jpeg",n,t));
        check(!StockPhotoScope.eligible(null,"DCIM/LeeOS/",p,f,11,10,false,false,"image/jpeg",n,t));
        check(!StockPhotoScope.eligible(null,f,p,f,11,10,true,false,"image/jpeg",n,t));
        check(!StockPhotoScope.eligible(null,f,p,f,11,10,false,true,"image/jpeg",n,t));
        check(!StockPhotoScope.eligible(null,f,p,f,11,10,false,false,"image/png",n,t));
        check(!StockPhotoScope.eligible(null,f,p,f,11,10,false,false,"image/jpeg","IMG_123.jpg",t));
        check(!StockPhotoScope.eligible(null,f,p,f,11,10,false,false,"image/jpeg",n,t+301));
        check(!StockPhotoScope.eligible(null,f,p,f,11,10,false,false,"image/jpeg","img-20261325-220732-56-P0-0.jpg",t));
        check(!StockPhotoScope.validSource(p,"DCIM/Screenshots/"));
        check(StockPhotoScope.id("v1",p,f,11,1).equals(StockPhotoScope.id("v1",p,f,11,1)));
        check(!StockPhotoScope.id("v1",p,f,11,1).equals(StockPhotoScope.id("v2",p,f,11,1)));
        System.out.println("StockPhotoScope: PASS (observed OEM name, null owner, date, path, baseline and exclusions)");
    }
}
