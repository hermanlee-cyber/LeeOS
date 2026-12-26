"""Dedicated owner-paired LeeOS photo receiver. No camera access or conversation access."""
import argparse,hashlib,hmac,ipaddress,json,os,pathlib,re,secrets,ssl,subprocess,tempfile,threading,uuid,shutil
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
HOST='192.0.2.10';PORT=9444;MAX=32*1024*1024;VIDEO_MAX=512*1024*1024
SHA=re.compile(r'[0-9a-f]{64}\Z')
ID=re.compile(r'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\Z')
ROOT=pathlib.Path.home()/'Library/Application Support/LeeOS Photo Upload'
REAL_INBOX=pathlib.Path('/path/to/private/photo-inbox')
def private_dir(p):
    p=pathlib.Path(p);p.mkdir(parents=True,exist_ok=True,mode=0o700)
    if p.is_symlink() or not p.is_dir() or p.stat().st_uid!=os.getuid() or p.stat().st_mode&0o077:
        raise ValueError('wrong private directory permissions')
    return p
def sync_dir(p):
    fd=os.open(p,os.O_RDONLY)
    try:os.fsync(fd)
    finally:os.close(fd)
def write_new(path,data):
    fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
    with os.fdopen(fd,'wb') as f:f.write(data);f.flush();os.fsync(f.fileno())
class Inbox:
    def __init__(self,dest,token,mode):
        self.dest=private_dir(dest)
        if not SHA.fullmatch(token) or mode not in ('mock','real'):raise ValueError('invalid pairing')
        self.token=token;self.mode=mode;self.lock=threading.Lock();self.video_lock=threading.Lock()
    def authorized(self,value):return hmac.compare_digest(value or '','Bearer '+self.token)
    def receive(self,ident,digest,body,mode):
        if mode!=self.mode:return 403,{'error':'wrong mode'}
        if not ID.fullmatch(ident or '') or not SHA.fullmatch(digest or '') or not 4<=len(body)<=MAX:return 400,{'error':'invalid metadata'}
        if body[:2]!=b'\xff\xd8' or body[-2:]!=b'\xff\xd9' or not hmac.compare_digest(hashlib.sha256(body).hexdigest(),digest):return 422,{'error':'invalid JPEG or checksum'}
        path=self.dest/(ident+'.jpg')
        with self.lock:
            if (self.dest/(ident+".mp4")).exists() or (self.dest/(ident+".mp4")).is_symlink():return 409,{"error":"id conflict"}
            if path.exists() or path.is_symlink():
                if path.is_symlink() or not path.is_file() or path.stat().st_size!=len(body):return 409,{'error':'id conflict'}
                old=hashlib.sha256(path.read_bytes()).hexdigest()
                if not hmac.compare_digest(old,digest):return 409,{'error':'id conflict'}
                # Ensure the entry is durable even after a prior interrupted receipt.
                sync_dir(self.dest)
                return 200,{'stored':True,'duplicate':True,'id':ident,'sha256':digest,'mode':mode}
            if shutil.disk_usage(self.dest).free < 2*1024**3+len(body):return 507,{"error":"insufficient space"}
            with tempfile.NamedTemporaryFile(dir=self.dest,prefix='.part-',delete=False) as f:
                tmp=pathlib.Path(f.name);f.write(body);f.flush();os.fsync(f.fileno())
            try:
                os.link(tmp,path);sync_dir(self.dest)
            finally:
                if tmp.exists():tmp.unlink()
            return 201,{'stored':True,'duplicate':False,'id':ident,'sha256':digest,'mode':mode}
    def receive_video(self,ident,digest,stream,length,mode):
        if mode!=self.mode:return 403,{"error":"wrong mode"}
        if not ID.fullmatch(ident or "") or not SHA.fullmatch(digest or "") or not 12<=length<=VIDEO_MAX:return 400,{"error":"invalid video metadata"}
        if not self.video_lock.acquire(blocking=False):return 429,{"error":"video busy"}
        tmp=None
        try:
            if shutil.disk_usage(self.dest).free<2*1024**3+length:return 507,{"error":"insufficient space"}
            h=hashlib.sha256();remaining=length;header=b""
            with tempfile.NamedTemporaryFile(dir=self.dest,prefix=".video-part-",delete=False) as f:
                tmp=pathlib.Path(f.name)
                while remaining:
                    chunk=stream.read(min(1<<20,remaining))
                    if not chunk: return 400,{"error":"incomplete"}
                    if len(header)<12:header=(header+chunk)[:12]
                    h.update(chunk);f.write(chunk);remaining-=len(chunk)
                f.flush();os.fsync(f.fileno())
            if len(header)<12 or header[4:8]!=b"ftyp" or not hmac.compare_digest(h.hexdigest(),digest):return 422,{"error":"invalid MP4 or checksum"}
            path=self.dest/(ident+".mp4")
            with self.lock:
                other=self.dest/(ident+".jpg")
                if other.exists() or other.is_symlink():return 409,{"error":"id conflict"}
                if path.exists() or path.is_symlink():
                    if path.is_symlink() or not path.is_file() or path.stat().st_size!=length:return 409,{"error":"id conflict"}
                    with path.open("rb") as old: old_hash=hashlib.file_digest(old,"sha256").hexdigest()
                    if not hmac.compare_digest(old_hash,digest):return 409,{"error":"id conflict"}
                    sync_dir(self.dest)
                    return 200,{"stored":True,"duplicate":True,"id":ident,"sha256":digest,"mode":mode}
                os.link(tmp,path);sync_dir(self.dest)
                return 201,{"stored":True,"duplicate":False,"id":ident,"sha256":digest,"mode":mode}
        except (TimeoutError,OSError,ValueError):return 503,{"error":"video not durably saved"}
        finally:
            if tmp is not None:
                try:tmp.unlink(missing_ok=True)
                except OSError:pass
            self.video_lock.release()
