package com.lee.rokidos;
public final class StockNoticePolicyTest {
    public static void main(String[] args){
        for(int mask=0;mask<32;mask++){
          boolean allowed=StockNoticePolicy.mayPost((mask&1)!=0,(mask&2)!=0,(mask&4)!=0,(mask&8)!=0,(mask&16)!=0);
          if(allowed!=(mask==31))throw new AssertionError(mask);
        }
        System.out.println("32 notice gate combinations passed");
    }
}
