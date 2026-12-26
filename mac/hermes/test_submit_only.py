import base64, hashlib, unittest, uuid
from reference_adapter import submit_slack_voice

class SubmitOnlyTests(unittest.TestCase):
    def setUp(self):
        audio=b"synthetic"*200
        self.request={"id":str(uuid.uuid4()),"slackOnly":True,
                      "audio":base64.b64encode(audio).decode(),
                      "sha256":hashlib.sha256(audio).hexdigest()}
    def test_success(self):
        calls=[]
        result=submit_slack_voice(self.request,lambda _: "MOCK",
                                  lambda x:calls.append(x) is None)
        self.assertEqual(calls,["MOCK"])
        self.assertTrue(result["submitted"])
        self.assertEqual(result["provider"],"max-relay-submitted")
    def test_send_failed(self):
        with self.assertRaises(RuntimeError):
            submit_slack_voice(self.request,lambda _: "MOCK",lambda _:False)
    def test_invalid_digest(self):
        self.request["sha256"]="0"*64
        with self.assertRaises(ValueError):
            submit_slack_voice(self.request,lambda _: "MOCK",lambda _:True)
    def test_transcription_failed(self):
        with self.assertRaises(ValueError):
            submit_slack_voice(self.request,lambda _: "",lambda _:True)
if __name__ == "__main__":unittest.main()
