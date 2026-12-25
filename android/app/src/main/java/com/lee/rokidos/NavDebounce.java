package com.lee.rokidos;
/** Deduplicate repeated down events and clustered same-direction gesture events. */
final class NavDebounce {
    private int lastDirection=0;
    private long lastAccepted=-1;
    boolean accept(int direction,long time,int repeats) {
        if(repeats>0) return false;
        if(direction==lastDirection && lastAccepted>=0 && time>=lastAccepted && time-lastAccepted<300) return false;
        lastDirection=direction; lastAccepted=time; return true;
    }
}
