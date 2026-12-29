"""
server.py — FastAPI backend for Ragini Diagnostic.

Endpoints
---------
GET  /records             List records (plaintext index; paginated)
GET  /records/{id}        Full decrypted patient record
GET  /stats               Aggregate revenue / due / today counts
POST /backup              Trigger an immediate backup
GET  /config              Current config (password excluded)
PUT  /config              Update runtime config (safe fields only)

Run (production)
----------------
  python server.py

Run (test / local macOS)
------------------------
  python server.py --test
  # Uses config.test.json, binds to 127.0.0.1, enables auto-reload.
  # All data goes to ./test_data/ — nothing touches production files.

  # Or via environment variable (works with plain uvicorn too):
  RAGINI_ENV=test uvicorn server:app --reload
"""

import json
import logging
import os
import secrets
import shutil
import subprocess
import sys
import tempfile
from contextlib import asynccontextmanager
from pathlib import Path

# When running as a PyInstaller bundle, switch the working directory to where
# the .exe lives so relative paths in config.json resolve correctly.
if getattr(sys, "frozen", False):
    os.chdir(Path(sys.executable).resolve().parent)

# Subcommand: bootstrap the first owner account, then exit.
# Exposed by ragini-server.exe --run-init-user (used by init-user.bat).
if "--run-init-user" in sys.argv:
    sys.argv = [a for a in sys.argv if a != "--run-init-user"]
    import runpy
    # When frozen, PyInstaller extracts data files into sys._MEIPASS.
    # In dev mode, init_user.py sits next to this file.
    candidates = []
    bundled = getattr(sys, "_MEIPASS", None)
    if bundled:
        candidates.append(Path(bundled) / "init_user.py")
    candidates.append(Path(__file__).resolve().parent / "init_user.py")
    candidates.append(Path("init_user.py"))
    for c in candidates:
        if c.exists():
            runpy.run_path(str(c), run_name="__main__")
            sys.exit(0)
    print("ERROR: init_user.py not found in any of:")
    for c in candidates:
        print(f"  - {c}")
    sys.exit(1)

import requests
from fastapi import Depends, FastAPI, File, Form, HTTPException, Query, Request, UploadFile
from fastapi.concurrency import run_in_threadpool
from fastapi.middleware.cors import CORSMiddleware
from fastapi.middleware.gzip import GZipMiddleware
from fastapi.responses import FileResponse, Response
from pydantic import BaseModel, Field

import auth as _auth
import backup as _backup
import db as _db

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s  %(levelname)-8s  %(name)s: %(message)s",
)
log = logging.getLogger(__name__)

# ── Mode detection (checked at import time so uvicorn picks it up too) ────────
import os as _os
TEST_MODE = "--test" in sys.argv or _os.environ.get("RAGINI_ENV", "").lower() == "test"

# ── Config ────────────────────────────────────────────────────────────────────

_CFG_PATH = Path("config.test.json" if TEST_MODE else "config.json")

_DEFAULTS: dict = {
    "db_password":   "changeme123",
    "db_path":       "./data/ragini.db",
    "salt_path":     "./data/ragini.salt",
    "backup_folder": "./data/backups",
    "report_storage":   "./data/report_storage",
    "pending_reports":  "./data/pending_reports",
    "mismatch_reports": "./data/mismatch_reports",
    "backup_time":   "02:00",
    "backup_keep":   30,
    "server_host":   "0.0.0.0",
    "server_port":   8000,
    "cors_origins":  ["http://localhost:3000"],
    "jwt_secret":    "",
    # Thermal printer agent: the reception PC physically wired to the POS80.
    # When staff tap "Print" on a bill, the server renders the receipt and POSTs
    # it to this URL (the agent's print listener). Leave blank to disable the
    # button. PREFER the PC's COMPUTER NAME over its IP — it is re-resolved each
    # print, so it survives DHCP IP changes. Example: "http://RAGINI-PRINTER:9180"
    # (an IP like "http://192.168.0.151:9180" also works but won't auto-track).
    # The token must match the agent's print_listener_token.
    "print_agent_url":   "",
    "print_agent_token": "",
    # Report printers — one entry per agent PC that has a document/A4 printer.
    # Staff pick which one from a dropdown; the server sends the RAW (un-branded)
    # report PDF to that agent's print listener (POST /print-report). Use the PC's
    # computer name in url so it survives IP changes. Each entry:
    #   {"label": "Front desk", "url": "http://RAGINI-PC1:9180", "token": "..."}
    "report_print_agents": [],
    # Folder holding the six branding PNGs the server stamps onto reports:
    # top_left.png, top_right.png, bottom_right.png, center.png, bottom_left.png,
    # right_margin.png. The branded copy is what staff view / share / send.
    "overlay_assets_dir": "./assets",
}

_TEST_DEFAULTS: dict = {
    "db_password":   "test123",
    "db_path":       "./data/ragini_test.db",
    "salt_path":     "./data/ragini_test.salt",
    "backup_folder": "./data/backups",
    "report_storage":   "./data/report_storage",
    "pending_reports":  "./data/pending_reports",
    "mismatch_reports": "./data/mismatch_reports",
    "backup_time":   "02:00",
    "backup_keep":   5,
    "server_host":   "127.0.0.1",
    "server_port":   8000,
    "cors_origins":  ["http://localhost:3000"],
    "jwt_secret":    "",
    "print_agent_url":   "",
    "print_agent_token": "",
    "report_print_agents": [],
    "overlay_assets_dir": "./assets",
}


def _data_dir_paths(base: str) -> dict:
    """The server's own data paths rooted under `base` (DB, salt, reports,
    backups). Network/asset paths (print agents, overlay assets) are NOT here —
    only the writable data the freeze taught us to keep off Program Files."""
    b = base.rstrip("/\\")
    return {
        "db_path":          f"{b}/ragini.db",
        "salt_path":        f"{b}/ragini.salt",
        "backup_folder":    f"{b}/backups",
        "report_storage":   f"{b}/report_storage",
        "pending_reports":  f"{b}/pending_reports",
        "mismatch_reports": f"{b}/mismatch_reports",
    }


def _choose_data_dir(default: str) -> str:
    """Decide where data lives on first run. In priority order:
      1. data_dir.txt next to the app (written by the installer's setup page)
      2. an interactive console prompt (manual / console launch)
      3. the default
    """
    ptr = Path("data_dir.txt")
    if ptr.exists():
        chosen = ptr.read_text(encoding="utf-8-sig").strip().strip('"')
        if chosen:
            return chosen
    try:
        interactive = bool(sys.stdin) and sys.stdin.isatty()
    except Exception:
        interactive = False
    if interactive:
        print("\n  Ragini Server — first-time setup")
        print("  Where should data (database, reports, backups) be stored?")
        print("  Use a LOCAL, writable folder — NOT Program Files and NOT a")
        print("  cloud-synced folder (OneDrive / Nextcloud / Google Drive).")
        print(f"  Press Enter for the default: {default}")
        try:
            resp = input("  Data folder: ").strip().strip('"')
        except EOFError:
            resp = ""
        if resp:
            return resp
    return default


def _load_config() -> dict:
    defaults = _TEST_DEFAULTS if TEST_MODE else _DEFAULTS
    if not _CFG_PATH.exists():
        new_cfg = dict(defaults)
        if not TEST_MODE:
            base = _choose_data_dir(default="./data")
            new_cfg.update(_data_dir_paths(base))
        _CFG_PATH.write_text(json.dumps(new_cfg, indent=2))
        if TEST_MODE:
            log.info("Created config.test.json with local macOS paths.")
        else:
            log.info("Created config.json (data dir → %s) — set db_password "
                     "before production use!", Path(new_cfg["db_path"]).parent)
        return new_cfg
    return json.loads(_CFG_PATH.read_text())


cfg     = _load_config()
_fernet = _db.get_fernet(cfg["db_password"], cfg["salt_path"])
_db.set_fernet(_fernet)   # used by audit-log encryption + migration on init_db

# Mirror logs to a rotating file in the data dir so the standalone monitor can
# tail them for errors. NSSM also captures stdout/stderr, but this is a stable
# path the monitor watches regardless of how the server was launched.
if not TEST_MODE:
    try:
        from logging.handlers import RotatingFileHandler as _RFH
        _log_file = Path(cfg["db_path"]).parent / "server.log"
        _log_file.parent.mkdir(parents=True, exist_ok=True)
        # 1 MB cap, 3 rotations → server.log never exceeds ~4 MB.
        _fh = _RFH(_log_file, maxBytes=1_000_000, backupCount=3, encoding="utf-8")
        _fh.setFormatter(logging.Formatter(
            "%(asctime)s  %(levelname)-8s  %(name)s: %(message)s"))

        # Keep the per-request uvicorn.access firehose OUT of server.log so the
        # file stays small and the monitor only tails meaningful events/errors.
        # (Access logs still go to the console / NSSM service-stdout.log.)
        class _NoAccessLog(logging.Filter):
            def filter(self, record: logging.LogRecord) -> bool:
                return not record.name.startswith("uvicorn.access")
        _fh.addFilter(_NoAccessLog())

        logging.getLogger().addHandler(_fh)
        log.info("Logging to %s", _log_file)
    except Exception:
        log.exception("Could not set up file logging")


