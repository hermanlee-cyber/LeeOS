import pathlib,tempfile,types,unittest,uuid
from photos_worker import cycle
class TestLedger(unittest.TestCase):
    def test_once_and_uncertain(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);(p/'inbox').mkdir()
            f=p/'inbox'/(str(uuid.uuid4())+'.jpg');f.write_bytes(b'fake')
            calls=[]
            def runner(cmd,**kw):calls.append(cmd);return types.SimpleNamespace(returncode=0)
            self.assertEqual(cycle(p,'synthetic-runner',runner)['imported'],1)
            self.assertEqual(cycle(p,'synthetic-runner',runner)['imported'],0)
            self.assertEqual(len(calls),1)
            g=p/'inbox'/(str(uuid.uuid4())+'.jpg');g.write_bytes(b'mock')
            def unknown(cmd,**kw):calls.append(cmd);return types.SimpleNamespace(returncode=4)
            self.assertEqual(cycle(p,'synthetic-runner',unknown)['pending_review'],1)
            self.assertEqual(cycle(p,'synthetic-runner',unknown)['pending_review'],1)
            self.assertEqual(len(calls),2)
if __name__=='__main__':unittest.main()
