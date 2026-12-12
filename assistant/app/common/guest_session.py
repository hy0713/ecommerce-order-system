"""游客会话 capability：知道会话 ID 不能代替持有随机签名凭证。"""
import hashlib
import hmac
import secrets
import time

from fastapi import HTTPException

from app.config import get_settings

_secret = (get_settings().guest_token_secret or secrets.token_urlsafe(48)).encode()
TOKEN_TTL = 24 * 60 * 60


def issue_token(session_id: int) -> str:
    expires = int(time.time()) + TOKEN_TTL
    nonce = secrets.token_hex(16)
    message = f"{session_id}:{expires}:{nonce}"
    signature = hmac.new(_secret, message.encode(), hashlib.sha256).hexdigest()
    return f"{expires}.{nonce}.{signature}"


def require_token(session_id: int, token: str | None) -> None:
    try:
        expires, nonce, signature = (token or "").split(".")
        message = f"{session_id}:{expires}:{nonce}"
        expected = hmac.new(_secret, message.encode(), hashlib.sha256).hexdigest()
        valid = int(expires) > time.time() and hmac.compare_digest(signature, expected)
    except (ValueError, TypeError):
        valid = False
    if not valid:
        raise HTTPException(status_code=403, detail="游客会话凭证无效或已过期，请新建会话")
