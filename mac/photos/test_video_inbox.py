import pathlib,io,tempfile,hashlib,unittest,uuid,secrets,types
from photo_inbox import Inbox, VIDEO_MAX
from photos_worker import cycle
class VideoTests(unittest.TestCase):
 def test_video_stream(self):
  with tempfile.TemporaryDirectory() as d:
   b=Inbox(pathlib.Path(d)/'inbox',secrets.token_hex(32),'mock')
   data=b'\x00\x00\x00\x18ftypisom'+bytes(4*1024*1024)
   h=hashlib.sha256(data).hexdigest();i=str(uuid.uuid4())
   def receive(x=data,sha=h,ident=i,size=len(data),mode='mock'):
    return b.receive_video(ident,sha,io.BytesIO(x),size,mode)
   self.assertEqual(receive(mode='real')[0],403)
   self.assertEqual(receive(size=VIDEO_MAX+1)[0],400)
   self.assertEqual(receive(x=data[:200])[0],400)
   self.assertEqual(receive(sha='0'*64)[0],422)
   bad=b'badbadbadbad'
   self.assertEqual(receive(x=bad,sha=hashlib.sha256(bad).hexdigest(),size=len(bad))[0],422)
   self.assertEqual(receive()[0],201)
   self.assertEqual(receive()[0],200)
   x=data[:-1]+b'\x01'
   self.assertEqual(receive(x=x,sha=hashlib.sha256(x).hexdigest())[0],409)
   self.assertEqual((b.dest/(i+'.mp4')).read_bytes(),data)
   self.assertEqual(len(list(b.dest.iterdir())),1)
 def test_tls_stream(self):
  import subprocess,ssl,http.client,threading,json
  from photo_inbox import server
  with tempfile.TemporaryDirectory() as d:
   p=pathlib.Path(d);cert=p/'c';key=p/'k'
   subprocess.run(['openssl','req','-x509','-newkey','ec','-pkeyopt','ec_paramgen_curve:P-256','-nodes','-days','1','-subj','/CN=localhost','-addext','subjectAltName=DNS:localhost','-keyout',str(key),'-out',str(cert)],check=True,capture_output=True)
   token=secrets.token_hex(32);box=Inbox(p/'mock',token,'mock')
   srv=server(box,'127.0.0.1',0,cert,key);threading.Thread(target=srv.serve_forever,daemon=True).start()
   data=b'\x00\x00\x00\x18ftypisom'+bytes(6*1024*1024)
   h=hashlib.sha256(data).hexdigest();i=str(uuid.uuid4())
   ctx=ssl.create_default_context(cafile=str(cert))
   def send(auth=token,mime='video/mp4',sha=h,body=data):
    c=http.client.HTTPSConnection('localhost',srv.server_port,context=ctx,timeout=10)
    c.request('POST','/v1/video',body,{'Authorization':'Bearer '+auth,'Content-Type':mime,'X-Photo-ID':i,'X-Photo-SHA256':sha,'X-Photo-Mode':'mock'})
    res=c.getresponse(); val=(res.status,json.loads(res.read()));c.close();return val
   try:
    self.assertEqual(send(auth='wrong',body=data[:12])[0],401)
    self.assertEqual(send(mime='image/jpeg',body=data[:12])[0],415)
    self.assertEqual(send(sha='0'*64)[0],422)
    code,ack=send();self.assertEqual(code,201);self.assertEqual(ack['sha256'],h)
    self.assertEqual(send()[0],200)
    self.assertEqual((box.dest/(i+'.mp4')).read_bytes(),data)
   finally:srv.shutdown();srv.server_close()
 def test_import_worker_video(self):
  with tempfile.TemporaryDirectory() as d:
   p=pathlib.Path(d);(p/'inbox').mkdir()
   f=p/'inbox'/(str(uuid.uuid4())+'.mp4');f.write_bytes(b'fake video')
   calls=[]
   def runner(cmd,**kw): calls.append(cmd);return types.SimpleNamespace(returncode=0)
   self.assertEqual(cycle(p,'synthetic-runner',runner)['imported'],1)
   self.assertEqual(cycle(p,'synthetic-runner',runner)['imported'],0)
   self.assertEqual(len(calls),1)
if __name__=='__main__':unittest.main()
