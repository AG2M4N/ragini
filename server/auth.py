"""
auth.py — Authentication for Ragini Diagnostic backend.

Two parallel auth schemes:
  - JWT (users)   → web + mobile app login
  - API keys      → agent PCs (the 3 reception machines)

Password hashing : bcrypt (passlib)
Token signing    : HS256 with secret from config
Access token TTL : 1 hour
Refresh token TTL: 30 days

Roles: owner, staff
  - owner → unrestricted
  - staff → records, reports, contact details; no config/backup/user mgmt
  - agent → ingest-only endpoints (separate key auth, never a JWT)
"""

import hashlib
import secrets
from datetime import datetime, timedelta, timezone
from typing import Literal

from fastapi import Depends, HTTPException, Request, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from jose import JWTError, jwt
from passlib.context import CryptContext

import db as _db

# ── Configuration (set once at startup) ───────────────────────────────────────
_CONFIG: dict = {}


def init_auth(jwt_secret: str, db_path: str) -> None:
    """Called once from server.py during startup."""
    _CONFIG["jwt_secret"] = jwt_secret
    _CONFIG["db_path"]    = db_path


# ── Password hashing ──────────────────────────────────────────────────────────

_pwd_ctx = CryptContext(schemes=["bcrypt"], deprecated="auto")


def hash_password(password: str) -> str:
    return _pwd_ctx.hash(password)


def verify_password(password: str, password_hash: str) -> bool:
    try:
        return _pwd_ctx.verify(password, password_hash)
    except Exception:
        return False


# ── API key helpers (agents) ──────────────────────────────────────────────────

def generate_api_key() -> str:
    """Returns a fresh random API key (give this to the agent PC once)."""
    return "rk_" + secrets.token_urlsafe(32)


def hash_api_key(key: str) -> str:
    """API keys are hashed with SHA-256 (fast, not for passwords)."""
    return hashlib.sha256(key.encode()).hexdigest()


def verify_api_key(key: str, key_hash: str) -> bool:
    return hashlib.sha256(key.encode()).hexdigest() == key_hash


# ── JWT tokens ────────────────────────────────────────────────────────────────

ACCESS_TTL_MINUTES = 60
REFRESH_TTL_DAYS   = 30


def _now_utc() -> datetime:
    return datetime.now(timezone.utc)


def new_session_id() -> str:
    """A fresh single-session id. Embedded in access tokens; rotating it on the
    user record invalidates every token issued for the previous device."""
    return secrets.token_urlsafe(16)


def create_access_token(user_id: int, username: str, role: str,
                        session_id: str) -> str:
    payload = {
        "sub":      str(user_id),
        "username": username,
        "role":     role,
        "sid":      session_id,
        "type":     "access",
        "iat":      _now_utc(),
        "exp":      _now_utc() + timedelta(minutes=ACCESS_TTL_MINUTES),
    }
    return jwt.encode(payload, _CONFIG["jwt_secret"], algorithm="HS256")


def create_refresh_token(user_id: int) -> tuple[str, str, datetime]:
    """Returns (token, token_hash, expires_at)."""
    token = "rt_" + secrets.token_urlsafe(48)
    token_hash = hashlib.sha256(token.encode()).hexdigest()
    expires_at = _now_utc() + timedelta(days=REFRESH_TTL_DAYS)
    return token, token_hash, expires_at


def hash_refresh_token(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


def decode_access_token(token: str) -> dict | None:
    try:
        payload = jwt.decode(token, _CONFIG["jwt_secret"], algorithms=["HS256"])
        if payload.get("type") != "access":
            return None
        return payload
    except JWTError:
        return None


# ── FastAPI dependencies ──────────────────────────────────────────────────────

_bearer = HTTPBearer(auto_error=False)


async def get_current_user(
    request: Request,
    creds: HTTPAuthorizationCredentials | None = Depends(_bearer),
) -> dict:
    """Validates JWT, returns the user dict from DB.

    Raises 401 if missing/invalid/expired or user inactive.
    """
    if not creds or creds.scheme.lower() != "bearer":
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Authorization required",
            headers={"WWW-Authenticate": "Bearer"},
        )

    payload = decode_access_token(creds.credentials)
    if payload is None:
        raise HTTPException(401, "Invalid or expired token")

    user_id = int(payload["sub"])
    user = _db.get_user_by_id(_CONFIG["db_path"], user_id)
    if not user or not user.get("active"):
        raise HTTPException(401, "User inactive or not found")

    # Single-session check: the token's session id must match the user's current
    # one. A login from another device rotates session_id, so this device's token
    # stops working immediately. The distinct detail lets the client show a clear
    # "signed in elsewhere" message instead of a generic expiry.
    if not payload.get("sid") or payload.get("sid") != user.get("session_id"):
        raise HTTPException(401, "session_superseded")

    # Attach client IP for audit logging
    request.state.user = user
    request.state.client_ip = request.client.host if request.client else None
    return user


def require_role(*allowed: Literal["owner", "staff"]):
    """Dependency factory: require the user to have one of the given roles."""
    async def _check(user: dict = Depends(get_current_user)) -> dict:
        if user["role"] not in allowed:
            raise HTTPException(403, f"Requires role: {' or '.join(allowed)}")
        return user
    return _check


require_owner       = require_role("owner")
require_staff_or_up = require_role("owner", "staff")


# ── Agent API key dependency ──────────────────────────────────────────────────

async def require_agent(
    request: Request,
    creds: HTTPAuthorizationCredentials | None = Depends(_bearer),
) -> dict:
    """Validates an agent PC API key.

    Header format:  Authorization: Bearer <api_key>
    Plus required header:  X-Agent-Id: <agent_id>
    """
    if not creds or creds.scheme.lower() != "bearer":
        raise HTTPException(401, "API key required")

    agent_id = request.headers.get("X-Agent-Id")
    if not agent_id:
        raise HTTPException(400, "Missing X-Agent-Id header")

    record = _db.get_api_key_by_agent(_CONFIG["db_path"], agent_id)
    if not record:
        raise HTTPException(401, "Unknown agent")

    if not verify_api_key(creds.credentials, record["key_hash"]):
        raise HTTPException(401, "Invalid API key")

    # Update last-seen for monitoring
    client_ip = request.client.host if request.client else None
    _db.touch_api_key(_CONFIG["db_path"], agent_id, client_ip)

    request.state.agent_id = agent_id
    request.state.client_ip = client_ip
    return record