# ── JWT secret bootstrap ──────────────────────────────────────────────────────
# Generated once on first run, then persisted in config so tokens survive restarts.
if not cfg.get("jwt_secret"):
    cfg["jwt_secret"] = secrets.token_urlsafe(64)
    _CFG_PATH.write_text(json.dumps(cfg, indent=2))
    log.info("Generated new JWT secret and saved to %s", _CFG_PATH)

_auth.init_auth(cfg["jwt_secret"], cfg["db_path"])


# ── App lifespan ──────────────────────────────────────────────────────────────

from apscheduler.schedulers.background import BackgroundScheduler as _Sched
_pending_sched: _Sched | None = None


@asynccontextmanager
async def lifespan(app: FastAPI):
    global _pending_sched
    log.info("Starting in %s mode", "TEST" if TEST_MODE else "PRODUCTION")
    _db.init_db(cfg["db_path"])
    _filled = _db.backfill_discount(cfg["db_path"], _fernet)
    if _filled:
        log.info("Backfilled discount for %d historical record(s)", _filled)
    _backup.start_scheduler(
        cfg["db_path"],
        cfg["salt_path"],
        cfg["backup_folder"],
        cfg["backup_time"],
        cfg["backup_keep"],
    )
    # Pending-report AUTO-retry is intentionally DISABLED. The owner decides when
    # to retry, from the app:
    #   • POST /reports/retry-pending       → re-attempt all pending at once
    #   • POST /reports/{pending_id}/retry  → re-attempt a single report
    # The old 5-minute background sweep was removed: one report on slow/locked
    # storage could overrun the sweep's time budget and stall agent ingests (the
    # ~11-minute stall seen on 2026-06-20). No timer now — manual retries only.
    _pending_sched = None
    log.info("Pending-report auto-retry DISABLED — owner triggers retries from the app")
    yield
    if _pending_sched and _pending_sched.running:
        _pending_sched.shutdown(wait=False)
    _backup.stop_scheduler()


app = FastAPI(title="Ragini Diagnostic Backend", version="1.0.0", lifespan=lifespan)


# ── Liveness / friendly root ──────────────────────────────────────────────────
# A visitor hitting the bare host (no path) gets a tiny JSON pointer to the
# real entry points instead of FastAPI's generic 404. The server is healthy if
# this returns 200.

@app.get("/", summary="Service health + entry points")
def root():
    return {
        "service": "Ragini Diagnostic Backend",
        "status":  "ok",
        "docs":    "/docs",
        "login":   "/auth/login",
    }


@app.get("/healthz", summary="Liveness probe")
def healthz():
    return {"status": "ok"}

app.add_middleware(
    CORSMiddleware,
    allow_origins=cfg.get("cors_origins", ["*"]),
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


# How long an idle connection stays open (uvicorn's default is 5 s). The phone apps
# refresh every few seconds; reconnecting each time costs an extra round trip.
KEEP_ALIVE_SECONDS = 75


class _GZipExceptPdfs(GZipMiddleware):
    """Record lists shrink to a fraction of their size, which is what makes the
    phone apps usable over a slow Tailscale relay. PDFs are already compressed."""

    async def __call__(self, scope, receive, send):
        if scope["type"] == "http" and scope["path"].endswith(("/report", "/bill.pdf")):
            await self.app(scope, receive, send)
        else:
            await super().__call__(scope, receive, send)


app.add_middleware(_GZipExceptPdfs, minimum_size=1000, compresslevel=5)


# ── Pydantic models ───────────────────────────────────────────────────────────

class LoginRequest(BaseModel):
    username: str
    password: str
    # Set True to sign out any other device this account is already logged in on
    # (the client sends this after the user confirms the "already signed in" popup).
    force: bool = False


class LoginResponse(BaseModel):
    access_token:  str
    refresh_token: str
    token_type:    str = "bearer"
    user: dict


class RefreshRequest(BaseModel):
    refresh_token: str


class CreateUserRequest(BaseModel):
    username:  str = Field(min_length=3, max_length=40)
    password:  str = Field(min_length=8, max_length=100)
    role:      str = Field(pattern="^(owner|staff)$")
    full_name: str | None = None


class UpdateUserRequest(BaseModel):
    role:      str | None = Field(default=None, pattern="^(owner|staff)$")
    full_name: str | None = None
    active:    bool | None = None
    password:  str | None = Field(default=None, min_length=8, max_length=100)


class ChangePasswordRequest(BaseModel):
    current_password: str
    new_password:     str = Field(min_length=8, max_length=100)


class SetRecoveryRequest(BaseModel):
    new_recovery_password: str = Field(min_length=12, max_length=200)
    current_password:      str       # owner re-confirms their own password


class RecoverRequest(BaseModel):
    username:          str
    recovery_password: str
    new_password:      str = Field(min_length=8, max_length=100)


class CreateAgentKeyRequest(BaseModel):
    agent_id:    str = Field(min_length=2, max_length=40)
    description: str | None = None


# ── Auth endpoints ────────────────────────────────────────────────────────────

@app.post("/auth/login", response_model=LoginResponse, summary="User login")
def login(body: LoginRequest, request: Request):
    user = _db.get_user_by_username(cfg["db_path"], body.username)
    if not user or not user.get("active"):
        _db.log_audit(
            cfg["db_path"], "system", body.username, body.username,
            "login_failed", details="unknown or inactive user",
            ip_address=request.client.host if request.client else None,
        )
        raise HTTPException(401, "Invalid credentials")

    if not _auth.verify_password(body.password, user["password_hash"]):
        _db.log_audit(
            cfg["db_path"], "system", body.username, body.username,
            "login_failed", details="wrong password",
            ip_address=request.client.host if request.client else None,
        )
        raise HTTPException(401, "Invalid credentials")

    # Single active session per account. If already signed in on another device
    # and the user hasn't confirmed, ask first (409). With force=True we proceed
    # and sign the other device out.
    if not body.force and _db.count_active_sessions(cfg["db_path"], user["id"]) > 0:
        raise HTTPException(
            status_code=409,
            detail={
                "code": "active_session",
                "message": ("This account is already signed in on another "
                            "device. Continue and sign that device out?"),
            },
        )

    # Rotate the session id (invalidates the other device's access token on its
    # next request) and revoke its refresh tokens (so it can't refresh back in).
    session_id = _auth.new_session_id()
    _db.revoke_all_user_tokens(cfg["db_path"], user["id"])
    _db.set_user_session(cfg["db_path"], user["id"], session_id)

    access  = _auth.create_access_token(
        user["id"], user["username"], user["role"], session_id)
    refresh, refresh_hash, expires_at = _auth.create_refresh_token(user["id"])
    _db.store_refresh_token(
        cfg["db_path"], user["id"], refresh_hash, expires_at.isoformat()
    )
    _db.touch_user_login(cfg["db_path"], user["id"])
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "login", details=("forced — signed out other device" if body.force else None),
        ip_address=request.client.host if request.client else None,
    )

    return {
        "access_token":  access,
        "refresh_token": refresh,
        "user": {
            "id":        user["id"],
            "username":  user["username"],
            "role":      user["role"],
            "full_name": user["full_name"],
        },
    }


@app.post("/auth/refresh", summary="Exchange refresh token for a new access token")
def refresh_token(body: RefreshRequest):
    token_hash = _auth.hash_refresh_token(body.refresh_token)
    stored = _db.get_refresh_token(cfg["db_path"], token_hash)
    if not stored:
        raise HTTPException(401, "Invalid or revoked refresh token")

    # Expiry check (stored as ISO string)
    from datetime import datetime, timezone
    expires_at = datetime.fromisoformat(stored["expires_at"])
    if datetime.now(timezone.utc) >= expires_at:
        _db.revoke_refresh_token(cfg["db_path"], token_hash)
        raise HTTPException(401, "Refresh token expired")

    user = _db.get_user_by_id(cfg["db_path"], stored["user_id"])
    if not user or not user.get("active"):
        raise HTTPException(401, "User inactive")
    # A live refresh token belongs to the current session; reissue under the
    # user's current session id. (No session id = legacy token → force re-login.)
    if not user.get("session_id"):
        _db.revoke_refresh_token(cfg["db_path"], token_hash)
        raise HTTPException(401, "session_superseded")

    access = _auth.create_access_token(
        user["id"], user["username"], user["role"], user["session_id"])
    return {"access_token": access, "token_type": "bearer"}


