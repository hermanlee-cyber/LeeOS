<script def>
{"navigationBarTitleText":"Hermes 快捷"}
</script>
<script setup>
const BASE="https://leeos.example.invalid:9445";
const STORE="hermes-voice-pair-v1";
export default {
 data:{status:"Hermes 快捷",detail:"準備連線",button:"請稍候",needPair:false,pin:"",answerMode:false,pageText:""},
 onLoad(){
  this.session=null;this.lastTap=0;this.alive=true;this.pages=[];this.pageIndex=0;this.hideTimer=null;this.pairing=false;this.token="";
  try{const p=wx.getStorageSync(STORE);if(p&&/^[0-9a-f]{64}$/.test(p.token)&&p.expires>Date.now()){this.token=p.token;this.requestHandoff();return;}}catch(e){}
  this.requirePair("輸入原 LeeOS 配對碼");
 },
 async requestHandoff(){
  if(!this.token||!this.alive||this.handoffBusy)return;
  this.handoffBusy=true;this.setData({status:"交給 LeeOS",detail:"",button:""});
  try{
   const res=await fetch(BASE+"/v1/handoff/request",{method:"POST",headers:{"Content-Type":"application/json","Authorization":"Bearer "+this.token},body:"{}",timeout:3000});
   const result=await res.json();if(!this.alive)return;
   if(res.status===202&&result.kind==="leeos-shortcut-request"&&result.accepted===true){this.hideReply();return;}
   if(res.status===401){this.requirePair("配對已失效，重新配對");return;}
   this.setData({status:"LeeOS 未接手",detail:"單擊使用原語音功能",button:"開始錄音"});
  }catch(e){if(this.alive)this.setData({status:"LeeOS 未接手",detail:"單擊使用原語音功能",button:"開始錄音"});}
  finally{this.handoffBusy=false;}
 },
 requirePair(message){this.token="";try{wx.removeStorageSync(STORE);}catch(e){}this.setData({needPair:true,status:"Hermes 配對",detail:message,pin:"",button:"配對"});},
 onPin(e){this.setData({pin:e.detail.value});},
 async pair(){
  if(this.pairing||!this.alive)return;
  const pin=this.data.pin.trim();if(!/^[0-9]{8}$/.test(pin)){this.setData({detail:"需要八位配對碼"});return;}
  this.pairing=true;this.setData({pin:"",detail:"私人配對中"});
  try{
   const resp=await fetch(BASE+"/v1/pair",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({pin}),timeout:12000});
   const v=await resp.json();if(!this.alive)return;
   if(!resp.ok||v.kind!=="leeos-hermes-pair"||!(/^[0-9a-f]{64}$/.test(v.token))){this.requirePair(v.error||"配對未完成");return;}
   this.token=v.token;wx.setStorageSync(STORE,{token:v.token,expires:Date.now()+Math.min(v.expires_in,2592000)*1000});
   this.setData({needPair:false,status:"配對完成",detail:"點一下立即提問，之後雙指直接聆聽",button:"開始錄音"});
  }catch(e){if(this.alive)this.requirePair("私人中繼連線失敗");}finally{this.pairing=false;}
 },
 onKeyUp(e){
  if(this.data.answerMode&&["ArrowLeft","ArrowUp","ArrowRight","ArrowDown"].includes(e.code)){if(e.preventDefault)e.preventDefault();this.showPage(e.code==="ArrowLeft"||e.code==="ArrowUp"?-1:1);return;}
  if(e.code!=="Enter"||!this.token||this.pairing)return;if(e.preventDefault)e.preventDefault();this.tap();
 },
 displayReply(answer){
  const cap=Math.max(12,Math.min(32,Math.floor((window.innerWidth||448)/13)-2));
  const rows=[];for(const line of answer.split("\n")){let chars=Array.from(line);if(!chars.length){rows.push("");continue;}while(chars.length)rows.push(chars.splice(0,cap).join(""));}
  this.pages=[];for(let i=0;i<rows.length;i+=4)this.pages.push(rows.slice(i,i+4).join("\n"));
  this.pageIndex=0;this.setData({answerMode:true,status:"",detail:"",button:"",pageText:this.pages[0]||"沒有回覆"});this.armHide();
 },
 armHide(){if(this.hideTimer!==null)clearTimeout(this.hideTimer);this.hideTimer=setTimeout(()=>this.hideReply(),8000);},
 showPage(delta){if(!this.pages.length)return;this.pageIndex=Math.max(0,Math.min(this.pages.length-1,this.pageIndex+delta));this.setData({pageText:this.pages[this.pageIndex]});this.armHide();},
 hideReply(){if(this.hideTimer!==null){clearTimeout(this.hideTimer);this.hideTimer=null;}this.pages=[];this.setData({answerMode:false,status:"",detail:"",pageText:"",button:""});try{window.close();}catch(e){}},
 async tap(){
  if(this.data.answerMode){this.hideReply();return;}if(!this.token||!this.alive)return;const now=Date.now();if(now-this.lastTap<350)return;this.lastTap=now;
  if(this.session){if(this.session.recording)this.finish();return;}
  const s={r:null,chunks:[],bytes:0,timer:null,recording:false,stopping:false,done:false,controller:null};this.session=s;
  this.setData({status:"準備聆聽",detail:"Hermes",button:"請稍候"});
  try{const r=wx.media.getRecorderManager();if(!r)throw Error("unavailable");s.r=r;
   r.onFrameRecorded(({frameBuffer})=>{if(this.session!==s||s.done||!frameBuffer||!frameBuffer.byteLength)return;if(s.bytes+frameBuffer.byteLength>320000){this.fail(s,"錄音超過上限");return;}s.chunks.push(frameBuffer.slice(0));s.bytes+=frameBuffer.byteLength;});
   r.onStart(()=>{if(this.session!==s){r.stop().catch(()=>{});return;}s.recording=true;clearTimeout(s.timer);s.timer=setTimeout(()=>this.finish(),8000);this.setData({status:"聆聽中",detail:"單擊結束 · 最長 8 秒",button:"結束錄音"});});
   r.onStop(()=>{if(this.session===s)this.send(s);});r.onError(()=>this.fail(s,"錄音失敗"));r.onInterruptionBegin(()=>this.fail(s,"錄音被中斷"));
   s.timer=setTimeout(()=>this.fail(s,"錄音啟動逾時"),4000);
   await r.start({sampleRate:16000,numberOfChannels:1,format:"pcm",frameSize:250});if(this.session!==s)await r.stop();
  }catch(e){this.fail(s,"麥克風介面不可用");}
 },
 finish(){const s=this.session;if(!s||!s.recording||s.stopping||s.done)return;s.stopping=true;clearTimeout(s.timer);s.timer=setTimeout(()=>this.fail(s,"停止逾時"),4000);this.setData({status:"處理中",detail:"停止收音",button:"請稍候"});s.r.stop().catch(()=>this.fail(s,"錄音停止失敗"));},
 async send(s){
  if(this.session!==s||s.done)return;s.done=true;clearTimeout(s.timer);
  if(s.bytes<100||s.bytes>320000||s.bytes%2){this.fail(s,"沒有有效錄音");return;}
  const header=new ArrayBuffer(44),v=new DataView(header),ascii=(o,t)=>{for(let i=0;i<t.length;i++)v.setUint8(o+i,t.charCodeAt(i));};
  ascii(0,"RIFF");v.setUint32(4,36+s.bytes,true);ascii(8,"WAVE");ascii(12,"fmt ");v.setUint32(16,16,true);v.setUint16(20,1,true);v.setUint16(22,1,true);v.setUint32(24,16000,true);v.setUint32(28,32000,true);v.setUint16(32,2,true);v.setUint16(34,16,true);ascii(36,"data");v.setUint32(40,s.bytes,true);
  const blob=new Blob([header,...s.chunks],{type:"audio/wav"});s.chunks=[];
  this.setData({status:"轉錄與 Hermes 處理中",detail:"請稍候",button:"請稍候"});let timer=null;
  try{
   const opt={method:"POST",headers:{"Content-Type":"audio/wav","Authorization":"Bearer "+this.token,"X-LeeOS-Async":"1"},body:blob,timeout:165000};
   if(typeof AbortController==="function"){s.controller=new AbortController();opt.signal=s.controller.signal;timer=setTimeout(()=>s.controller.abort(),165000);}
   const res=await fetch(BASE+"/v1/voice",opt);const result=await res.json();if(this.session!==s)return;
   if(res.status===202&&result.kind==="leeos-hermes-accepted"&&result.accepted===true){this.session=null;this.setData({status:"已交給中繼",detail:"等待 LeeOS 通知",button:""});this.hideTimer=setTimeout(()=>this.hideReply(),100);return;}
   if(res.status===401){this.session=null;this.requirePair("配對已失效，重新配對");return;}
   if(res.status===502&&result.error==="中繼回覆來源不符"){this.session=null;this.setData({status:"已送出",detail:"等待 LeeOS 通知",button:""});this.hideTimer=setTimeout(()=>this.hideReply(),1200);return;}
   if(!res.ok||result.kind!=="leeos-hermes-voice"||typeof result.answer!=="string"){this.fail(s,result.error||"Hermes 未回覆");return;}
   this.session=null;this.displayReply(result.answer);
  }catch(e){this.fail(s,"Hermes 連線失敗");}finally{if(timer!==null)clearTimeout(timer);}
 },
 fail(s,msg){if(this.session!==s)return;this.cancel();this.setData({status:"Hermes 快捷",detail:msg,button:"重試"});},
 cancel(){const s=this.session;this.session=null;if(!s)return;clearTimeout(s.timer);if(s.controller)s.controller.abort();try{if(s.r&&!s.done)s.r.stop().catch(()=>{});}catch(e){}s.chunks=[];},
 onHide(){this.alive=false;this.cancel();if(this.hideTimer!==null)clearTimeout(this.hideTimer);this.setData({pin:""});},onUnload(){this.alive=false;this.cancel();if(this.hideTimer!==null)clearTimeout(this.hideTimer);this.token="";}
};
</script>
<page><view class="container"><view ink:if="{{needPair}}" class="pair"><text class="title">{{status}}</text><text class="detail">{{detail}}</text><input value="{{pin}}" placeholder="八位配對碼" maxLength="8" bindinput="onPin"/><button bindtap="pair">配對</button></view><view ink:else class="hud" bindtap="tap"><text ink:if="{{answerMode}}" class="answer">{{pageText}}</text><view ink:else><text class="title">{{status}}</text><text class="detail">{{detail}}</text></view></view></view></page>
<style>
.container { display:flex;flex-direction:column;align-items:center;justify-content:flex-end;height:100vh;padding:8px; }
.hud { width:96%; min-height:68px;display:flex;flex-direction:column;justify-content:flex-end;align-items:center; }
.answer { color:#40FF5E;font-size:12px;line-height:16px;text-align:center;white-space:pre-wrap;max-height:64px;overflow:hidden;font-weight:bold; }
.title { color:#40FF5E;font-size:16px;text-align:center;line-height:22px; }
.detail { color:#40FF5E;font-size:12px;text-align:center;line-height:16px; }
.pair { display:flex;flex-direction:column;align-items:center; }
button,input { color:#40FF5E;border:1px solid #40FF5E;border-radius:8px;padding:8px;margin-top:6px; }
</style>
