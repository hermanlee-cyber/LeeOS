"""Owner-enabled add-only importer; test/mock inbox is never considered."""
import argparse,hashlib,os,pathlib,sqlite3,subprocess,time,shutil,tempfile,types
from photo_inbox import ROOT,REAL_INBOX,ID,private_dir
def app_runner(cmd,**kw):
    # Launch via normal LaunchServices so the add-only grant belongs to the signed app,
    # rather than the invoking terminal/Python process. Read only fixed completion text.
    executable=pathlib.Path(cmd[0]);app=executable.parents[2]
    if app.suffix!='.app' or cmd[1]!='import-one' or len(cmd)!=3:raise ValueError('unexpected helper')
    with tempfile.TemporaryDirectory(prefix='leeos-photo-result-') as name:
        p=pathlib.Path(name);output=p/'result';error=p/'error'
        r=subprocess.run(['/usr/bin/open','-n','-g','--stdout',str(output),'--stderr',str(error),str(app),'--args',*cmd[1:]],capture_output=True,timeout=10)
        deadline=time.monotonic()+60
        while time.monotonic()<deadline:
            data=output.read_text(errors='replace').strip() if output.exists() else ''
            if data=='Photos saved':return types.SimpleNamespace(returncode=0)
            if data=='Add-only authorization required':return types.SimpleNamespace(returncode=3)
            if data in ('Not a verified real inbox JPEG','Not a verified real inbox media file'):return types.SimpleNamespace(returncode=2)
            if data=='Photos import uncertain/failure; keep original':return types.SimpleNamespace(returncode=4)
            if r.returncode and not data:raise OSError('app launch failed')
            time.sleep(0.25)
        raise subprocess.TimeoutExpired('photo app result',60)
def cycle(p,helper,runner=subprocess.run,box=None):
    box=pathlib.Path(box) if box is not None else pathlib.Path(p)/'inbox'; db=pathlib.Path(p)/'import-ledger.sqlite3'
    if box.is_symlink() or not box.is_dir() or db.is_symlink():raise ValueError('real private inbox only')
    c=sqlite3.connect(db);c.execute("PRAGMA journal_mode=WAL");c.execute("PRAGMA synchronous=FULL")
    c.execute("CREATE TABLE IF NOT EXISTS imports (id TEXT PRIMARY KEY, digest TEXT NOT NULL, state TEXT NOT NULL)");c.commit()
    counts={'imported':0,'pending_review':0,'authorization_required':0}
    try:
        for f in sorted([*box.glob('*.jpg'),*box.glob('*.mp4')]):
            if f.is_symlink() or not f.is_file() or not ID.fullmatch(f.stem):continue
            with f.open('rb') as media: digest=hashlib.file_digest(media,'sha256').hexdigest()
            # Claim before Photos side-effect. A crash after claim is flagged for review, not retried blindly.
            c.execute('BEGIN IMMEDIATE')
            old=c.execute('SELECT digest,state FROM imports WHERE id=?',(f.stem,)).fetchone()
            if old:
                c.commit()
                if old[0]!=digest or old[1] in ('importing','review'):counts['pending_review']+=1
                continue
            c.execute('INSERT INTO imports VALUES(?,?,?)',(f.stem,digest,'importing'));c.commit()
            try:r=runner([str(helper),'import-one',str(f)],capture_output=True,timeout=70)
            except (OSError,subprocess.TimeoutExpired):
                c.execute('UPDATE imports SET state=? WHERE id=?',('review',f.stem));c.commit();counts['pending_review']+=1;continue
            if r.returncode==3: # explicit add-only preflight denied, no import performed
                c.execute('DELETE FROM imports WHERE id=?',(f.stem,));c.commit();counts['authorization_required']+=1;break
            state='imported' if r.returncode==0 else 'review'
            c.execute('UPDATE imports SET state=? WHERE id=?',(state,f.stem));c.commit()
            counts['imported' if state=='imported' else 'pending_review']+=1
        return counts
    finally:c.close()
if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--once',action='store_true');a=parser.parse_args()
    os.umask(0o077)
    real=private_dir(ROOT/'real')
    helper=pathlib.Path(__file__).parent/'out/LeeOS Photo Import.app/Contents/MacOS/LeeOSPhotoImport'
    if not helper.is_file():raise SystemExit('Build helper first')
    previous=None
    while True:
        if not os.path.ismount('/path/to/private') or not REAL_INBOX.is_dir() or shutil.disk_usage(pathlib.Path.home()).free < 3*1024**3:
            if a.once:break
            time.sleep(30);continue
        result=cycle(real,helper,runner=app_runner,box=REAL_INBOX)
        if any(result.values()) and result!=previous: print(result,flush=True)
        previous=result
        if a.once:break
        time.sleep(5)
