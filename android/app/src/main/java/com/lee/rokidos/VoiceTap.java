package com.lee.rokidos;
/** Recording consumes a new short center tap immediately, independent of the normal double-tap window. */
final class VoiceTap {
    static boolean finish(boolean recording,long down,long now){
        return recording&&down>=0&&now>=down&&now-down<650;
    }
}
