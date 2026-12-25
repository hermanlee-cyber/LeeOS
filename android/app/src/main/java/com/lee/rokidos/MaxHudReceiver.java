package com.lee.rokidos;

import java.io.*;
import java.util.*;

/** Local Max receive/display state machine. Does not connect to any real account or network. */
public final class MaxHudReceiver {
    public static final long DISPLAY_MS=8000, AGE_MS=86400000, CLOCK_TOLERANCE_MS=120000;
    private static final int MAX_PENDING=128, MAX_HISTORY=4096;
    public enum Receipt { COMMITTED_ACK, STALE_ACK, DUPLICATE_ACK, OLD_UNKNOWN, WRONG_SCOPE, GAP, INVALID, ID_CONFLICT, BACKPRESSURE, OFF }
    public interface Store {byte[] read() throws IOException;void write(byte[] value) throws IOException;}
    public static final class Event {
        public final String conversationId,eventId,cursor,text;public final long seq,createdMs;public final boolean mock;
        public Event(boolean mock,String conversationId,String eventId,long seq,String cursor,long createdMs,String text){
            this.mock=mock;this.conversationId=conversationId;this.eventId=eventId;this.seq=seq;this.cursor=cursor;this.createdMs=createdMs;this.text=text;
        }
        static String cursorFor(String s,long n){return s+":"+n;}
        boolean valid(){
            return !mock&&conversationId!=null&&conversationId.matches("max-local") &&
                eventId!=null&&eventId.matches("[0-9a-f-]{36}")&&seq>0&&createdMs>0&&
                cursorFor(conversationId,seq).equals(cursor)&&text!=null&&
                text.codePointCount(0,text.length())<=4000&&!text.trim().isEmpty();
        }
        boolean stale(long wall){return wall>=createdMs&&wall-createdMs>AGE_MS;}
    }
    /** Snapshot of UI state; does not itself request any Android permission or wake the screen. */
    public static final class Gate {
        public final boolean ownHud,interactive,wakeOptIn,recording,scanning,otherApp;
        public Gate(boolean ownHud,boolean interactive,boolean wakeOptIn,boolean recording,boolean scanning,boolean otherApp){
            this.ownHud=ownHud;this.interactive=interactive;this.wakeOptIn=wakeOptIn;this.recording=recording;this.scanning=scanning;this.otherApp=otherApp;
        }
        boolean permitted(){return ownHud&&!recording&&!scanning&&!otherApp&&(interactive||wakeOptIn);}
    }
    public static final class Display {
        public final String eventId,text;public final boolean wake;public final long visibleUntilElapsed;
        Display(Event e,boolean wake,long elapsed){eventId=e.eventId;text=e.text;this.wake=wake;visibleUntilElapsed=elapsed>Long.MAX_VALUE-DISPLAY_MS?Long.MAX_VALUE:elapsed+DISPLAY_MS;}
    }
    static final class State {
        final String scope;long cursor;boolean enabled=true;
        final LinkedHashMap<Long,String> seen=new LinkedHashMap<>();
        final ArrayDeque<Event> pending=new ArrayDeque<>();
        State(String scope,long cursor){this.scope=scope;this.cursor=cursor;}
        State copy(){State s=new State(scope,cursor);s.enabled=enabled;s.seen.putAll(seen);s.pending.addAll(pending);return s;}
    }
    private final Store store;private State state;
    private long currentDisplayUntil=0;
    public MaxHudReceiver(Store store,String scope,long initialLiveWatermark) throws IOException {
        if(!scope.matches("max-local")||initialLiveWatermark<0)throw new IllegalArgumentException("Max scope required");
        this.store=store;byte[] previous=store.read();
        if(previous==null){state=new State(scope,initialLiveWatermark);persist(state);}
        else {state=decode(previous);if(!scope.equals(state.scope))throw new IOException("scope mismatch");}
    }
    public synchronized long cursor(){return state.cursor;}
    public synchronized int pendingCount(){return state.pending.size();}
    public synchronized void stop() throws IOException{State s=state.copy();s.enabled=false;s.pending.clear();persist(s);currentDisplayUntil=0;}
    private void persist(State s) throws IOException{store.write(encode(s));state=s;}
    public synchronized Receipt receive(Event e,long wall) throws IOException {
        if(!state.enabled)return Receipt.OFF;
        if(e==null||!e.valid()||wall<=0||e.createdMs>wall&&e.createdMs-wall>CLOCK_TOLERANCE_MS)return Receipt.INVALID;
        if(!e.conversationId.equals(state.scope))return Receipt.WRONG_SCOPE;
        if(e.seq<=state.cursor){String id=state.seen.get(e.seq);if(id==null)for(Event pending:state.pending)if(pending.seq==e.seq){id=pending.eventId;break;}return e.eventId.equals(id)?Receipt.DUPLICATE_ACK:Receipt.OLD_UNKNOWN;}
        if(state.cursor==Long.MAX_VALUE||e.seq!=state.cursor+1)return Receipt.GAP;
        // A stable event identifier can never represent another sequence in this subscription.
        if(state.seen.containsValue(e.eventId))return Receipt.ID_CONFLICT;
        for(Event pending:state.pending)if(pending.eventId.equals(e.eventId))return Receipt.ID_CONFLICT;
        boolean stale=e.stale(wall);
        State next=state.copy();
        // Remove expired entries before backpressure; sequence progress already persisted.
        next.pending.removeIf(old->old.stale(wall));
        if(!stale&&next.pending.size()>=MAX_PENDING)return Receipt.BACKPRESSURE;
        next.cursor=e.seq;next.seen.put(e.seq,e.eventId);
        while(next.seen.size()>MAX_HISTORY)next.seen.remove(next.seen.keySet().iterator().next());
        
        if(!stale)next.pending.addLast(e);
        // ACK is allowed only after atomic durable write has returned successfully.
        persist(next);return stale?Receipt.STALE_ACK:Receipt.COMMITTED_ACK;
    }
    public synchronized Display nextDisplay(Gate gate,long wall,long elapsed) throws IOException {
        if(!state.enabled||wall<=0||elapsed<0||gate==null)return null;
        State next=state.copy();int before=next.pending.size();next.pending.removeIf(e->e.stale(wall));
        if(before!=next.pending.size())persist(next);
        if(!gate.permitted()||elapsed<currentDisplayUntil||state.pending.isEmpty())return null;
        next=state.copy();Event item=next.pending.removeFirst();
        // Commit the display claim before invoking the external HUD: avoids replay on process restart.
        // A crash before claim recovers pending; a crash after claim and before drawing is ambiguous,
        // so favor no replay over claiming guaranteed exactly-once visual delivery.
        persist(next);Display d=new Display(item,!gate.interactive,elapsed);currentDisplayUntil=d.visibleUntilElapsed;return d;
    }
    static byte[] encode(State s) throws IOException {
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(buf)){
            out.writeInt(0x4D485531);out.writeUTF(s.scope);out.writeLong(s.cursor);out.writeBoolean(s.enabled);
            out.writeInt(s.seen.size());for(Map.Entry<Long,String> e:s.seen.entrySet()){out.writeLong(e.getKey());out.writeUTF(e.getValue());}
            out.writeInt(s.pending.size());for(Event e:s.pending){out.writeUTF(e.eventId);out.writeLong(e.seq);out.writeLong(e.createdMs);out.writeUTF(e.text);}
        }return buf.toByteArray();
    }
    static State decode(byte[] bytes) throws IOException {
        if(bytes.length>4*1024*1024)throw new IOException("checkpoint too large");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=0x4D485531)throw new IOException("bad checkpoint version");
            String scope=in.readUTF();long cursor=in.readLong();if(!scope.matches("max-local")||cursor<0)throw new IOException("bad checkpoint scope");
            State s=new State(scope,cursor);s.enabled=in.readBoolean();
            int n=in.readInt();if(n<0||n>MAX_HISTORY)throw new IOException("bad history");
            long previous=0;Set<String> ids=new HashSet<>();for(int i=0;i<n;i++){long seq=in.readLong();String id=in.readUTF();if(seq<=previous||seq>cursor||!id.matches("[0-9a-f-]{36}")||!ids.add(id))throw new IOException("bad sequence");s.seen.put(seq,id);previous=seq;}
            int q=in.readInt();if(q<0||q>MAX_PENDING)throw new IOException("bad queue");
            previous=0;for(int i=0;i<q;i++){String id=in.readUTF();long seq=in.readLong(),ms=in.readLong();String text=in.readUTF();Event e=new Event(false,scope,id,seq,Event.cursorFor(scope,seq),ms,text);if(!e.valid()||seq<=previous||seq>cursor||(s.seen.containsKey(seq)&&!id.equals(s.seen.get(seq))))throw new IOException("bad pending event");s.pending.addLast(e);previous=seq;}
            if(in.read()!=-1)throw new IOException("trailing data");
            return s;
        }
    }
}