@app.post("/auth/logout", summary="Revoke current refresh token")
def logout(body: RefreshRequest, request: Request,
           user: dict = Depends(_auth.get_current_user)):
    token_hash = _auth.hash_refresh_token(body.refresh_token)
    _db.revoke_refresh_token(cfg["db_path"], token_hash)
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "logout", ip_address=request.client.host if request.client else None,
    )
    return {"status": "ok"}


@app.get("/auth/me", summary="Current user info")
def me(user: dict = Depends(_auth.get_current_user)):
    return {
        "id":            user["id"],
        "username":      user["username"],
        "role":          user["role"],
        "full_name":     user["full_name"],
        "last_login_at": user.get("last_login_at"),
    }


@app.post("/auth/change-password", summary="Change own password")
def change_password(
    body: ChangePasswordRequest,
    request: Request,
    user: dict = Depends(_auth.get_current_user),
):
    if not _auth.verify_password(body.current_password, user["password_hash"]):
        raise HTTPException(401, "Current password is incorrect")
    new_hash = _auth.hash_password(body.new_password)
    _db.update_user(cfg["db_path"], user["id"], password_hash=new_hash)
    _db.revoke_all_user_tokens(cfg["db_path"], user["id"])
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "change_password",
        ip_address=request.client.host if request.client else None,
    )
    return {"status": "ok", "message": "Password changed. Please log in again."}


# ── Recovery password (rescue / forgot-password) ──────────────────────────────

_RECOVERY_KEY = "recovery_password_hash"


@app.get("/auth/recovery-status",
         summary="Whether the system has a recovery password configured (public)")
def recovery_status():
    return {"configured": _db.get_setting(cfg["db_path"], _RECOVERY_KEY) is not None}


@app.post("/auth/set-recovery", summary="Set or update the recovery password (owner only)")
def set_recovery(
    body: SetRecoveryRequest,
    request: Request,
    user: dict = Depends(_auth.require_owner),
):
    # Owner must re-enter their own password to set/change the rescue password
    if not _auth.verify_password(body.current_password, user["password_hash"]):
        raise HTTPException(401, "Your current password is incorrect")

    _db.set_setting(
        cfg["db_path"], _RECOVERY_KEY,
        _auth.hash_password(body.new_recovery_password),
        updated_by=user["username"],
    )
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "set_recovery_password",
        ip_address=request.client.host if request.client else None,
    )
    return {"status": "ok",
            "message": "Recovery password saved. Keep it somewhere safe."}


@app.post("/auth/recover", summary="Reset your password using the recovery password (public)")
def recover_password(body: RecoverRequest, request: Request):
    stored = _db.get_setting(cfg["db_path"], _RECOVERY_KEY)
    if not stored:
        raise HTTPException(
            404,
            "Password recovery is not configured. Ask the owner to set it up, "
            "or use the CLI init_user.py to create a new account.",
        )

    user = _db.get_user_by_username(cfg["db_path"], body.username)
    # Always audit-log the attempt (success or fail) so we see brute-force attempts
    ip = request.client.host if request.client else None

    if not _auth.verify_password(body.recovery_password, stored):
        _db.log_audit(
            cfg["db_path"], "system", body.username, body.username,
            "recovery_failed", details="invalid recovery password",
            ip_address=ip,
        )
        # Don't reveal whether the username exists — uniform error
        raise HTTPException(401, "Invalid recovery password or username")

    if not user or not user.get("active"):
        _db.log_audit(
            cfg["db_path"], "system", body.username, body.username,
            "recovery_failed", details="unknown or inactive user",
            ip_address=ip,
        )
        raise HTTPException(401, "Invalid recovery password or username")

    _db.update_user(
        cfg["db_path"], user["id"],
        password_hash=_auth.hash_password(body.new_password),
    )
    # Force all sessions out — anything sitting around with the old creds dies
    _db.revoke_all_user_tokens(cfg["db_path"], user["id"])
    _db.log_audit(
        cfg["db_path"], "system", "recovery", body.username,
        "password_recovered", entity_type="user", entity_id=str(user["id"]),
        details=f"reset by recovery password from {ip or '?'}",
        ip_address=ip,
    )
    return {"status": "ok", "message": "Password reset. Please log in."}


# ── User management (owner only) ──────────────────────────────────────────────

@app.get("/users", summary="List all users (owner only)")
def list_users(user: dict = Depends(_auth.require_owner)):
    return _db.list_users(cfg["db_path"])


@app.post("/users", summary="Create a new user (owner only)")
def create_user(
    body: CreateUserRequest,
    request: Request,
    user: dict = Depends(_auth.require_owner),
):
    if _db.get_user_by_username(cfg["db_path"], body.username):
        raise HTTPException(409, "Username already taken")
    user_id = _db.create_user(
        cfg["db_path"], body.username,
        _auth.hash_password(body.password), body.role, body.full_name,
    )
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "create_user", entity_type="user", entity_id=str(user_id),
        details=f"created {body.username} ({body.role})",
        ip_address=request.client.host if request.client else None,
    )
    return {"id": user_id, "username": body.username, "role": body.role}


@app.put("/users/{user_id}", summary="Update a user (owner only)")
def update_user(
    user_id: int,
    body: UpdateUserRequest,
    request: Request,
    user: dict = Depends(_auth.require_owner),
):
    target = _db.get_user_by_id(cfg["db_path"], user_id)
    if not target:
        raise HTTPException(404, "User not found")
    updates = {}
    if body.role        is not None: updates["role"] = body.role
    if body.full_name   is not None: updates["full_name"] = body.full_name
    if body.active      is not None: updates["active"] = 1 if body.active else 0
    if body.password    is not None:
        updates["password_hash"] = _auth.hash_password(body.password)
        _db.revoke_all_user_tokens(cfg["db_path"], user_id)
    if not updates:
        return {"status": "ok", "message": "No changes"}
    _db.update_user(cfg["db_path"], user_id, **updates)
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "update_user", entity_type="user", entity_id=str(user_id),
        details=", ".join(updates.keys()),
        ip_address=request.client.host if request.client else None,
    )
    return {"status": "ok", "updated": list(updates.keys())}


# ── Agent API keys (owner only) ───────────────────────────────────────────────

@app.get("/agent-keys", summary="List agent API keys (owner only)")
def list_agent_keys(user: dict = Depends(_auth.require_owner)):
    return _db.list_api_keys(cfg["db_path"])


@app.delete("/agent-keys/{agent_id}", summary="Revoke an agent key (owner only)")
def revoke_agent_key(
    agent_id: str,
    request: Request,
    user: dict = Depends(_auth.require_owner),
):
    import sqlite3
    con = sqlite3.connect(cfg["db_path"], timeout=15)
    cur = con.execute(
        "UPDATE api_keys SET active = 0 WHERE agent_id = ?", (agent_id,),
    )
    con.commit()
    affected = cur.rowcount
    con.close()
    if affected == 0:
        raise HTTPException(404, "Agent ID not found")
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "revoke_agent_key", entity_type="agent", entity_id=agent_id,
        ip_address=request.client.host if request.client else None,
    )
    return {"status": "ok"}


@app.post("/agent-keys", summary="Generate a new agent API key (owner only)")
def create_agent_key(
    body: CreateAgentKeyRequest,
    request: Request,
    user: dict = Depends(_auth.require_owner),
):
    if _db.get_api_key_by_agent(cfg["db_path"], body.agent_id):
        raise HTTPException(409, "Agent ID already has an active key — revoke first")
    raw_key = _auth.generate_api_key()
    key_hash = _auth.hash_api_key(raw_key)
    _db.create_api_key(cfg["db_path"], body.agent_id, key_hash, body.description)
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "create_agent_key", entity_type="agent", entity_id=body.agent_id,
        ip_address=request.client.host if request.client else None,
    )
    # The plaintext key is only returned ONCE — store it on the agent immediately
    return {
        "agent_id":    body.agent_id,
        "api_key":     raw_key,
        "warning":     "Save this key now. It will not be shown again.",
    }


# ── Agent health / stuck items (owner only) ───────────────────────────────────

class CancelFailureRequest(BaseModel):
    item_type: str = Field(pattern="^(queue|booking_failed|report_failed)$")
    item_id:   str


@app.get("/agents/health", summary="All agents + their stuck/failed items (owner)")
def agents_health(user: dict = Depends(_auth.require_owner)):
    out = []
    for k in _db.list_api_keys(cfg["db_path"]):
        if not k.get("active", 1):
            continue
        h = _db.get_agent_health(cfg["db_path"], k["agent_id"])
        snap = json.loads(h["snapshot"]) if h else {}
        out.append({
            "agent_id":       k["agent_id"],
            "description":    k.get("description"),
            "last_seen_at":   k.get("last_seen_at"),
            "reported_at":    h["updated_at"] if h else None,
            "queue_failed":   snap.get("queue_failed", []),
            "booking_failed": snap.get("booking_failed", []),
            "report_failed":  snap.get("report_failed", []),
        })
    return out


@app.post("/agents/{agent_id}/failures/cancel",
          summary="Owner deletes a stuck item on an agent (stops it retrying)")
