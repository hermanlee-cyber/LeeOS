package com.lee.rokidos;
public class StockPhotoScopeTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] v){
        String p="com.rokid.camera",f="DCIM/Rokid/";
        check(!StockPhotoScope.configured());
        check(StockPhotoScope.eligible(p,f,p,f,11,10,false,false,"image/jpeg"));
        check(!StockPhotoScope.eligible(p,f,p,f,10,10,false,false,"image/jpeg"));
        check(!StockPhotoScope.eligible("com.other.app",f,p,f,11,10,false,false,"image/jpeg"));
        check(!StockPhotoScope.eligible(p,"DCIM/LeeOS/",p,f,11,10,false,false,"image/jpeg"));
        check(!StockPhotoScope.eligible(p,f,p,f,11,10,true,false,"image/jpeg"));
        check(!StockPhotoScope.eligible(p,f,p,f,11,10,false,true,"image/jpeg"));
        check(!StockPhotoScope.eligible(p,f,p,f,11,10,false,false,"image/png"));
        check(!StockPhotoScope.validSource(p,"DCIM/Screenshots/"));
        check(StockPhotoScope.id("v1",p,f,11,1).equals(StockPhotoScope.id("v1",p,f,11,1)));
        check(!StockPhotoScope.id("v1",p,f,11,1).equals(StockPhotoScope.id("v2",p,f,11,1)));
        System.out.println("StockPhotoScope: PASS");
    }
}
