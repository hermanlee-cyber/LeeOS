package com.lee.rokidos;
final class MaxFollow {
 String diagnostic="idle"; String id="",cursor=""; long until,next; boolean busy;
 void stop(){id="";cursor="";busy=false;until=0;}
 void begin(String request,long now){stop();if(!request.isEmpty()){id=request;until=now+600000;next=now+2000;}}
 boolean live(long now){return !id.isEmpty()&&now<until;}
 boolean due(long now){if(busy||!live(now)||now<next)return false;busy=true;next=now+3000;return true;}
 String receive(String req,String raw,long now){
  if(!id.equals(req)){diagnostic="session_changed";return null;}busy=false;if(!live(now)){diagnostic="expired";return null;}
  String prefix="__LEE_DOT_CAPTION__:";
  if(!raw.startsWith(prefix)){diagnostic=raw.isEmpty()?"no_payload":"not_caption";return null;}
  String[] fields=raw.substring(prefix.length()).split(":",2);
  if(fields.length!=2||!fields[0].matches("[0-9a-f]{16}")){diagnostic="invalid_envelope";return null;}if(cursor.equals(fields[0])){diagnostic="duplicate";return null;}
  cursor=fields[0];String tag="[MAX:"+id+"]";
  if(!fields[1].startsWith(tag)){diagnostic="different_request";return null;}
  String text=fields[1].substring(tag.length());diagnostic=text.trim().isEmpty()?"empty_match":"matched";return text.trim().isEmpty()?null:text;
 }
}
