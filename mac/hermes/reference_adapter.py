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
