package com.lee.rokidos;
final class KeepAlivePolicyTest {
    public static void main(String[] args){
        long s=1000;assert KeepAlivePolicy.shouldProbe(s,s);assert KeepAlivePolicy.untilNext(s,s)==30000;
        assert !KeepAlivePolicy.shouldProbe(s-1,s);assert KeepAlivePolicy.untilNext(s+899999,s)==1;
        assert !KeepAlivePolicy.shouldProbe(s+900000,s);assert KeepAlivePolicy.untilNext(s+900000,s)==0;
        System.out.println("KeepAlivePolicy start/30s/stop/expiry OK");
    }
}
