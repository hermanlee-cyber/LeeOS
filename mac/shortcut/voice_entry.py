"""AIUI -> existing owner-paired LeeOS Hermes voice API; no MAX route."""
import base64, hashlib, hmac, http.server, json, pathlib, secrets, ssl, subprocess, tempfile, threading, time, urllib.request, urllib.error, uuid, wave, io, sys
ROOT=pathlib.Path(__file__).resolve().parent
UPSTREAM="https://192.0.2.10:8766"
CTX=ssl.create_default_context(cafile=str(ROOT/"owner-relay-ca.pem"))
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kw): return None
OPENER=urllib.request.build_opener(urllib.request.HTTPSHandler(context=CTX),NoRedirect())
pair_lock=threading.Lock()
voice_lock=threading.Lock()
credentials={}
pair_history=[]
handoff_lock=threading.Lock()
handoff_expires=0.0
handoff_last=-100.0

def offer_handoff():
    global handoff_expires,handoff_last
    with handoff_lock:
        now=time.monotonic()
        if now-handoff_last<8.0:return False
        handoff_last=now
        handoff_expires=now+8.0
        return True

def claim_handoff():
    global handoff_expires
    with handoff_lock:
        ready=handoff_expires>time.monotonic()
        handoff_expires=0.0
        return ready

PAIR_TTL=30*24*3600
RUNTIME=None
EYE_IP="192.0.2.20"
LOCAL_IP="192.0.2.10"
def keychain(action, payload=None):
    r=subprocess.run([str(RUNTIME/"shortcut-keychain"),action,"paired-eye-v1"],input=payload,capture_output=True,timeout=15)
    if action=="get" and r.returncode==3:return None
    if r.returncode!=0:raise RuntimeError("Keychain unavailable")
    return r.stdout

def load_credentials():
    raw=keychain("get")
    if raw is None:return
    v=json.loads(raw); digest=v.get("digest"); token=v.get("token"); expires=v.get("expires")
    def valid(x):return isinstance(x,str) and len(x)==64 and all(c in "0123456789abcdef" for c in x)
    if valid(digest) and valid(token) and isinstance(expires,(int,float)) and time.time()<expires<=time.time()+PAIR_TTL:
        credentials[digest]=(token,expires)
    else:keychain("delete")

def persist_pair(scoped,token):
    digest=hashlib.sha256(scoped.encode()).hexdigest();expires=time.time()+PAIR_TTL
    keychain("put",json.dumps({"digest":digest,"token":token,"expires":expires},separators=(",",":")).encode())
    credentials.clear();credentials[digest]=(token,expires)

def upstream(path,body=None,token=None,timeout=5):
    if path not in ("/health","/pair","/chat"):raise ValueError("unexpected path")
    headers={"Content-Type":"application/json"}
    if token: headers["Authorization"]="Bearer "+token
    data=None if body is None else json.dumps(body,separators=(",",":")).encode()
    req=urllib.request.Request(UPSTREAM+path,data=data,headers=headers)
    try:
        with OPENER.open(req,timeout=timeout) as resp:
            b=resp.read(24001)
            if len(b)>24000: raise ValueError("response too large")
            return resp.status,json.loads(b)
    except urllib.error.HTTPError as e:
        # Read bounded error details only to map to a user-safe category; never persist or forward raw upstream errors.
        try:
            b=e.read(4097)
            result=json.loads(b) if len(b)<=4096 else {}
            if not isinstance(result,dict): result={}
        except Exception: result={}
        return e.code,result

def classify_voice_error(status,result):
    if status==401: return "原 LeeOS 配對已失效，請重新配對"
    if status==429: return "原 Hermes 正忙，請稍後重試"
    if status!=422: return "原 Hermes 未完成（HTTP "+str(status)+"）"
    parts=[result.get(k) for k in ("code","error","detail","message")]
    msg=" ".join(x for x in parts if isinstance(x,str)).lower()
    if any(x in msg for x in ("no speech","empty transcript","no transcript","沒有語音","無語音","辨識為空","轉錄為空","沒有辨識")):
        return "沒有辨識到語音，請再說一次"
    if any(x in msg for x in ("transcription failed","transcribe failed","轉錄失敗","辨識失敗")):
        return "原 LeeOS 語音辨識失敗，請稍後重試"
    if any(x in msg for x in ("invalid audio","unsupported audio","audio format","錄音格式","音訊格式","音频格式")):
        return "原 LeeOS 無法讀取錄音格式"
    return "原 LeeOS 拒絕語音請求（422），並未確認原因"
def check_wav(audio):
    if len(audio)>330000 or len(audio)<150:raise ValueError("invalid size")
    with wave.open(io.BytesIO(audio),"rb") as f:
        if f.getnchannels()!=1 or f.getsampwidth()!=2 or f.getframerate()!=16000 or not 0<f.getnframes()<=128000:raise ValueError("invalid PCM")
        if len(f.readframes(f.getnframes()))!=f.getnframes()*2:raise ValueError("truncated")