def cancel_agent_failure(
    agent_id: str,
    body: CancelFailureRequest,
    request: Request,
    user: dict = Depends(_auth.require_owner),
):
    if not _db.get_api_key_by_agent(cfg["db_path"], agent_id):
        raise HTTPException(404, "Unknown agent")
    _db.add_agent_cancellation(cfg["db_path"], agent_id, body.item_type, body.item_id)
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "cancel_agent_failure", entity_type="agent", entity_id=agent_id,
        details=f"{body.item_type}:{body.item_id}",
        ip_address=request.client.host if request.client else None,
    )
    return {"status": "queued"}


# ── Agent ingestion (API key auth) ────────────────────────────────────────────

class IngestBookingRequest(BaseModel):
    processed_at: str           # ISO 8601 timestamp from agent
    record_type:  str = Field(pattern="^(new|update)$")
    data:         dict          # parsed record from thermal_formatter


class AgentContactRequest(BaseModel):
    patient_id:           str
    date:                 str
    phone_number:         str | None = None
    whatsapp_flag:        bool | None = None
    expected_report_time: str | None = None


class ContactUpdateRequest(BaseModel):
    phone_number:         str | None = None
    whatsapp_flag:        bool | None = None
    expected_report_time: str | None = None


@app.get("/agent/ping", summary="Connectivity check for agent PCs")
def agent_ping(agent: dict = Depends(_auth.require_agent)):
    return {"status": "ok", "agent_id": agent["agent_id"]}


class AgentHealthRequest(BaseModel):
    queue_failed:   list[dict] = []   # outbound items still retrying to server
    booking_failed: list[dict] = []   # un-parseable bills in booking/failed
    report_failed:  list[dict] = []   # un-parseable reports in report/failed


@app.post("/agent/health", summary="Agent reports its stuck/failed items")
def agent_health(
    body: AgentHealthRequest,
    agent: dict = Depends(_auth.require_agent),
):
    aid = agent["agent_id"]
    snapshot = {
        "queue_failed":   body.queue_failed,
        "booking_failed": body.booking_failed,
        "report_failed":  body.report_failed,
    }
    _db.upsert_agent_health(cfg["db_path"], aid, json.dumps(snapshot))
    # Drop any cancellations the agent has already actioned (item gone from the
    # snapshot), then hand back the ones still outstanding for it to delete.
    alive = {("queue", str(it.get("id"))) for it in body.queue_failed}
    alive |= {("booking_failed", it.get("name")) for it in body.booking_failed}
    alive |= {("report_failed", it.get("name")) for it in body.report_failed}
    _db.prune_agent_cancellations(cfg["db_path"], aid, alive)
    return {"cancellations": _db.get_agent_cancellations(cfg["db_path"], aid)}


@app.post("/ingest/booking", summary="Agent ingests a parsed booking record")
def ingest_booking(
    body: IngestBookingRequest,
    request: Request,
    agent: dict = Depends(_auth.require_agent),
):
    try:
        record_id, action = _db.upsert_record(
            cfg["db_path"], _fernet, body.data,
            agent_id=agent["agent_id"],
            processed_at=body.processed_at,
        )
    except Exception as exc:
        log.exception("Ingest failed for agent %s", agent["agent_id"])
        raise HTTPException(500, f"Ingest error: {exc}")

    _db.log_audit(
        cfg["db_path"], "agent", agent["agent_id"], agent["agent_id"],
        f"ingest_{action}",
        entity_type="record", entity_id=str(record_id),
        details=(f"patient_id={body.data.get('patient_id')} "
                 f"serial={body.data.get('serial_no')} "
                 f"date={body.data.get('date')} "
                 f"processed_at={body.processed_at}"),
        ip_address=request.state.client_ip,
    )
    log.info(
        "Ingest %s id=%d agent=%s patient_id=%s serial=%s date=%s",
        action, record_id, agent["agent_id"],
        body.data.get("patient_id"), body.data.get("serial_no"),
        body.data.get("date"),
    )
    return {
        "record_id":     record_id,
        "action":        action,           # "inserted", "updated", or "stale"
        "processed_at":  body.processed_at,
    }


@app.post("/agent/contact", summary="Agent submits contact details from popup")
def agent_contact(
    body: AgentContactRequest,
    request: Request,
    agent: dict = Depends(_auth.require_agent),
):
    record_id = _db.get_record_id_by_patient(
        cfg["db_path"], body.patient_id, body.date
    )
    if not record_id:
        raise HTTPException(404, "No matching record for that patient_id + date")

    updated = _db.update_contact(
        cfg["db_path"], record_id,
        phone_number=body.phone_number,
        whatsapp_flag=body.whatsapp_flag,
        expected_report_time=body.expected_report_time,
        actor_name=agent["agent_id"],
    )
    if not updated:
        return {"status": "noop", "record_id": record_id}

    _db.log_audit(
        cfg["db_path"], "agent", agent["agent_id"], agent["agent_id"],
        "contact_added", entity_type="record", entity_id=str(record_id),
        details=(f"phone={body.phone_number} "
                 f"whatsapp={body.whatsapp_flag} "
                 f"report_time={body.expected_report_time}"),
        ip_address=request.state.client_ip,
    )
    log.info("Contact added id=%d agent=%s patient_id=%s",
             record_id, agent["agent_id"], body.patient_id)
    return {"status": "ok", "record_id": record_id}


@app.patch("/records/{record_id}/contact",
           summary="Update contact details from the app (staff/owner)")
def update_record_contact(
    record_id: int,
    body: ContactUpdateRequest,
    request: Request,
    user: dict = Depends(_auth.require_staff_or_up),
):
    rec_data = _db.get_record(cfg["db_path"], _fernet, record_id)
    if rec_data is None:
        raise HTTPException(404, "Record not found")

    updated = _db.update_contact(
        cfg["db_path"], record_id,
        phone_number=body.phone_number,
        whatsapp_flag=body.whatsapp_flag,
        expected_report_time=body.expected_report_time,
        actor_name=user["username"],
    )
    if not updated:
        return {"status": "noop"}

    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "contact_updated", entity_type="record", entity_id=str(record_id),
        details=(f"phone={body.phone_number} "
                 f"whatsapp={body.whatsapp_flag} "
                 f"report_time={body.expected_report_time}"),
        ip_address=request.client.host if request.client else None,
    )
    return {"status": "ok"}


# ── Report verification helpers ───────────────────────────────────────────────

def _norm_name(s: str) -> str:
    return " ".join((s or "").upper().split())


def _norm_age(s: str) -> str:
    """Extract just the digits — '86Y' / '86 Yrs.' / '86' all → '86'."""
    return "".join(c for c in (s or "") if c.isdigit())


def _norm_gender(s: str) -> str:
    s = (s or "").strip().upper()
    if s in ("M", "MALE"):   return "MALE"
    if s in ("F", "FEMALE"): return "FEMALE"
    return s


def _verify_match(record: dict, name: str, age: str, gender: str) -> tuple[bool, str]:
    """Return (matches, reason). Returns reason describing mismatch when False."""
    if _norm_name(record.get("patient_name")) != _norm_name(name):
        return False, (f"name mismatch — stored '{record.get('patient_name')}' "
                       f"vs filename '{name}'")
    if _norm_age(record.get("age")) != _norm_age(age):
        return False, (f"age mismatch — stored '{record.get('age')}' "
                       f"vs filename '{age}'")
    if _norm_gender(record.get("sex")) != _norm_gender(gender):
        return False, (f"gender mismatch — stored '{record.get('sex')}' "
                       f"vs filename '{gender}'")
    return True, "ok"


# ── Report branding overlay (server-side) ──────────────────────────────────────
# Reports arrive RAW from the agent. We keep the raw PDF (printed on the clinic's
# own letterhead) and also stamp the six branding PNGs onto a "branded" copy —
# that branded copy is what staff view / share / send on WhatsApp.

_OVERLAY_POSITIONS = (
    "top_left", "top_right", "bottom_right",
    "center", "bottom_left", "right_margin",
)


def _overlay_config() -> dict:
    """An explicit 'overlay' block in config wins; otherwise point each image at
    <overlay_assets_dir>/<position>.png (rects fall back to overlay_script's)."""
    ov = cfg.get("overlay")
    if ov:
        return ov
    assets = Path(cfg.get("overlay_assets_dir", "./assets"))
    return {"images": {pos: str(assets / f"{pos}.png") for pos in _OVERLAY_POSITIONS}}


_OVERLAY_PY       = str(Path(__file__).with_name("overlay_script.py"))
OVERLAY_TIMEOUT_S = 30


