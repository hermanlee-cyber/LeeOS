import json,tempfile,unittest,sqlite3
from pathlib import Path
from urllib.request import Request,urlopen
from urllib.parse import urlencode
from urllib.error import HTTPError
from mock_hud_protocol import MockStore,serve_mock,MOCK_SCOPES,SUBSCRIBER

A,B=MOCK_SCOPES
class TestProtocol(unittest.TestCase):
    def setUp(self):
        self.dir=tempfile.TemporaryDirectory()
        self.path=Path(self.dir.name)/"fake.sqlite3"
        self.store=MockStore(self.path)
        self.start()
    def start(self):
        self.server,self.thread=serve_mock(self.store)
        self.url="http://127.0.0.1:"+str(self.server.server_address[1])
    def stop(self):
        self.server.shutdown();self.server.server_close();self.thread.join()
    def tearDown(self): self.stop();self.dir.cleanup()
    def call(self,path,body=None):
        request=Request(self.url+path,data=None if body is None else json.dumps(body).encode(),headers={"Content-Type":"application/json"})
        try:
            with urlopen(request,timeout=2) as response: return response.status,json.load(response)
        except HTTPError as e:
            with e: return e.code,json.load(e)
    def sub(self,scope=A):return self.call("/v1/mock/hud/subscribe",{"mock":True,"conversation_id":scope,"subscriber_id":SUBSCRIBER})
    def pull(self,cursor,scope=A):return self.call("/v1/mock/hud/events?"+urlencode({"conversation_id":scope,"subscriber_id":SUBSCRIBER,"cursor":cursor}))
    def ack(self,e,scope=A):return self.call("/v1/mock/hud/ack",{"mock":True,"conversation_id":scope,"subscriber_id":SUBSCRIBER,"event_id":e["event_id"],"seq":e["seq"],"cursor":e["cursor"]})
    def test_live_watermark_no_replay(self):
        self.store.publish(A,"[MOCK] before subscription",1000)
        _,s=self.sub();self.assertEqual(s["ack_seq"],1)
        self.assertEqual(self.pull(s["cursor"])[1]["events"],[])
    def test_offline_reconnect_and_server_restart(self):
        _,s=self.sub(); old=s["cursor"]
        e1=self.store.publish(A,"[MOCK] while offline 1",1000)
        e2=self.store.publish(A,"[MOCK] while offline 2",721000)
        self.stop();self.store=MockStore(self.path);self.start()
        self.assertEqual(self.sub()[1]["cursor"],old)
        events=self.pull(old)[1]["events"];self.assertEqual(events,[e1,e2])
        self.assertEqual(self.ack(e1)[1]["ack_seq"],1)
        self.assertEqual(self.ack(e2)[1]["ack_seq"],2)
        self.assertEqual(self.pull(self.sub()[1]["cursor"])[1]["events"],[])
    def test_lost_ack_duplicate_and_no_redisplay(self):
        _,s=self.sub(); e=self.store.publish(A,"[MOCK] single notification",1000)
        self.assertEqual(self.pull(s["cursor"])[1]["events"],[e])
        # Persist local receipt before display; if ACK not sent, server redelivers.
        checkpoint=Path(self.dir.name)/"mock-client.sqlite3"
        with sqlite3.connect(checkpoint) as client:
            client.execute("CREATE TABLE seen(scope TEXT,event_id TEXT,PRIMARY KEY(scope,event_id))")
            client.execute("INSERT INTO seen VALUES(?,?)",(A,e["event_id"]))
        shown=[e["event_id"]]
        # Close and reopen the persistent checkpoint, emulating client process restart.
        retry=self.pull(self.sub()[1]["cursor"])[1]["events"]
        with sqlite3.connect(checkpoint) as client:
            for event in retry:
                seen=client.execute("SELECT 1 FROM seen WHERE scope=? AND event_id=?",(A,event["event_id"])).fetchone()
                if seen is None:shown.append(event["event_id"])
                self.assertEqual(self.ack(event)[0],200)
        self.assertEqual(len(shown),1)
        _,dupe=self.ack(e);self.assertTrue(dupe["duplicate"]);self.assertEqual(dupe["ack_seq"],1)
    def test_cross_conversation_and_gap(self):
        _,a=self.sub(A);_,b=self.sub(B)
        e=self.store.publish(A,"[MOCK] A only",1000)
        other=self.store.publish(B,"[MOCK] B only",1100)
        self.assertEqual(self.pull(a["cursor"])[1]["events"],[e])
        self.assertEqual(self.pull(b["cursor"],B)[1]["events"],[other])
        self.assertEqual(self.pull(a["cursor"],B)[0],409)
        self.assertEqual(self.ack(e,B)[0],409)
        e2=self.store.publish(A,"[MOCK] next",1200);self.pull(a["cursor"])
        self.assertEqual(self.ack(e2)[0],409)
        self.assertEqual(self.ack(e)[0],200);self.assertEqual(self.ack(e2)[0],200)
    def test_mock_only_no_production(self):
        self.assertEqual(self.sub("real-conversation")[0],409)
        with self.assertRaises(Exception):self.store.publish(A,"not marked mock",1000)
        self.assertEqual(self.call("/v1/mock/hud/publish",{"mock":True})[0],409)
if __name__=="__main__":unittest.main(verbosity=2)
