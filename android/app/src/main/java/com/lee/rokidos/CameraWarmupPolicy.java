package com.lee.rokidos;
/** One explicit shutter. No photo until camera AE/AWB have had real preview frames. */
final class CameraWarmupPolicy {
    static final long MIN_MS=750,MISSING_STATE_MS=1200,MAX_MS=3000;
    static boolean ready(long elapsed,int frames,boolean aeReady,boolean awbReady,boolean aeUnknown,boolean awbUnknown){
        if(frames<3||elapsed<MIN_MS)return false;
        if(aeReady&&awbReady)return true;
        if(elapsed>=MISSING_STATE_MS&&(aeReady||aeUnknown)&&(awbReady||awbUnknown))return true;
        return elapsed>=MAX_MS;
    }
}
