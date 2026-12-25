package com.lee.rokidos;

/** Presentation only; never authorizes wake, read, delivery, or navigation. */
public final class MaxNoticePresentation {
    private enum State { HOME, AWAKE_HUD, WAKE_PENDING, WAKE_HUD, WAKE_BLANK }
    private State state=State.HOME;
    public boolean beginOwnWake() {
        if(state!=State.HOME)return false;
        state=State.WAKE_PENDING;return true;
    }
    public void show() {
        state=(state==State.WAKE_PENDING||state==State.WAKE_HUD||state==State.WAKE_BLANK)
            ? State.WAKE_HUD:State.AWAKE_HUD;
    }
    public void dismissAfterDisplay() {
        if(state==State.WAKE_PENDING||state==State.WAKE_HUD||state==State.WAKE_BLANK)
            state=State.WAKE_BLANK;
        else state=State.HOME;
    }
    public void cancel(){state=State.HOME;}
    public boolean hideHome(){return state!=State.HOME;}
    public boolean pendingWake(){return state==State.WAKE_PENDING;}
}
