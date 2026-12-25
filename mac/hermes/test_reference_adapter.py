import unittest,uuid
from reference_adapter import answer
class Test(unittest.TestCase):
    def test_mock(self):
        r=answer({"id":str(uuid.uuid4()),"prompt":"Hello"})
        self.assertEqual(r["provider"],"mock")
    def test_callback(self):
        r=answer({"id":str(uuid.uuid4()),"prompt":"Hello"},lambda text:"synthetic "+text)
        self.assertEqual(r["provider"],"hermes")
        self.assertEqual(r["answer"],"synthetic Hello")
    def test_invalid(self):
        with self.assertRaises(ValueError):answer({"id":"bad","prompt":"Hi"})
if __name__=="__main__":unittest.main()
