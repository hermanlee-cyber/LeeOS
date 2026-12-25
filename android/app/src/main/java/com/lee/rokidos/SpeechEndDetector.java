package com.lee.rokidos;
/** Explicit press-to-talk only. Local heuristic; no audio is transmitted before recording ends. */
final class SpeechEndDetector {
    static final int LISTENING=0, COMPLETE=1, NO_SPEECH=2;
    static final int THRESHOLD=900;
    private long start,lastSpeech;
    private int voiced;
    private boolean reliable;
    void start(long now){start=now;lastSpeech=now;voiced=0;reliable=false;}
    int sample(long now,int amplitude){
        // Negative samples indicate unsupported amplitude API; hard 12s/tap cap remains in caller.
        if(amplitude<0)return LISTENING;
        if(amplitude>0)reliable=true;
        if(amplitude>=THRESHOLD){voiced++;lastSpeech=now;}
        if(voiced>=3&&now-lastSpeech>=1000)return COMPLETE;
        if(reliable&&voiced<3&&now-start>=4500)return NO_SPEECH;
        return LISTENING;
    }
}