def _run_overlay(raw_src: Path, branded_dest: Path) -> bool:
    """Brand a report by running the PyMuPDF overlay in a separate, killable
    subprocess. A malformed/huge PDF can wedge PyMuPDF deep in C code that an
    in-process timeout can't interrupt — but a subprocess can be hard-killed.
    Returns True if branding succeeded within OVERLAY_TIMEOUT_S, else False
    (the caller falls back to the unbranded raw copy). This isolation is what
    keeps one bad report from freezing the whole server."""
    try:
        proc = subprocess.run(
            [sys.executable, _OVERLAY_PY, str(raw_src), str(branded_dest)],
            input=json.dumps(_overlay_config()),
            text=True, capture_output=True, timeout=OVERLAY_TIMEOUT_S,
        )
    except subprocess.TimeoutExpired:
        log.error("Overlay timed out after %ds on %s — using unbranded copy",
                  OVERLAY_TIMEOUT_S, raw_src.name)
        return False
    except Exception:
        log.exception("Overlay subprocess could not start for %s", raw_src.name)
        return False
    if proc.returncode == 0 and branded_dest.exists():
        return True
    log.error("Overlay failed for %s (rc=%s): %s",
              raw_src.name, proc.returncode, (proc.stderr or "").strip()[:500])
    return False


def _store_report_variants(record_id: int, raw_src: Path) -> tuple[Path, Path]:
    """Move the raw report into storage as {id}_raw.pdf and write a branded
    {id}.pdf beside it. Returns (branded_path, raw_path). If branding times out
    or fails (missing PNGs / fitz / bad PDF), the branded copy falls back to the
    raw so viewing still works — just without branding."""
    storage_dir = Path(cfg["report_storage"])
    storage_dir.mkdir(parents=True, exist_ok=True)
    raw_dest = storage_dir / f"{record_id}_raw.pdf"
    shutil.move(str(raw_src), str(raw_dest))
    branded_dest = storage_dir / f"{record_id}.pdf"
    if not _run_overlay(raw_dest, branded_dest):
        shutil.copy2(raw_dest, branded_dest)
    return branded_dest, raw_dest


def _try_match_and_store(
    patient_id: str,
    name: str,
    age: str,
    gender: str,
    src_path: Path,
    agent_id: str,
) -> dict:
    """Attempt to link a report PDF to a record.

    Returns dict with keys: status ∈ {matched, pending, mismatch},
    plus record_id / reason as appropriate.

    File handling:
      matched  → moved to report_storage/{record_id}.pdf
      pending  → moved to pending_reports/, DB row created
      mismatch → moved to mismatch_reports/, audit logged
    """
    candidates = _db.find_record_by_patient_id(cfg["db_path"], _fernet, patient_id)

    if not candidates:
        # PENDING — booking record may not have reached the server yet
        pending_dir = Path(cfg["pending_reports"])
        pending_dir.mkdir(parents=True, exist_ok=True)
        dest = pending_dir / f"{patient_id}_{src_path.name}"
        shutil.move(str(src_path), str(dest))
        _db.enqueue_pending_report(
            cfg["db_path"], patient_id, name, age, gender,
            str(dest), agent_id,
        )
        _db.log_audit(
            cfg["db_path"], "agent", agent_id, agent_id,
            "report_pending", entity_type="report", entity_id=patient_id,
            details=f"no matching record yet — {name} {age} {gender}",
        )
        return {"status": "pending", "patient_id": patient_id}

    # We have candidate record(s) — verify name/age/gender
    matched_record = None
    mismatches = []
    for c in candidates:
        ok, reason = _verify_match(c, name, age, gender)
        if ok:
            matched_record = c
            break
        mismatches.append(f"id={c['id']}: {reason}")

    if not matched_record:
        # MISMATCH — patient_id is in DB but identity fields don't match
        mismatch_dir = Path(cfg["mismatch_reports"])
        mismatch_dir.mkdir(parents=True, exist_ok=True)
        dest = mismatch_dir / f"{patient_id}_{src_path.name}"
        shutil.move(str(src_path), str(dest))
        (dest.with_suffix(dest.suffix + ".reason.txt")).write_text(
            "\n".join(mismatches)
        )
        # Track in pending_reports so GUI can list and let staff resolve manually
        pid = _db.enqueue_pending_report(
            cfg["db_path"], patient_id, name, age, gender,
            str(dest), agent_id,
        )
        _db.update_pending_status(cfg["db_path"], pid, "mismatch")
        _db.log_audit(
            cfg["db_path"], "agent", agent_id, agent_id,
            "report_mismatch", entity_type="report", entity_id=patient_id,
            details="; ".join(mismatches),
        )
        log.warning("Report mismatch for %s: %s", patient_id, mismatches)
        return {"status": "mismatch", "patient_id": patient_id, "reasons": mismatches}

    # MATCHED — store raw + branded variants and link them
    branded_dest, raw_dest = _store_report_variants(matched_record["id"], src_path)

    _db.link_report(cfg["db_path"], matched_record["id"], str(branded_dest),
                    agent_id, report_raw_path=str(raw_dest))
    _db.log_audit(
        cfg["db_path"], "agent", agent_id, agent_id,
        "report_matched", entity_type="record",
        entity_id=str(matched_record["id"]),
        details=f"patient_id={patient_id}",
    )
    log.info(
        "Report matched: record_id=%d patient_id=%s name=%s",
        matched_record["id"], patient_id, name,
    )
    return {
        "status":     "matched",
        "record_id":  matched_record["id"],
        "patient_id": patient_id,
    }


# ── Report ingestion ──────────────────────────────────────────────────────────

@app.post("/ingest/report", summary="Agent uploads a raw report PDF")
async def ingest_report(
    request: Request,
    patient_id: str   = Form(...),
    patient_name: str = Form(...),
    age: str          = Form(...),
    gender: str       = Form(...),
    file: UploadFile  = File(...),
    agent: dict       = Depends(_auth.require_agent),
):
    if not (file.filename or "").lower().endswith(".pdf"):
        raise HTTPException(400, "Report must be a PDF")

    # Stage the upload to a temp file inside report_storage so we can move it
    tmp_dir = Path(cfg["report_storage"]) / ".incoming"
    tmp_dir.mkdir(parents=True, exist_ok=True)
    tmp_path = tmp_dir / f"{patient_id}_{int(_now_ts())}_{file.filename}"

    with open(tmp_path, "wb") as out:
        shutil.copyfileobj(file.file, out)

    # Run the match + branding off the event loop: it does file moves and a
    # (subprocess-isolated) PDF overlay, so a slow report must never block other
    # requests on the single async thread.
    try:
        result = await run_in_threadpool(
            _try_match_and_store,
            patient_id, patient_name, age, gender,
            tmp_path, agent["agent_id"],
        )
    except Exception as exc:
        log.exception("Report ingest failed for %s", patient_id)
        tmp_path.unlink(missing_ok=True)
        raise HTTPException(500, f"Ingest error: {exc}")

    return result


def _now_ts() -> float:
    import time as _t
    return _t.time()


# ── Pending reports retry ─────────────────────────────────────────────────────

PENDING_RETRY_INTERVAL_MIN = 5
PENDING_MAX_HOURS          = 24
PENDING_AUTO_RETRY_MAX     = 6      # auto-tries before a report is parked 'stuck'
PENDING_RETRY_BUDGET_S     = 120    # cap one sweep; the rest waits a cycle


def _attempt_pending_match(p: dict) -> str:
    """Re-attempt matching ONE existing pending row; return its new status.

    Unlike _try_match_and_store (the ingest path, which *creates* pending rows
    and moves files), this only transitions the existing row — so re-running it
    while a report is still waiting never enqueues duplicates or loses the file.
    Branding runs in the killable overlay subprocess, so a bad PDF can't hang
    the server.
    """
    src = Path(p["file_path"])
    if not src.exists():
        log.warning("Pending report file missing: %s", src)
        _db.update_pending_status(cfg["db_path"], p["id"], "missing_file")
        return "missing_file"

    _db.mark_pending_attempted(cfg["db_path"], p["id"])

    candidates = _db.find_record_by_patient_id(cfg["db_path"], _fernet, p["patient_id"])
    if not candidates:
        return "pending"                       # booking still hasn't arrived

    matched = None
    reasons = []
    for c in candidates:
        ok, reason = _verify_match(c, p["patient_name"], p["age"], p["gender"])
        if ok:
            matched = c
            break
        reasons.append(f"id={c['id']}: {reason}")

    if not matched:
        _db.update_pending_status(cfg["db_path"], p["id"], "mismatch")
        log.info("Pending #%d: record exists but identity differs: %s",
                 p["id"], "; ".join(reasons))
        return "mismatch"

    branded_dest, raw_dest = _store_report_variants(matched["id"], src)
    _db.link_report(cfg["db_path"], matched["id"], str(branded_dest),
                    p["agent_id"] or "system", report_raw_path=str(raw_dest))
    _db.update_pending_status(cfg["db_path"], p["id"], "matched")
    _db.log_audit(
        cfg["db_path"], "system", "retry", "retry",
        "report_matched", entity_type="record", entity_id=str(matched["id"]),
        details=f"pending #{p['id']} patient_id={p['patient_id']} matched on retry",
    )
    log.info("Pending #%d matched on retry → record %d", p["id"], matched["id"])
    return "matched"


