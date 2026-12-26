import unittest,unittest.mock
# Synthetic policy tests only: never load a real owner CA or perform network I/O.
with unittest.mock.patch("ssl.create_default_context"):
 import voice_entry as v
class Test(unittest.TestCase):
 def setUp(self):
  v.handoff_expires=0
  v.handoff_last=-100
 def test_one_shot(self):
  with unittest.mock.patch.object(v.time,"monotonic",return_value=100):
   self.assertTrue(v.offer_handoff())
   self.assertFalse(v.offer_handoff())
   self.assertTrue(v.claim_handoff())
   self.assertFalse(v.claim_handoff())
   self.assertFalse(v.offer_handoff())
 def test_expiry(self):
  with unittest.mock.patch.object(v.time,"monotonic",return_value=100):
   self.assertTrue(v.offer_handoff())
  with unittest.mock.patch.object(v.time,"monotonic",return_value=108):
   self.assertFalse(v.claim_handoff())
   self.assertTrue(v.offer_handoff())
if __name__=="__main__": unittest.main()
