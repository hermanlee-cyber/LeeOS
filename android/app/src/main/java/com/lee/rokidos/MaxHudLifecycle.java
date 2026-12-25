package com.lee.rokidos;

/** Strict synthetic wake trial ownership. Pause alone is never authorization. */
public final class MaxHudLifecycle {
    static final long TRANSITION_MS=500;
    private enum State { AWAY, FOREGROUND, PAUSE_PENDING, OFF_PENDING, SLEEPING }
    private State state=State.AWAY;
    private boolean focus,armed;
    private long deadline,pauseAt,offAt;
    public void resumed(){state=State.FOREGROUND;focus=false;}
    public void windowFocus(boolean gained){if(!gained&&state==State.FOREGROUND)cancel();focus=gained&&state==State.FOREGROUND;}
    public boolean foreground(){return state==State.FOREGROUND&&focus;}
    public boolean arm(long now,long until,boolean interactive){
        if(!foreground()||!interactive||until<=now)return false;
        armed=true;deadline=until;return true;
    }
    public boolean armed(long now){return armed&&now<deadline;}
    public void cancel(){armed=false;deadline=0;pauseAt=offAt=0;}
    private void away(){state=State.AWAY;focus=false;cancel();}
    public void userLeft(){away();}
    public void destroyed(){away();}
    public void stopped(boolean interactive){if(interactive)away();}
    private static boolean near(long a,long b){return b>=a&&b-a<=TRANSITION_MS;}
    public void paused(boolean interactive,long now){
        focus=false;if(!armed(now)){away();return;}
        if(state==State.OFF_PENDING){if(!interactive&&near(offAt,now))state=State.SLEEPING;else away();return;}
        if(state==State.SLEEPING){if(interactive)away();return;}
        if(state!=State.FOREGROUND){away();return;}
        pauseAt=now;state=State.PAUSE_PENDING; // wait for independently confirmed screen-off broadcast
    }
    public void screenOff(boolean interactive,long now){
        if(interactive||!armed(now)){away();return;}
        if(state==State.FOREGROUND&&!focus){away();return;}if(state==State.FOREGROUND){offAt=now;focus=false;state=State.OFF_PENDING;return;}
        if(state==State.PAUSE_PENDING){if(near(pauseAt,now))state=State.SLEEPING;else away();return;}
        if(state!=State.SLEEPING)away();
    }
    public boolean mayWake(boolean interactive,boolean busy,long now){
        return armed(now)&&state==State.SLEEPING&&!interactive&&!busy;
    }
}