def _retry_pending_reports():
    """Auto-retry reports still waiting for their booking record — but bounded.

    A report is auto-retried at most PENDING_AUTO_RETRY_MAX times (or until it
    is PENDING_MAX_HOURS old); after that it is parked as 'stuck' and left for
    the owner to Retry or Delete from the app, rather than retried forever.
    Each item is isolated — one failure is logged and parked, never crashing the
    sweep or wedging the server — and the whole sweep is time-boxed.
    """
    import time
    from datetime import datetime

    pending = _db.list_pending_reports(cfg["db_path"], status="pending")
    if not pending:
        return

    log.info("Pending-report sweep: %d waiting", len(pending))
    started = time.monotonic()
    matched = parked = 0

    for p in pending:
        if time.monotonic() - started > PENDING_RETRY_BUDGET_S:
            log.warning("Pending sweep hit %ds budget — resuming next cycle",
                        PENDING_RETRY_BUDGET_S)
            break

        try:
            status = _attempt_pending_match(p)
        except Exception:
            log.exception("Pending #%d errored — parking as 'stuck'", p["id"])
            _db.update_pending_status(cfg["db_path"], p["id"], "stuck")
            parked += 1
            continue

        if status == "matched":
            matched += 1
        elif status == "pending":
            try:
                first = datetime.fromisoformat(p["first_received"].replace(" ", "T"))
                age_h = (datetime.now() - first).total_seconds() / 3600
            except Exception:
                age_h = 0
            if (p["attempts"] or 0) + 1 >= PENDING_AUTO_RETRY_MAX or age_h >= PENDING_MAX_HOURS:
                _db.update_pending_status(cfg["db_path"], p["id"], "stuck")
                log.info("Pending #%d gave up auto-retry (attempts=%d age=%.1fh) → stuck",
                         p["id"], (p["attempts"] or 0) + 1, age_h)
                parked += 1

    log.info("Pending-report sweep done in %.1fs (matched=%d parked=%d)",
             time.monotonic() - started, matched, parked)


# ── Report download + listings ────────────────────────────────────────────────

@app.get("/records/{record_id}/report", summary="Download the report PDF for a record")
def get_report_file(
    record_id: int,
    user: dict = Depends(_auth.require_staff_or_up),
):
    rec_data = _db.get_record(cfg["db_path"], _fernet, record_id)
    if rec_data is None:
        raise HTTPException(404, "Record not found")
    # Need plaintext columns to know report_path — fetch via list query
    rows, _ = _db.get_records(cfg["db_path"], limit=1, offset=0)
    # Cheaper to query a single row directly
    import sqlite3
    con = sqlite3.connect(cfg["db_path"])
    row = con.execute(
        "SELECT report_path, report_ready FROM records WHERE id = ?",
        (record_id,),
    ).fetchone()
    con.close()
    if not row or not row[1] or not row[0]:
        raise HTTPException(404, "Report not yet available for this record")
    path = Path(row[0])
    if not path.exists():
        raise HTTPException(410, "Report file no longer exists on disk")
    return FileResponse(path, media_type="application/pdf",
                        filename=f"report_{record_id}.pdf")


# ── Booking bill: render / share / print on the thermal printer ───────────────

def _render_bill_pdf(record_id: int) -> bytes:
    """Render the 80 mm thermal booking bill for a record from its stored data.

    Uses the same layout the agent prints automatically (thermal_render is a
    byte-identical copy), so a manual reprint matches the original slip.
    """
    data = _db.get_record(cfg["db_path"], _fernet, record_id)
    if data is None:
        raise HTTPException(404, "Record not found")
    import io
    import thermal_render  # lazy — keeps reportlab off the server startup path
    buf = io.BytesIO()
    try:
        thermal_render.render_thermal(data, buf)
    except Exception as exc:
        log.exception("Bill render failed for record %d", record_id)
        raise HTTPException(500, f"Could not render bill: {exc}")
    return buf.getvalue()


@app.get("/records/{record_id}/bill.pdf",
         summary="Render the booking bill (thermal receipt) as a PDF")
def get_bill_pdf(record_id: int, user: dict = Depends(_auth.require_staff_or_up)):
    pdf = _render_bill_pdf(record_id)
    return Response(
        content=pdf,
        media_type="application/pdf",
        headers={"Content-Disposition": f'inline; filename="bill_{record_id}.pdf"'},
    )


@app.post("/records/{record_id}/print",
          summary="Print the booking bill on the configured thermal printer agent")
def print_bill(
    record_id: int,
    request: Request,
    user: dict = Depends(_auth.require_staff_or_up),
):
    url = (cfg.get("print_agent_url") or "").strip()
    if not url:
        raise HTTPException(
            400,
            "No thermal printer is configured. Set print_agent_url in the "
            "server config to the printer PC's listener (e.g. "
            "http://192.168.0.151:9180).",
        )

    pdf = _render_bill_pdf(record_id)
    patient = _db.get_record(cfg["db_path"], _fernet, record_id) or {}
    try:
        r = requests.post(
            url.rstrip("/") + "/print",
            data=pdf,
            headers={
                "Content-Type": "application/pdf",
                "X-Print-Token": cfg.get("print_agent_token", "") or "",
                "X-Filename":    f"bill_{record_id}.pdf",
            },
            timeout=10,
        )
    except requests.RequestException as exc:
        raise HTTPException(502, f"Could not reach the printer agent at {url}: {exc}")

    if r.status_code == 401:
        raise HTTPException(
            502,
            "Printer agent rejected the request (token mismatch). Make sure "
            "print_agent_token here matches print_listener_token on the agent.",
        )
    if r.status_code != 200:
        raise HTTPException(502, f"Printer agent error ({r.status_code}): {r.text[:200]}")

    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "bill_printed", entity_type="record", entity_id=str(record_id),
        details=f"patient_id={patient.get('patient_id')} via {url}",
        ip_address=request.state.client_ip,
    )
    log.info("Bill printed: record=%d by=%s via %s", record_id, user["username"], url)
    return {"status": "queued", "printer": url}


# ── Report printing: RAW report → a chosen agent's document printer ────────────

class PrintReportRequest(BaseModel):
    printer: str | None = None    # label from /report-printers; first if omitted


@app.get("/report-printers",
         summary="List configured report printers (labels only)")
def report_printers(user: dict = Depends(_auth.require_staff_or_up)):
    agents = cfg.get("report_print_agents") or []
    return {"printers": [a.get("label") for a in agents if a.get("label")]}


@app.post("/records/{record_id}/print-report",
          summary="Print the RAW (un-branded) report on a chosen agent printer")
def print_report(
    record_id: int,
    body: PrintReportRequest,
    request: Request,
    user: dict = Depends(_auth.require_staff_or_up),
):
    agents = cfg.get("report_print_agents") or []
    if not agents:
        raise HTTPException(
            400,
            "No report printers are configured. Add entries to "
            "report_print_agents (label / url / token) in the server config.",
        )

    if body.printer:
        agent = next((a for a in agents if a.get("label") == body.printer), None)
        if not agent:
            raise HTTPException(404, f"Unknown report printer: {body.printer}")
    else:
        agent = agents[0]

    import sqlite3
    con = sqlite3.connect(cfg["db_path"])
    row = con.execute(
        "SELECT report_raw_path, report_path, report_ready FROM records WHERE id = ?",
        (record_id,),
    ).fetchone()
    con.close()
    if not row or not row[2]:
        raise HTTPException(404, "Report not yet available for this record")
    # Prefer the raw variant; fall back to the branded one for older records
    # stored before the raw copy was kept.
    src = row[0] or row[1]
    path = Path(src) if src else None
    if not path or not path.exists():
        raise HTTPException(410, "Report file no longer exists on disk")

    url = (agent.get("url") or "").strip()
    if not url:
        raise HTTPException(400, f"Report printer '{agent.get('label')}' has no url set")

    try:
        r = requests.post(
            url.rstrip("/") + "/print-report",
            data=path.read_bytes(),
            headers={
                "Content-Type":  "application/pdf",
                "X-Print-Token": agent.get("token", "") or "",
                "X-Filename":    f"report_{record_id}.pdf",
            },
            timeout=15,
        )
    except requests.RequestException as exc:
        raise HTTPException(502, f"Could not reach report printer at {url}: {exc}")

    if r.status_code == 401:
        raise HTTPException(
            502,
            "Report printer rejected the request (token mismatch). Make sure the "
            "agent's print_listener_token matches the token configured here.",
        )
    if r.status_code != 200:
        raise HTTPException(502, f"Report printer error ({r.status_code}): {r.text[:200]}")

    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "report_printed", entity_type="record", entity_id=str(record_id),
        details=f"printer={agent.get('label')} via {url}",
        ip_address=request.state.client_ip,
    )
    log.info("Report printed: record=%d by=%s via %s (%s)",
             record_id, user["username"], url, agent.get("label"))
    return {"status": "queued", "printer": agent.get("label") or url}


