import hashlib,http.client,pathlib,secrets,ssl,subprocess,tempfile,threading,unittest,uuid
from photo_inbox import Inbox,server
class Tests(unittest.TestCase):
    def test_transport(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);cert=p/'c';key=p/'k'
            subprocess.run(['openssl','req','-x509','-newkey','ec','-pkeyopt','ec_paramgen_curve:P-256','-nodes','-days','1','-subj','/CN=localhost','-addext','subjectAltName=DNS:localhost','-keyout',str(key),'-out',str(cert)],check=True,capture_output=True)
            token=secrets.token_hex(32);box=Inbox(p/'mock',token,'mock')
            srv=server(box,'127.0.0.1',0,cert,key);threading.Thread(target=srv.serve_forever,daemon=True).start()
            context=ssl.create_default_context(cafile=str(cert));body=b'\xff\xd8SYNTHETIC\xff\xd9';digest=hashlib.sha256(body).hexdigest();ident=str(uuid.uuid4())
            def send(mode='mock',auth=token,b=body,sha=digest,i=ident):
                c=http.client.HTTPSConnection('localhost',srv.server_port,context=context,timeout=5)
                c.request('POST','/v1/photo',b,{'Authorization':'Bearer '+auth,'Content-Type':'image/jpeg','X-Photo-ID':i,'X-Photo-SHA256':sha,'X-Photo-Mode':mode})
                r=c.getresponse();result=(r.status,__import__('json').loads(r.read()));c.close();return result
            try:
                self.assertEqual(send(auth='wrong')[0],401)
                self.assertEqual(send(mode='real')[0],403)
                self.assertEqual(send(sha='0'*64)[0],422)
                self.assertEqual(send(i='../bad')[0],400)
                code,ack=send();self.assertEqual(code,201);self.assertEqual(ack,{'stored':True,'duplicate':False,'id':ident,'sha256':digest,'mode':'mock'})
                # Restart durable inbox logic; lost ACK causes a byte-identical retry.
                box2=Inbox(p/'mock',token,'mock');self.assertEqual(box2.receive(ident,digest,body,'mock')[0],200)
                self.assertEqual(send()[0],200)
                other=b'\xff\xd8other\xff\xd9';self.assertEqual(send(b=other,sha=hashlib.sha256(other).hexdigest())[0],409)
                self.assertEqual((p/'mock'/f'{ident}.jpg').read_bytes(),body);self.assertEqual(len(list((p/'mock').glob('*.jpg'))),1)
                with self.assertRaises(ValueError):server(box,'0.0.0.0',0,cert,key)
            finally:srv.shutdown();srv.server_close()
if __name__=='__main__':unittest.main()
