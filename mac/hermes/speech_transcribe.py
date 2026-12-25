"""Local speech path extracted from the user's LeeOS Hermes bridge, anonymized.
Use only with owner-supplied recordings and local model; never called on import.
"""
import array, json, math, os, pathlib, secrets, subprocess, sys, tempfile, urllib.request, wave
WHISPER=pathlib.Path(os.environ.get("LEEOS_WHISPER_MODEL","/path/to/models/whisper.bin"))
FFMPEG=os.environ.get("LEEOS_FFMPEG","ffmpeg")
WHISPER_CLI=os.environ.get("LEEOS_WHISPER_CLI","whisper-cli")

def transcribe(audio):
    if not WHISPER.is_file() or not 1024<=len(audio)<=96*1024:raise ValueError('Invalid voice payload or model unavailable')
    with tempfile.TemporaryDirectory(prefix='leeos-voice-') as dirname:
        d=pathlib.Path(dirname);src=d/'question.m4a';wav=d/'speech.wav';out=d/'transcript'
        src.write_bytes(audio);src.chmod(0o600)
        convert=subprocess.run([FFMPEG,'-nostdin','-hide_banner','-loglevel','error','-y','-i',str(src),'-t','15','-ac','1','-ar','16000','-c:a','pcm_s16le',str(wav)],stdin=subprocess.DEVNULL,capture_output=True,timeout=20)
        if convert.returncode!=0:raise ValueError('Unsupported recording')
        with wave.open(str(wav),'rb') as f:
            if f.getnchannels()!=1 or f.getsampwidth()!=2 or f.getframerate()!=16000 or not 4000<=f.getnframes()<=240000:raise ValueError('Invalid decoded audio')
            samples=array.array('h',f.readframes(f.getnframes()))
            if sys.byteorder!='little':samples.byteswap()
            if math.sqrt(sum(x*x for x in samples)/max(1,len(samples)))<65:raise ValueError('No audible speech')
        transcript=''
        try:
            boundary='leeos'+secrets.token_hex(16)
            body=(('--'+boundary+'\r\nContent-Disposition: form-data; name="file"; filename="question.wav"\r\nContent-Type: audio/wav\r\n\r\n').encode()+wav.read_bytes()+('\r\n--'+boundary+'\r\nContent-Disposition: form-data; name="response_format"\r\n\r\njson\r\n--'+boundary+'--\r\n').encode())
            req=urllib.request.Request('http://127.0.0.1:8767/inference',data=body,headers={'Content-Type':'multipart/form-data; boundary='+boundary})
            opener=urllib.request.build_opener(urllib.request.ProxyHandler({}))
            with opener.open(req,timeout=20) as response:
                transcript=str(json.loads(response.read(16000))['text']).strip()
        except Exception:
            r=subprocess.run([WHISPER_CLI,'-m',str(WHISPER),'-f',str(wav),'-l','zh','--prompt','以下是台灣繁體中文的日常提問。','-t','4','-nt','-np','-otxt','-of',str(out)],stdin=subprocess.DEVNULL,capture_output=True,timeout=60)
            txt=out.with_suffix('.txt')
            if r.returncode!=0 or not txt.exists():raise ValueError('Local speech recognizer failed')
            transcript=txt.read_text().strip()
        if not transcript or len(transcript)>500:raise ValueError('Unclear or oversized speech')
        return transcript