@app.get("/reports/pending", summary="List pending reports (no matching record yet)")
def reports_pending(user: dict = Depends(_auth.require_staff_or_up)):
    return _db.list_pending_reports(cfg["db_path"], status="pending")


@app.get("/reports/mismatch", summary="List reports with verification mismatches")
def reports_mismatch(user: dict = Depends(_auth.require_staff_or_up)):
    return _db.list_pending_reports(cfg["db_path"], status="mismatch")


@app.get("/reports/stuck",
         summary="Reports auto-retry gave up on — need a Retry or Delete decision")
def reports_stuck(user: dict = Depends(_auth.require_staff_or_up)):
    # 'expired' is the legacy name the old time-based sweep used; surface those
    # alongside 'stuck' so older rows stay actionable (retry / delete).
    return (_db.list_pending_reports(cfg["db_path"], status="stuck")
            + _db.list_pending_reports(cfg["db_path"], status="expired"))


@app.post("/reports/retry-pending", summary="Manually trigger pending-report matching")
def reports_retry(user: dict = Depends(_auth.require_staff_or_up)):
    _retry_pending_reports()
    return {"status": "ok"}


@app.post("/reports/{pending_id}/retry",
          summary="Retry matching ONE report now (stuck / mismatch / pending)")
def reports_retry_one(pending_id: int, user: dict = Depends(_auth.require_staff_or_up)):
    p = _db.get_pending_report(cfg["db_path"], pending_id)
    if not p:
        raise HTTPException(404, "Pending report not found")
    if p["status"] in ("matched", "matched_manual", "discarded"):
        raise HTTPException(409, f"Report is already '{p['status']}' — nothing to retry")
    try:
        result = _attempt_pending_match(p)
    except Exception as exc:
        log.exception("Manual retry of pending #%d failed", pending_id)
        _db.update_pending_status(cfg["db_path"], pending_id, "stuck")
        raise HTTPException(500, f"Retry failed: {exc}")
    return {"status": "ok", "result": result}


class SendReportRequest(BaseModel):
    confirm_with_dues: bool = False    # set True to bypass the dues guard


@app.post("/records/{record_id}/send-report",
          summary="Mark a report as sent (stub for WhatsApp API integration)")
def send_report(
    record_id: int,
    body: SendReportRequest,
    request: Request,
    user: dict = Depends(_auth.require_staff_or_up),
):
    rec = _db.get_record(cfg["db_path"], _fernet, record_id)
    if rec is None:
        raise HTTPException(404, "Record not found")

    # Validate that there's actually something to send
    if not rec.get("report_ready"):
        raise HTTPException(409, "Report is not yet ready for this record")
    if rec.get("report_sent"):
        raise HTTPException(409, "Report has already been sent")

    phone = rec.get("phone_number")
    if not phone:
        raise HTTPException(400, "No phone number on file — add contact details first")

    balance = rec.get("balance") or 0
    if balance > 0 and not body.confirm_with_dues:
        raise HTTPException(
            409,
            f"Patient has outstanding dues of Rs.{balance}. "
            f"Re-send with confirm_with_dues=true to proceed anyway.",
        )

    # ── WhatsApp send stub ──────────────────────────────────────────────
    # When the WhatsApp Cloud API / Twilio / etc. integration is added,
    # the actual outbound message goes here. For now we log it.
    log.info(
        "WHATSAPP STUB → would send report for record %d to %s "
        "(patient=%s, whatsapp_flag=%s, balance=%s)",
        record_id, phone, rec.get("patient_name"),
        rec.get("whatsapp_flag"), balance,
    )

    if not _db.mark_report_sent(cfg["db_path"], record_id, user["username"]):
        raise HTTPException(500, "Failed to mark report as sent")

    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "report_sent", entity_type="record", entity_id=str(record_id),
        details=(f"phone={phone} balance={balance} "
                 f"forced={body.confirm_with_dues}"),
        ip_address=request.client.host if request.client else None,
    )

    return {
        "status": "ok",
        "record_id": record_id,
        "sent_to": phone,
        "had_dues": balance > 0,
    }


@app.post("/reports/{pending_id}/assign/{record_id}",
          summary="Manually link a pending/mismatch report to a chosen record")
def reports_assign(
    pending_id: int,
    record_id:  int,
    request: Request,
    user: dict = Depends(_auth.require_staff_or_up),
):
    pending = _db.get_pending_report(cfg["db_path"], pending_id)
    if not pending:
        raise HTTPException(404, "Pending report not found")
    if pending["status"] not in ("pending", "mismatch"):
        raise HTTPException(409, f"Pending entry is in status '{pending['status']}', cannot assign")

    rec = _db.get_record(cfg["db_path"], _fernet, record_id)
    if rec is None:
        raise HTTPException(404, "Target record not found")

    src = Path(pending["file_path"])
    if not src.exists():
        _db.update_pending_status(cfg["db_path"], pending_id, "missing_file")
        raise HTTPException(410, "Report file no longer exists on disk")

    branded_dest, raw_dest = _store_report_variants(record_id, src)

    _db.link_report(cfg["db_path"], record_id, str(branded_dest),
                    user["username"] + "(manual)", report_raw_path=str(raw_dest))
    _db.update_pending_status(cfg["db_path"], pending_id, "matched_manual")
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "report_assigned_manual", entity_type="record", entity_id=str(record_id),
        details=(f"from pending_id={pending_id} "
                 f"patient_id={pending['patient_id']} "
                 f"original status={pending['status']}"),
        ip_address=request.client.host if request.client else None,
    )
    log.info("Manual assign: pending #%d → record %d by %s",
             pending_id, record_id, user["username"])
    return {"status": "ok", "record_id": record_id}


@app.delete("/reports/{pending_id}",
            summary="Discard a pending/mismatch report (deletes the file)")
def reports_discard(
    pending_id: int,
    request: Request,
    user: dict = Depends(_auth.require_staff_or_up),
):
    pending = _db.get_pending_report(cfg["db_path"], pending_id)
    if not pending:
        raise HTTPException(404, "Pending report not found")
    if pending["status"] not in ("pending", "mismatch", "expired", "missing_file", "stuck"):
        raise HTTPException(409, f"Cannot discard a {pending['status']} entry")

    src = Path(pending["file_path"])
    if src.exists():
        try: src.unlink()
        except Exception as exc:
            log.warning("Failed to delete %s: %s", src, exc)

    _db.update_pending_status(cfg["db_path"], pending_id, "discarded")
    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "report_discarded", entity_type="report", entity_id=str(pending_id),
        details=(f"patient_id={pending['patient_id']} "
                 f"original status={pending['status']}"),
        ip_address=request.client.host if request.client else None,
    )
    return {"status": "ok"}


# ── Audit log (owner only) ────────────────────────────────────────────────────

@app.get("/audit", summary="View audit log (owner only)")
def get_audit(
    actor_id:    str = Query(None),
    entity_type: str = Query(None),
    entity_id:   str = Query(None),
    limit:       int = Query(100, ge=1, le=500),
    offset:      int = Query(0, ge=0),
    user: dict = Depends(_auth.require_owner),
):
    return _db.get_audit_log(
        cfg["db_path"], actor_id, entity_type, entity_id, limit, offset
    )


# ── Endpoints ─────────────────────────────────────────────────────────────────


@app.get("/records", summary="List records (index fields only, paginated)")
def list_records(
    date:         str = Query(None, description="Filter by date — dd/mm/yyyy"),
    paid_status:  str = Query(None, description="'paid', 'due', or exact status string"),
    search:       str = Query(None, description="Substring match on name / patient_id / serial"),
    report_status: str = Query(None, description="'ready', 'pending', or 'sent'"),
    limit:        int = Query(50,  ge=1, le=500),
    offset:       int = Query(0,   ge=0),
    user: dict = Depends(_auth.require_staff_or_up),
):
    rows, total = _db.get_records(
        cfg["db_path"], date=date, paid_status=paid_status,
        search=search, report_status=report_status,
        limit=limit, offset=offset,
    )
    return {"total": total, "limit": limit, "offset": offset, "records": rows}


@app.get("/records/{record_id}", summary="Full decrypted patient record")
def get_record(record_id: int, user: dict = Depends(_auth.require_staff_or_up)):
    data = _db.get_record(cfg["db_path"], _fernet, record_id)
    if data is None:
        raise HTTPException(404, "Record not found")
    return data


@app.get("/records/{record_id}/history", summary="All previous versions of a record")
def get_record_history(record_id: int, user: dict = Depends(_auth.require_staff_or_up)):
    if _db.get_record(cfg["db_path"], _fernet, record_id) is None:
        raise HTTPException(404, "Record not found")
    return _db.get_record_history(cfg["db_path"], _fernet, record_id)


# ── Manual edit / delete (owner password required) ────────────────────────────