def transcribe_local(audio):
    check_wav(audio)
    import array
    with wave.open(io.BytesIO(audio),"rb") as f:
        if f.getnframes()<4800:return ""
        samples=array.array("h",f.readframes(f.getnframes()))
        if sys.byteorder!="little":samples.byteswap()
        if max(map(abs,samples),default=0)<40:return ""
    model=pathlib.Path('/path/to/models/ggml-large-v3-turbo-q5_0.bin')
    if not model.is_file(): raise RuntimeError("speech model unavailable")
    with tempfile.TemporaryDirectory(prefix="leeos-voice-") as td:
        d=pathlib.Path(td); wav=d/"speech.wav"; out=d/"result"
        wav.write_bytes(audio)
        subprocess.run(["/opt/homebrew/bin/whisper-cli","-m",str(model),"-f",str(wav),"-l","zh","--prompt","以下是台灣繁體中文語音辨識的逐字稿。","-otxt","-of",str(out),"-nt","-np"],capture_output=True,check=True,timeout=30)
        transcript=out.with_suffix(".txt").read_text(encoding="utf-8").strip()[:300]
        if not transcript:return ""
        transcript=subprocess.run([str(ROOT/"trad_zh")],input=transcript,text=True,capture_output=True,check=True,timeout=3).stdout.strip()
        for old,new in (("網絡","網路"),("軟件","軟體"),("硬件","硬體"),("視頻","影片"),("語音識別","語音辨識")):
            transcript=transcript.replace(old,new)
        return transcript[:300]
def direct_voice(audio,token):
    transcript=transcribe_local(audio)
    if not transcript:return 422,{"error":"沒有辨識到語音，請再說一次"}
    return direct_text(transcript,token)
def direct_text(transcript,token):
    body={"id":str(uuid.uuid4()),"assistant":"hermes","followHud":False,"prompt":transcript}
    status,result=upstream("/chat",body,token,timeout=115)
    if status!=200:return status,{"error":classify_voice_error(status,result)}
    if result.get("provider")=="max-relay":return 502,{"error":"中繼回覆來源不符"}
    answer=result.get("answer")
    if not isinstance(answer,str) or not answer.strip():return 502,{"error":"Hermes 沒有回覆文字"}
    return 200,{"kind":"leeos-hermes-voice","answer":answer[:1500]}
def explicitly_hermes(transcript):
    import re
    return re.match(r"^\s*(?:問|詢問)\s*hermes(?:\b|(?=[\u4e00-\u9fff]))",transcript,re.I) is not None
def run_accepted_text(transcript,token):
    # The only side effect is the original authorized single Hermes text request. No retries.
    # Never write the transcript, token or result to disk; report only non-content outcome.
    try:
        status,reply=direct_text(transcript,token)
        outcome="completed" if status==200 else "handoff" if status==502 and reply.get("error")=="中繼回覆來源不符" else "failed"
        print("async voice outcome="+outcome+" http="+str(status),flush=True)
    except Exception:
        print("async voice outcome=failed",flush=True)
    finally:voice_lock.release()
