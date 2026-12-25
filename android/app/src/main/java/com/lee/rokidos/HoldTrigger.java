package com.lee.rokidos;
/** Scan 148 DOWN is the touchpad firmware's already-qualified long hold, not a tap. */
final class HoldTrigger {
    static boolean begin(boolean down,int repeat,boolean canceled){return down&&repeat==0&&!canceled;}
}
