package com.lee.rokidos;
/** Resolve two center taps or device-native BACK without duplicate activation. */
final class TapGesture {
    static final long WINDOW=320;
    private long pending=-1, lastBack=-10000;
    // 0 ignored; 1 schedule single; 2 perform double
    int center(long now) {
        if(now-lastBack<WINDOW) return 0;
        if(pending>=0 && now-pending<=WINDOW) {pending=-1;lastBack=now;return 2;}
        pending=now;return 1;
    }
    boolean single(long now) {
        if(pending<0 || now-pending<WINDOW)return false;
        pending=-1;return true;
    }
    boolean back(long now) {
        pending=-1;
        if(now-lastBack<WINDOW)return false;
        lastBack=now;return true;
    }
    void cancel(){pending=-1;}
}