class H(http.server.BaseHTTPRequestHandler):
    protocol_version="HTTP/1.0"
    def log_message(self,*args):pass
    def reply(self,status,body):
        data=json.dumps(body,ensure_ascii=False).encode()
        self.send_response(status);self.send_header("Content-Type","application/json; charset=utf-8");self.send_header("Cache-Control","no-store");self.send_header("Content-Length",str(len(data)));self.end_headers();self.wfile.write(data)
    def body(self,limit):
        self.connection.settimeout(8)
        if self.headers.get("Transfer-Encoding"):raise ValueError("invalid transfer")
        n=int(self.headers.get("Content-Length","0"))
        if not 0<n<=limit:raise ValueError("invalid size")
        raw=self.rfile.read(n)
        if len(raw)!=n:raise ValueError("truncated")
        return raw
    def do_GET(self):
        if self.client_address[0] not in (EYE_IP,LOCAL_IP):return self.reply(403,{"error":"未授權裝置"})
        if self.path=="/v1/health":
            try:
                status,res=upstream("/health")
                self.reply(200,{"ready":status==200 and res.get("ready") is True,"kind":"leeos-hermes-entry"})
            except Exception:self.reply(503,{"ready":False})
        else:self.reply(404,{"error":"找不到入口"})
    def do_POST(self):
        if self.client_address[0]!=EYE_IP:return self.reply(403,{"error":"未授權裝置"})
        try:
            if self.path=="/v1/pair":
                data=json.loads(self.body(1024))
                pin=data.get("pin","")
                if not isinstance(pin,str) or len(pin)!=8 or not pin.isascii() or not pin.isdigit():return self.reply(400,{"error":"需要八位配對碼"})
                with pair_lock:
                    now=time.monotonic();pair_history[:]=[x for x in pair_history if now-x<300]
                    if len(pair_history)>=3:return self.reply(429,{"error":"配對太頻繁，請稍後再試"})
                    pair_history.append(now)
                    status,res=upstream("/pair",{"pin":pin})
                    token=res.get("token")
                    if status!=200 or not isinstance(token,str) or len(token)!=64 or any(c not in "0123456789abcdef" for c in token):return self.reply(401,{"error":"原 LeeOS 配對未完成"})
                    scoped=secrets.token_hex(32);persist_pair(scoped,token)
                return self.reply(200,{"kind":"leeos-hermes-pair","token":scoped,"expires_in":PAIR_TTL})
            if self.path=="/v1/handoff/claim":
                # Only the already-bound eye's authenticated Tailscale IP; no content or credentials.
                if json.loads(self.body(64))!={}:return self.reply(400,{"error":"資料格式不正確"})
                return self.reply(200,{"kind":"leeos-shortcut-claim","listen":claim_handoff()})
            if self.path not in ("/v1/voice","/v1/handoff/request"):return self.reply(404,{"error":"找不到入口"})
            bearer=self.headers.get("Authorization","")
            if not bearer.startswith("Bearer ") or len(bearer)!=71:return self.reply(401,{"error":"請先配對"})
            with pair_lock:
                pair=credentials.get(hashlib.sha256(bearer[7:].encode()).hexdigest())
                if not pair or pair[1]<time.time():return self.reply(401,{"error":"配對已失效"})
            if self.path=="/v1/handoff/request":
                if json.loads(self.body(64))!={}:return self.reply(400,{"error":"資料格式不正確"})
                if not offer_handoff():return self.reply(409,{"error":"快捷交棒已等待"})
                return self.reply(202,{"kind":"leeos-shortcut-request","accepted":True})
            if not voice_lock.acquire(False):return self.reply(429,{"error":"Hermes 處理中"})
            release_here=True
            try:
                if self.headers.get("Content-Type","").split(";")[0]!="audio/wav":return self.reply(415,{"error":"錄音格式錯誤"})
                audio=self.body(330000)
                if self.headers.get("X-LeeOS-Async")=="1":
                    transcript=transcribe_local(audio)
                    if not transcript:return self.reply(422,{"error":"沒有辨識到語音，請再說一次"})
                    if explicitly_hermes(transcript):
                        status,reply=direct_text(transcript,pair[0])
                        return self.reply(status,reply)
                    # Acknowledge only once valid speech has been transcribed and the one bounded
                    # worker owns the existing lock. 202 means Mac accepted, not upstream complete.
                    worker=threading.Thread(target=run_accepted_text,args=(transcript,pair[0]),daemon=False)
                    worker.start()
                    release_here=False
                    return self.reply(202,{"kind":"leeos-hermes-accepted","accepted":True})
                status,reply=direct_voice(audio,pair[0])
                return self.reply(status,reply)
            finally:
                if release_here:voice_lock.release()
        except (ValueError,TypeError,json.JSONDecodeError,wave.Error,EOFError):self.reply(400,{"error":"資料格式不正確"})
        except Exception:self.reply(503,{"error":"原 Hermes 中繼暫時無法回覆"})
def ensure_tls(rt,ctx):
    cert,key=rt/"server.crt",rt/"server.key"
    valid=cert.is_file() and key.is_file() and subprocess.run(["/usr/bin/openssl","x509","-in",str(cert),"-checkend","604800","-noout"],capture_output=True).returncode==0
    if not valid:
        host=(rt/"hostname").read_text().strip()
        if host!="leeos.example.invalid":raise RuntimeError("unexpected TLS identity")
        with tempfile.TemporaryDirectory(prefix="tls-renew-",dir=rt) as td:
            c,k=pathlib.Path(td)/"server.crt",pathlib.Path(td)/"server.key"
            subprocess.run(["/usr/local/bin/tailscale","cert","--min-validity=336h","--cert-file="+str(c),"--key-file="+str(k),host],check=True,capture_output=True,timeout=120)
            ctx.load_cert_chain(c,k)
            import os
            os.chmod(c,0o600);os.chmod(k,0o600);os.replace(c,cert);os.replace(k,key)
    ctx.load_cert_chain(cert,key)

def main():
    global RUNTIME
    RUNTIME=rt=pathlib.Path(sys.argv[1])
    # Fail closed if the login keychain is unavailable; no unencrypted credential on disk.
    load_credentials()
    ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.minimum_version=ssl.TLSVersion.TLSv1_2
    ensure_tls(rt,ctx)
    server=http.server.ThreadingHTTPServer((LOCAL_IP,9445),H);server.daemon_threads=True;server.timeout=1;server.socket=ctx.wrap_socket(server.socket,server_side=True)
    next_check=time.monotonic()+3600
    try:
        while True:
            server.handle_request()
            if time.monotonic()>=next_check:
                next_check=time.monotonic()+3600
                try:ensure_tls(rt,ctx)
                except Exception:pass # Keep the existing valid cert; retry later, never disable trust checks.
    finally:server.server_close()
if __name__=="__main__":main()
