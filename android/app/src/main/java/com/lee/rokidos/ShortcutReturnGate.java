package com.lee.rokidos;

/** Only a short foreground return window; no background app launch. */
final class ShortcutReturnGate {
    private long lostAt=-1,generation,deadline=-1;
    synchronized void lost(long now){lostAt=now;generation++;}
    synchronized void cancel(){lostAt=-1;deadline=-1;generation++;}
    synchronized long begin(long now){
        if(lostAt<0||now<lostAt||now-lostAt>20000){lostAt=-1;return -1;}
        lostAt=-1;deadline=now+4000;return ++generation;
    }
    private long finished=-1;
    synchronized boolean finish(long ticket,long now){
        if(ticket!=generation||finished==ticket||now>deadline)return false;
        finished=ticket;return true;
    }
}
