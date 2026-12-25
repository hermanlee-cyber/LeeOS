"""Synthetic-only HUD event contract. No real account, message, credential, or production access."""
from __future__ import annotations
import json, sqlite3, uuid, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

MOCK_SCOPES = ("MOCK-CONVERSATION-A", "MOCK-CONVERSATION-B")
SUBSCRIBER = "MOCK-EYE-ONLY"
class ProtocolError(Exception):
    pass

class MockStore:
    def __init__(self, path):
        self.path=path
        with sqlite3.connect(path) as db:
            db.executescript("""CREATE TABLE IF NOT EXISTS event(scope TEXT, seq INTEGER, event_id TEXT UNIQUE, created_ms INTEGER, text TEXT, PRIMARY KEY(scope,seq));
            CREATE TABLE IF NOT EXISTS sub(scope TEXT, subscriber TEXT, ack INTEGER, delivered INTEGER, PRIMARY KEY(scope,subscriber));""")
    @staticmethod
    def guard(scope,subscriber=SUBSCRIBER):
        if scope not in MOCK_SCOPES or subscriber!=SUBSCRIBER: raise ProtocolError("mock_scope_only")
    @staticmethod
    def cursor(scope,seq): return f"MOCK:{scope}:{seq}"
    def decode(self,scope,cursor):
        prefix=f"MOCK:{scope}:"
        if not isinstance(cursor,str) or not cursor.startswith(prefix): raise ProtocolError("wrong_cursor_scope")
        v=cursor[len(prefix):]
        if not v.isdecimal(): raise ProtocolError("invalid_cursor")
        return int(v)
    def publish(self,scope,label,created_ms):
        self.guard(scope)
        if not isinstance(label,str) or not label.startswith("[MOCK] ") or len(label)>4000: raise ProtocolError("synthetic_only")
        with sqlite3.connect(self.path) as db:
            db.execute("BEGIN IMMEDIATE")
            seq=db.execute("SELECT COALESCE(MAX(seq),0)+1 FROM event WHERE scope=?",(scope,)).fetchone()[0]
            event_id="MOCK-"+str(uuid.uuid4())
            db.execute("INSERT INTO event VALUES(?,?,?,?,?)",(scope,seq,event_id,created_ms,label))
        return self.event(scope,seq,event_id,created_ms,label)
    def event(self,scope,seq,event_id,created_ms,text):
        return {"mock":True,"conversation_id":scope,"event_id":event_id,"seq":seq,"cursor":self.cursor(scope,seq),"created_ms":created_ms,"text":text}
    def subscribe(self,scope,subscriber):
        self.guard(scope,subscriber)
        with sqlite3.connect(self.path) as db:
            db.execute("BEGIN IMMEDIATE")
            latest=db.execute("SELECT COALESCE(MAX(seq),0) FROM event WHERE scope=?",(scope,)).fetchone()[0]
            db.execute("INSERT OR IGNORE INTO sub VALUES(?,?,?,?)",(scope,subscriber,latest,latest))
            ack=db.execute("SELECT ack FROM sub WHERE scope=? AND subscriber=?",(scope,subscriber)).fetchone()[0]
        return {"mock":True,"conversation_id":scope,"subscriber_id":subscriber,"cursor":self.cursor(scope,ack),"ack_seq":ack,"latest_seq":latest}
    def pull(self,scope,subscriber,cursor,limit=10):
        self.guard(scope,subscriber)
        after=self.decode(scope,cursor)
        if not 1<=limit<=50: raise ProtocolError("invalid_limit")
        with sqlite3.connect(self.path) as db:
            db.execute("BEGIN IMMEDIATE")
            state=db.execute("SELECT ack,delivered FROM sub WHERE scope=? AND subscriber=?",(scope,subscriber)).fetchone()
            if state is None: raise ProtocolError("not_subscribed")
            ack,delivered=state
            if after!=ack: raise ProtocolError("use_confirmed_ack_cursor")
            data=db.execute("SELECT seq,event_id,created_ms,text FROM event WHERE scope=? AND seq>? ORDER BY seq LIMIT ?",(scope,after,limit)).fetchall()
            if data: db.execute("UPDATE sub SET delivered=MAX(delivered,?) WHERE scope=? AND subscriber=?",(data[-1][0],scope,subscriber))
        events=[self.event(scope,*row) for row in data]
        return {"mock":True,"conversation_id":scope,"events":events,"next_cursor":self.cursor(scope,data[-1][0] if data else after)}
    def ack(self,scope,subscriber,event_id,seq,cursor):
        self.guard(scope,subscriber)
        if not isinstance(seq,int) or isinstance(seq,bool) or self.decode(scope,cursor)!=seq: raise ProtocolError("invalid_ack")
        with sqlite3.connect(self.path) as db:
            db.execute("BEGIN IMMEDIATE")
            state=db.execute("SELECT ack,delivered FROM sub WHERE scope=? AND subscriber=?",(scope,subscriber)).fetchone()
            event=db.execute("SELECT event_id FROM event WHERE scope=? AND seq=?",(scope,seq)).fetchone()
            if state is None or event is None or event[0]!=event_id: raise ProtocolError("unknown_event")
            ack,delivered=state
            if seq>delivered or seq>ack+1: raise ProtocolError("ack_out_of_order_or_not_delivered")
            duplicate=seq<=ack
            if not duplicate:
                db.execute("UPDATE sub SET ack=? WHERE scope=? AND subscriber=?",(seq,scope,subscriber)); ack=seq
        return {"mock":True,"conversation_id":scope,"ack_seq":ack,"cursor":self.cursor(scope,ack),"duplicate":duplicate}

def serve_mock(store):
    """Ephemeral loopback port; caller must close. No publish route exposed."""
    class Handler(BaseHTTPRequestHandler):
        def log_message(self,*args): pass
        def reply(self,code,value):
            data=json.dumps(value,ensure_ascii=False).encode()
            self.send_response(code);self.send_header("Content-Type","application/json");self.send_header("Content-Length",str(len(data)));self.end_headers();self.wfile.write(data)
        def do_GET(self):
            try:
                u=urlparse(self.path); q=parse_qs(u.query)
                if u.path!="/v1/mock/hud/events": return self.reply(404,{"mock":True,"error":"not_found"})
                value=store.pull(q["conversation_id"][0],q["subscriber_id"][0],q["cursor"][0],int(q.get("limit",["10"])[0]))
                self.reply(200,value)
            except (ProtocolError,KeyError,ValueError,IndexError) as e: self.reply(409,{"mock":True,"error":str(e)})
        def do_POST(self):
            try:
                n=int(self.headers.get("Content-Length","0"))
                if not 1<=n<=16384: raise ProtocolError("invalid_body")
                x=json.loads(self.rfile.read(n))
                if not isinstance(x,dict) or x.get("mock") is not True: raise ProtocolError("synthetic_only")
                scope=x["conversation_id"];subscriber=x["subscriber_id"]
                if self.path=="/v1/mock/hud/subscribe": v=store.subscribe(scope,subscriber)
                elif self.path=="/v1/mock/hud/ack": v=store.ack(scope,subscriber,x["event_id"],x["seq"],x["cursor"])
                else: return self.reply(404,{"mock":True,"error":"not_found"})
                self.reply(200,v)
            except (ProtocolError,KeyError,ValueError,TypeError) as e: self.reply(409,{"mock":True,"error":str(e)})
    server=ThreadingHTTPServer(("127.0.0.1",0),Handler)
    thread=threading.Thread(target=server.serve_forever,daemon=True);thread.start()
    return server,thread