def handler(inbox):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self,*_):pass
        def reply(self,status,payload):
            raw=json.dumps(payload).encode()
            self.send_response(status);self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(raw)));self.send_header('Connection','close');self.end_headers();self.wfile.write(raw)
        def do_POST(self):
            if self.path not in ('/v1/photo','/v1/video'):return self.reply(404,{'error':'unknown route'})
            video=self.path=='/v1/video'
            if not inbox.authorized(self.headers.get('Authorization')):return self.reply(401,{'error':'not authorized'})
            if self.headers.get('X-Photo-Mode')!=inbox.mode:return self.reply(403,{'error':'wrong mode'})
            if self.headers.get('Content-Type')!=('video/mp4' if video else 'image/jpeg'):return self.reply(415,{'error':'media type mismatch'})
            if self.headers.get('Transfer-Encoding') is not None:return self.reply(400,{'error':'invalid transfer'})
            try:length=int(self.headers.get('Content-Length','0'))
            except ValueError:return self.reply(400,{'error':'bad length'})
            if not (12 if video else 4)<=length<=(VIDEO_MAX if video else MAX):return self.reply(413,{'error':'length limit'})
            self.connection.settimeout(30 if video else 20)
            if video:
                status,payload=inbox.receive_video(self.headers.get('X-Photo-ID'),self.headers.get('X-Photo-SHA256'),self.rfile,length,self.headers.get('X-Photo-Mode'))
                return self.reply(status,payload)
            try:body=self.rfile.read(length)
            except (TimeoutError,OSError):return self.reply(408,{'error':'incomplete'})
            if len(body)!=length:return self.reply(400,{'error':'incomplete'})
            try:status,payload=inbox.receive(self.headers.get('X-Photo-ID'),self.headers.get('X-Photo-SHA256'),body,self.headers.get('X-Photo-Mode'))
            except (OSError,ValueError):return self.reply(503,{'error':'not durably saved'})
            self.reply(status,payload)
    return Handler
class PrivateServer(ThreadingHTTPServer):
    daemon_threads=True
    def verify_request(self,request,address):
        ip=ipaddress.ip_address(address[0])
        return ip.is_loopback or ip in ipaddress.ip_network('100.64.0.0/10')
def server(inbox,host,port,cert,key):
    ip=ipaddress.ip_address(host)
    if not ip.is_loopback and str(ip)!=HOST:raise ValueError('only owner tailnet or loopback')
    srv=PrivateServer((host,port),handler(inbox))
    ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.minimum_version=ssl.TLSVersion.TLSv1_2;ctx.load_cert_chain(cert,key)
    srv.socket=ctx.wrap_socket(srv.socket,server_side=True)
    return srv
def setup(mode):
    os.umask(0o077)
    root=private_dir(ROOT)
    p=root/mode
    if p.exists():raise SystemExit('Existing mode pairing retained; do not overwrite')
    p.mkdir(mode=0o700)
    subprocess.run(['openssl','req','-x509','-newkey','ec','-pkeyopt','ec_paramgen_curve:P-256','-nodes','-days','730','-subj','/CN=LeeOS local photo inbox','-addext','subjectAltName=IP:'+HOST,'-keyout',str(p/'tls-key.pem'),'-out',str(p/'tls-cert.pem')],check=True,capture_output=True)
    token=secrets.token_hex(32);write_new(p/'token',token.encode())
    der=subprocess.check_output(['openssl','x509','-in',str(p/'tls-cert.pem'),'-outform','DER'])
    pin=hashlib.sha256(der).hexdigest()
    payload='LEEOSPHOTO1:'+HOST+':'+str(PORT)+':'+pin+':'+token+':'+mode
    write_new(p/'pair.txt',payload.encode())
    private_dir(p/'inbox')
    sync_dir(p)
    subprocess.run(['swift',str(pathlib.Path(__file__).with_name('MakePairQR.swift')),str(p/'pair.txt'),str(p/'pair.png')],check=True,capture_output=True)
    os.chmod(p/'pair.png',0o600)
    print('Pairing QR created locally for '+mode+'; open pair.png on Mac, do not share.')
def serve(mode):
    p=private_dir(ROOT/mode)
    token=(p/'token').read_text()
    if mode=='real' and not os.path.ismount('/path/to/private'):raise SystemExit('Private storage mount unavailable')
    inbox=Inbox(REAL_INBOX if mode=='real' else p/'inbox',token,mode)
    srv=server(inbox,HOST,PORT,p/'tls-cert.pem',p/'tls-key.pem')
    print('Private photo inbox ready ('+mode+'), TLS pinned, mode-separated.',flush=True)
    try:srv.serve_forever(poll_interval=0.5)
    finally:srv.server_close()
if __name__=='__main__':
    ap=argparse.ArgumentParser();ap.add_argument('action',choices=['setup','serve']);ap.add_argument('mode',choices=['mock','real']);a=ap.parse_args()
    setup(a.mode) if a.action=='setup' else serve(a.mode)
