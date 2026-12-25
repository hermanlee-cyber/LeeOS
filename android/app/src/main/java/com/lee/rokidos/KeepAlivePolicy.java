package com.lee.rokidos;
final class KeepAlivePolicy {
    static final long INTERVAL=30000L, DURATION=15*60*1000L;
    static boolean shouldProbe(long now,long start){return now>=start&&now-start<DURATION;}
    static long untilNext(long now,long start){return shouldProbe(now,start)?Math.min(INTERVAL,DURATION-(now-start)):0;}
}
