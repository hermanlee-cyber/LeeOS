"""Safe standalone discussion adapter for the LeeOS/Hermes JSON contract.

Default is synthetic (never invokes a live assistant). A separately configured, owner-
approved HTTPS service can implement the provider. No desktop scraping, credentials,
command execution, or device access are provided here.
"""
from __future__ import annotations
from typing import Callable
import uuid
def normalized_prompt(request: dict) -> tuple[str,str]:
    if not isinstance(request,dict): raise ValueError("expected JSON object")
    ident=request.get("id")
    if not isinstance(ident,str): raise ValueError("id missing")
    uuid.UUID(ident)
    prompt=request.get("prompt")
    if not isinstance(prompt,str) or not 1<=len(prompt.strip())<=500:raise ValueError("bad prompt")
    return ident,prompt.strip()
def answer(request:dict, backend:Callable[[str],str]|None=None)->dict:
    ident,prompt=normalized_prompt(request)
    # Test fixtures never silently dispatch to production.
    if backend is None:return {"id":ident,"answer":"[MOCK] LeeOS request accepted","provider":"mock","model":"mock"}
    text=backend(prompt)
    if not isinstance(text,str) or not text.strip():raise ValueError("empty reply")
    return {"id":ident,"answer":text,"provider":"hermes","model":"configured"}


def submit_slack_voice(request: dict, transcribe: Callable[[bytes],str],
                       submit: Callable[[str],bool]) -> dict:
    """Reference submit-only contract. Call only after transport authentication.
    submit must confirm the configured local send action was issued, not a reply.
    No real backend is provided. Test backends must be explicit.
    HTTP status is assigned by the caller; errors must not map to success.
    """
    import base64, hashlib, hmac
    if not isinstance(request,dict) or request.get("slackOnly") is not True:
        raise ValueError("submit-only voice required")
    ident=request.get("id")
    if not isinstance(ident,str):raise ValueError("id missing")
    uuid.UUID(ident)
    raw=request.get("audio"); digest=request.get("sha256")
    if not isinstance(raw,str) or len(raw)>132000 or not isinstance(digest,str):
        raise ValueError("invalid recording")
    audio=base64.b64decode(raw,validate=True)
    if not 1024<=len(audio)<=96*1024 or not hmac.compare_digest(hashlib.sha256(audio).hexdigest(),digest):
        raise ValueError("invalid recording")
    text=transcribe(audio)
    if not isinstance(text,str) or not 1<=len(text.strip())<=500:
        raise ValueError("transcription failed")
    if submit(text.strip()) is not True:
        raise RuntimeError("send action not issued")
    return {"answer":"__LEE_MAX_SENT_SLACK__","provider":"max-relay-submitted",
            "model":"Max","submitted":True}