def _verify_owner_password(password: str) -> bool:
    """True if `password` matches any active owner account's login password."""
    if not password:
        return False
    for u in _db.list_users(cfg["db_path"]):
        if u.get("role") == "owner" and u.get("active", 1):
            full = _db.get_user_by_username(cfg["db_path"], u["username"])
            if full and _auth.verify_password(password, full["password_hash"]):
                return True
    return False


class TestEditItem(BaseModel):
    name:      str = ""
    charge:    float = 0
    sub_items: list[str] | None = None


class RecordEditRequest(BaseModel):
    owner_password: str
    patient_name:   str | None = None
    age:            str | None = None
    sex:            str | None = None
    ref_doctor:     str | None = None
    date:           str | None = None
    serial_no:      str | None = None
    discount:       float | None = None
    total_received: float | None = None
    tests:          list[TestEditItem] | None = None
    total_charged:  float | None = None   # used only when `tests` is not sent


class OwnerPasswordRequest(BaseModel):
    owner_password: str


@app.patch("/records/{record_id}",
           summary="Manually edit a record (owner password required)")
def edit_record(
    record_id: int,
    body: RecordEditRequest,
    request: Request,
    user: dict = Depends(_auth.require_staff_or_up),
):
    if not _verify_owner_password(body.owner_password):
        raise HTTPException(403, "Owner password is incorrect.")

    data = _db.get_record(cfg["db_path"], _fernet, record_id)
    if data is None:
        raise HTTPException(404, "Record not found")

    b = body
    changed: list[str] = []

    def setf(key: str, val: str) -> None:
        data[key] = str(val).strip() or None
        changed.append(key)

    if b.patient_name is not None: setf("patient_name", b.patient_name)
    if b.age is not None:          setf("age", b.age)
    if b.sex is not None:          setf("sex", b.sex)
    if b.ref_doctor is not None:   setf("ref_doctor", b.ref_doctor)
    if b.date is not None:         setf("date", b.date)
    if b.serial_no is not None:    setf("serial_no", b.serial_no)

    # Tests (when provided) — total_charged is derived from their costs
    if b.tests is not None:
        new_tests = []
        for t in b.tests:
            name = (t.name or "").strip()
            if not name:
                continue
            new_tests.append({
                "sr":        str(len(new_tests) + 1),
                "name":      name,
                "sub_items": [s.strip() for s in (t.sub_items or []) if s and s.strip()],
                "charge":    int(round(float(t.charge or 0))),
            })
        data["tests"] = new_tests
        charged = sum(t["charge"] for t in new_tests)
        changed.append("tests")
    elif b.total_charged is not None:
        charged = int(round(float(b.total_charged)))
    else:
        charged = int(data.get("total_charged") or 0)
    data["total_charged"] = charged
    data["table_total"]   = charged

    discount = int(round(float(b.discount)))       if b.discount       is not None else int(data.get("discount") or 0)
    received = int(round(float(b.total_received))) if b.total_received is not None else int(data.get("total_received") or 0)
    data["discount"]       = discount
    data["total_received"] = received

    balance = max(0, charged - discount - received)
    data["balance"]     = balance
    data["paid_status"] = "** PAID **" if balance == 0 else f"DUE: Rs.{balance}"

    if not _db.update_record(cfg["db_path"], _fernet, record_id, data):
        raise HTTPException(404, "Record not found")

    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "record_edited", entity_type="record", entity_id=str(record_id),
        details=(f"patient_id={data.get('patient_id')} charged={charged} "
                 f"balance={balance} fields={','.join(changed) or 'financials'}"),
        ip_address=request.state.client_ip,
    )
    log.info("Record edited: id=%d by=%s fields=%s",
             record_id, user["username"], changed)
    return _db.get_record(cfg["db_path"], _fernet, record_id)


@app.post("/records/{record_id}/delete",
          summary="Delete a record permanently (owner password required)")
def delete_record(
    record_id: int,
    body: OwnerPasswordRequest,
    request: Request,
    user: dict = Depends(_auth.require_staff_or_up),
):
    if not _verify_owner_password(body.owner_password):
        raise HTTPException(403, "Owner password is incorrect.")

    data = _db.get_record(cfg["db_path"], _fernet, record_id)
    if data is None:
        raise HTTPException(404, "Record not found")

    files = _db.delete_record(cfg["db_path"], record_id)
    if files is None:
        raise HTTPException(404, "Record not found")
    for p in files:
        try:
            Path(p).unlink(missing_ok=True)
        except Exception as exc:
            log.warning("Could not delete report file %s: %s", p, exc)

    _db.log_audit(
        cfg["db_path"], "user", str(user["id"]), user["username"],
        "record_deleted", entity_type="record", entity_id=str(record_id),
        details=(f"patient_id={data.get('patient_id')} name={data.get('patient_name')} "
                 f"date={data.get('date')} charged={data.get('total_charged')}"),
        ip_address=request.state.client_ip,
    )
    log.info("Record deleted: id=%d patient_id=%s by=%s",
             record_id, data.get("patient_id"), user["username"])
    return {"status": "deleted", "record_id": record_id}


@app.get("/stats", summary="Aggregate revenue and record counts")
def stats(user: dict = Depends(_auth.require_staff_or_up)):
    return _db.get_stats(cfg["db_path"])


@app.post("/backup", summary="Trigger an immediate database backup (owner only)")
def manual_backup(user: dict = Depends(_auth.require_owner)):
    try:
        _backup.do_backup(
            cfg["db_path"],
            cfg["salt_path"],
            cfg["backup_folder"],
            cfg["backup_keep"],
        )
    except Exception as exc:
        raise HTTPException(500, str(exc))
    return {"status": "ok", "message": "Backup completed"}


@app.get("/backups", summary="List all available backup snapshots (owner only)")
def list_backups(user: dict = Depends(_auth.require_owner)):
    return _backup.list_backups(cfg["backup_folder"], cfg["db_path"], cfg["salt_path"])


@app.post("/restore/{timestamp}", summary="Restore DB from a backup snapshot (owner only)")
def restore_backup(timestamp: str, user: dict = Depends(_auth.require_owner)):
    global _fernet
    try:
        _backup.restore_backup(
            timestamp,
            cfg["backup_folder"],
            cfg["db_path"],
            cfg["salt_path"],
        )
        # Re-derive the Fernet key — the restored salt may differ from the current one
        _fernet = _db.get_fernet(cfg["db_password"], cfg["salt_path"])
        _db.init_db(cfg["db_path"])  # ensure schema is intact after restore
    except FileNotFoundError as exc:
        raise HTTPException(404, str(exc))
    except Exception as exc:
        raise HTTPException(500, str(exc))
    return {"status": "ok", "restored_from": timestamp}


@app.get("/config", summary="Current config (owner only, secrets excluded)")
def get_config(user: dict = Depends(_auth.require_owner)):
    _HIDDEN = {"db_password", "jwt_secret"}
    return {k: v for k, v in cfg.items() if k not in _HIDDEN}


@app.put("/config", summary="Update runtime config (owner only, safe keys only)")
def update_config(body: dict, user: dict = Depends(_auth.require_owner)):
    # These fields cannot be changed at runtime — they need a server restart
    _LOCKED = {"db_password", "db_path", "salt_path", "jwt_secret"}
    for key in _LOCKED:
        body.pop(key, None)
    cfg.update(body)
    _CFG_PATH.write_text(json.dumps(cfg, indent=2))
    return {"status": "ok", "updated": list(body.keys())}


# ── Entry point ───────────────────────────────────────────────────────────────

if __name__ == "__main__":
    # Desktop GUI mode: a small control window with live logs and a safe
    # "Stop & Exit" button (graceful shutdown → lifespan cleanup runs).
    if "--gui" in sys.argv:
        import server_gui
        server_gui.run_gui(app, cfg)
        sys.exit(0)

    import uvicorn

    FROZEN = getattr(sys, "frozen", False)
    # Auto-reload uses a subprocess to re-import the app by string, which
    # PyInstaller bundles can't support. Disable it when frozen.
    use_reload = TEST_MODE and not FROZEN

    if TEST_MODE:
        print("\n" + "=" * 52)
        print("  RAGINI DIAGNOSTIC — TEST MODE")
        print(f"  Config : {_CFG_PATH}")
        print(f"  DB     : {cfg['db_path']}")
        print(f"  URL    : http://127.0.0.1:{cfg['server_port']}")
        print(f"  Auto-reload: {'enabled' if use_reload else 'disabled (frozen)'}.")
        print("  Ctrl+C to stop.")
        print("=" * 52 + "\n")

    # When frozen we have to hand uvicorn the app object directly — the
    # "server:app" import-string only works if the host process can import
    # the module by name, which a one-file/one-folder PyInstaller bundle can't.
    uvicorn.run(
        app if FROZEN else "server:app",
        host=cfg["server_host"],
        port=int(cfg["server_port"]),
        reload=use_reload,
        timeout_keep_alive=KEEP_ALIVE_SECONDS,
    )
