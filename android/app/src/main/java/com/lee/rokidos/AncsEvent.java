package com.lee.rokidos;
import java.util.LinkedHashSet;
/** Notification Source metadata only, never requests notification text. */
final class AncsEvent {
    final int event, flags, category, count;
    final long uid;
    private AncsEvent(byte[] b) {
        event=b[0]&255; flags=b[1]&255; category=b[2]&255; count=b[3]&255;
        uid=(b[4]&255L)|((b[5]&255L)<<8)|((b[6]&255L)<<16)|((b[7]&255L)<<24);
    }
    static AncsEvent parse(byte[] b){if(b==null||b.length!=8)return null;AncsEvent e=new AncsEvent(b);return e.event<=2?e:null;}
    String label(){
        String[] names={"其他","來電","未接來電","語音留言","社群訊息","行事曆","電子郵件","新聞","健康","商務","定位","娛樂"};
        return category<names.length?names[category]:"其他";
    }
    static final class Session {
        private final LinkedHashSet<Long> seen=new LinkedHashSet<>();
        boolean shouldShow(AncsEvent e){
            if(e==null)return false;
            if(e.event==2){seen.remove(e.uid);return false;}
            if(e.event!=0||(e.flags&5)!=0)return false; // silent or pre-existing
            if(!seen.add(e.uid))return false;
            while(seen.size()>128)seen.remove(seen.iterator().next());
            return true;
        }
        void clear(){seen.clear();}
    }
}
