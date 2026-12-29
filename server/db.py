"""
db.py — Encrypted SQLite layer for Ragini Diagnostic records.

Each row stores plaintext index fields (for filtering/stats) plus a
Fernet-encrypted JSON blob containing the full patient data.

Whenever a record is updated (dues paid, discount applied) the previous
version is archived to record_history before being overwritten, so every
state change is preserved and viewable.

Key derivation: PBKDF2HMAC-SHA256, 480 000 iterations, 32-byte key.
Salt is stored in a separate file (ragini.salt) — both files are needed
to decrypt records.
"""

import base64
import datetime as dt
import json
import os
import sqlite3
from pathlib import Path

from cryptography.fernet import Fernet
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.kdf.pbkdf2 import PBKDF2HMAC


def _connect(db_path: str) -> sqlite3.Connection:
    """Open a SQLite connection with a generous lock timeout.

    busy_timeout makes a brief lock wait (up to 15s) instead of failing with
    'database is locked'; WAL mode (set once in init_db) then lets readers run
    while a writer is active, so one slow write never freezes every dashboard
    and health poll. synchronous=NORMAL is the safe, recommended WAL companion.
    """
    con = sqlite3.connect(db_path, timeout=15)
    con.execute("PRAGMA busy_timeout=15000")
    con.execute("PRAGMA synchronous=NORMAL")
    return con


# ── Key helpers ───────────────────────────────────────────────────────────────

def derive_key(password: str, salt: bytes) -> bytes:
    kdf = PBKDF2HMAC(
        algorithm=hashes.SHA256(),
        length=32,
        salt=salt,
        iterations=480_000,
    )
    return base64.urlsafe_b64encode(kdf.derive(password.encode()))


def _load_or_create_salt(salt_path: str) -> bytes:
    p = Path(salt_path)
    if p.exists():
        return p.read_bytes()
    # First-run case: make sure the parent dir exists before writing the salt.
    # This matters for fresh installs (e.g. the bundled exe under Program Files)
    # where the configured ./data/ directory may not exist yet.
    p.parent.mkdir(parents=True, exist_ok=True)
    salt = os.urandom(16)
    p.write_bytes(salt)
    return salt


def get_fernet(password: str, salt_path: str) -> Fernet:
    salt = _load_or_create_salt(salt_path)
    key  = derive_key(password, salt)
    return Fernet(key)


# ── Module-level fernet (set once by server.py at startup) ───────────────────
# Used to encrypt audit-log details transparently. Set via set_fernet().

_audit_fernet: Fernet | None = None


def set_fernet(f: Fernet) -> None:
    """Register the Fernet used for encrypting audit-log details."""
    global _audit_fernet
    _audit_fernet = f


def _encrypt_details(value: str | None) -> str | None:
    if value is None or _audit_fernet is None:
        return value
    return _audit_fernet.encrypt(value.encode()).decode()


def _decrypt_details(value: str | None) -> str | None:
    """Decrypt; falls back to the raw value if it isn't valid Fernet ciphertext
    (covers legacy plaintext rows that pre-date this migration)."""
    if value is None or _audit_fernet is None:
        return value
    try:
        return _audit_fernet.decrypt(value.encode()).decode()
    except Exception:
        return value


def _migrate_audit_to_encrypted(con: sqlite3.Connection) -> int:
    """One-shot conversion of any legacy plaintext details to ciphertext.
    Idempotent — already-encrypted rows are detected and skipped.
    Returns the number of rows that were re-encrypted on this call."""
    if _audit_fernet is None:
        return 0
    rows = con.execute(
        "SELECT id, details FROM audit_log WHERE details IS NOT NULL"
    ).fetchall()
    migrated = 0
    for row_id, det in rows:
        try:
            _audit_fernet.decrypt(det.encode())
            continue        # already ciphertext
        except Exception:
            pass            # plaintext — encrypt it
        enc = _audit_fernet.encrypt(det.encode()).decode()
        con.execute("UPDATE audit_log SET details = ? WHERE id = ?", (enc, row_id))
        migrated += 1
    return migrated


# ── Schema ────────────────────────────────────────────────────────────────────

def init_db(db_path: str) -> None:
    # Same first-run protection as _load_or_create_salt — sqlite3.connect
    # will fail if the parent directory doesn't exist.
    Path(db_path).parent.mkdir(parents=True, exist_ok=True)
    con = _connect(db_path)
    # Persistent: once set, the DB file stays in WAL so readers never block on
    # a writer. (Backups must use the SQLite backup API — see backup.do_backup.)
    con.execute("PRAGMA journal_mode=WAL")

    con.execute("""
        CREATE TABLE IF NOT EXISTS records (
            id                   INTEGER PRIMARY KEY AUTOINCREMENT,
            patient_id           TEXT,
            patient_name         TEXT,
            serial_no            TEXT,
            date                 TEXT,
            paid_status          TEXT,
            total_charged        INTEGER,
            discount             INTEGER DEFAULT 0,
            balance              INTEGER,
            agent_id             TEXT,
            processed_at         TEXT,
            phone_number         TEXT,
            whatsapp_flag        INTEGER DEFAULT 0,
            expected_report_time TEXT,
            contact_added_at     TEXT,
            contact_added_by     TEXT,
            report_ready         INTEGER DEFAULT 0,
            report_path          TEXT,
            report_raw_path      TEXT,
            report_uploaded_at   TEXT,
            report_uploaded_by   TEXT,
            report_sent          INTEGER DEFAULT 0,
            report_sent_at       TEXT,
            report_sent_by       TEXT,
            created_at           TEXT DEFAULT (datetime('now','localtime')),
            updated_at           TEXT DEFAULT (datetime('now','localtime')),
            blob                 BLOB NOT NULL
        )
    """)

    # Every time a record is updated, the old version is pushed here first.
    con.execute("""
        CREATE TABLE IF NOT EXISTS record_history (
            id            INTEGER PRIMARY KEY AUTOINCREMENT,
            record_id     INTEGER NOT NULL,
            version       INTEGER NOT NULL,
            paid_status   TEXT,
            total_charged INTEGER,
            balance       INTEGER,
            recorded_at   TEXT DEFAULT (datetime('now','localtime')),
            blob          BLOB NOT NULL,
            FOREIGN KEY (record_id) REFERENCES records(id)
        )
    """)
    con.execute(
        "CREATE INDEX IF NOT EXISTS idx_history_rid ON record_history(record_id)"
    )

    # Migrations for DBs created before these columns existed
    for ddl in (
        "ALTER TABLE records ADD COLUMN updated_at TEXT DEFAULT (datetime('now','localtime'))",
        # discount kept NULL on existing rows so backfill_discount() can fill it
        # from the encrypted blob once, at startup (new rows set it explicitly).
        "ALTER TABLE records ADD COLUMN discount             INTEGER",
        "ALTER TABLE records ADD COLUMN agent_id             TEXT",
        "ALTER TABLE records ADD COLUMN processed_at         TEXT",
        "ALTER TABLE records ADD COLUMN patient_id           TEXT",
        "ALTER TABLE records ADD COLUMN patient_name         TEXT",
        "ALTER TABLE records ADD COLUMN phone_number         TEXT",
        "ALTER TABLE records ADD COLUMN whatsapp_flag        INTEGER DEFAULT 0",
        "ALTER TABLE records ADD COLUMN expected_report_time TEXT",
        "ALTER TABLE records ADD COLUMN contact_added_at     TEXT",
        "ALTER TABLE records ADD COLUMN contact_added_by     TEXT",
        "ALTER TABLE records ADD COLUMN report_ready         INTEGER DEFAULT 0",
        "ALTER TABLE records ADD COLUMN report_path          TEXT",
        "ALTER TABLE records ADD COLUMN report_raw_path      TEXT",
        "ALTER TABLE records ADD COLUMN report_uploaded_at   TEXT",
        "ALTER TABLE records ADD COLUMN report_uploaded_by   TEXT",
        "ALTER TABLE records ADD COLUMN report_sent          INTEGER DEFAULT 0",
        "ALTER TABLE records ADD COLUMN report_sent_at       TEXT",
        "ALTER TABLE records ADD COLUMN report_sent_by       TEXT",
    ):
        try:
            con.execute(ddl)
        except Exception:
            pass

    con.execute("CREATE INDEX IF NOT EXISTS idx_date         ON records(date)")
    con.execute("CREATE INDEX IF NOT EXISTS idx_serial       ON records(serial_no)")
    con.execute("CREATE INDEX IF NOT EXISTS idx_patient_id   ON records(patient_id)")
    con.execute("CREATE INDEX IF NOT EXISTS idx_patient_name ON records(patient_name)")
    con.execute("CREATE INDEX IF NOT EXISTS idx_report_ready ON records(report_ready)")

    # ── Pending reports (couldn't match yet — record not in DB) ───────────
    con.execute("""
        CREATE TABLE IF NOT EXISTS pending_reports (
            id              INTEGER PRIMARY KEY AUTOINCREMENT,
            patient_id      TEXT NOT NULL,
            patient_name    TEXT,
            age             TEXT,
            gender          TEXT,
            file_path       TEXT NOT NULL,
            agent_id        TEXT,
            first_received  TEXT DEFAULT (datetime('now','localtime')),
            last_attempt    TEXT DEFAULT (datetime('now','localtime')),
            attempts        INTEGER DEFAULT 0,
            status          TEXT DEFAULT 'pending'
        )
    """)
    con.execute("CREATE INDEX IF NOT EXISTS idx_pending_pid    ON pending_reports(patient_id)")
    con.execute("CREATE INDEX IF NOT EXISTS idx_pending_status ON pending_reports(status)")

    # ── Users (web + mobile app login) ────────────────────────────────────
    con.execute("""
        CREATE TABLE IF NOT EXISTS users (
            id              INTEGER PRIMARY KEY AUTOINCREMENT,
            username        TEXT NOT NULL UNIQUE,
            password_hash   TEXT NOT NULL,
            role            TEXT NOT NULL CHECK (role IN ('owner','staff')),
            full_name       TEXT,
            active          INTEGER DEFAULT 1,
            created_at      TEXT DEFAULT (datetime('now','localtime')),
            last_login_at   TEXT
        )
    """)
    con.execute("CREATE INDEX IF NOT EXISTS idx_users_username ON users(username)")
    # Migration: single active session per user. The current session_id is
    # embedded in every access token; rotating it invalidates other devices.
    try:
        con.execute("ALTER TABLE users ADD COLUMN session_id TEXT")
    except Exception:
        pass

    # ── API keys (agent PCs authentication) ───────────────────────────────
    con.execute("""
        CREATE TABLE IF NOT EXISTS api_keys (
            id              INTEGER PRIMARY KEY AUTOINCREMENT,
            agent_id        TEXT NOT NULL UNIQUE,
            key_hash        TEXT NOT NULL,
            description     TEXT,
            active          INTEGER DEFAULT 1,
            created_at      TEXT DEFAULT (datetime('now','localtime')),
            last_seen_at    TEXT,
            last_seen_ip    TEXT
        )
    """)
    con.execute("CREATE INDEX IF NOT EXISTS idx_apikeys_agent ON api_keys(agent_id)")

    # ── Refresh tokens (for JWT refresh flow) ─────────────────────────────
    con.execute("""
        CREATE TABLE IF NOT EXISTS refresh_tokens (
            id              INTEGER PRIMARY KEY AUTOINCREMENT,
            user_id         INTEGER NOT NULL,
            token_hash      TEXT NOT NULL,
            expires_at      TEXT NOT NULL,
            created_at      TEXT DEFAULT (datetime('now','localtime')),
            revoked         INTEGER DEFAULT 0,
            FOREIGN KEY (user_id) REFERENCES users(id)
        )
    """)
    con.execute("CREATE INDEX IF NOT EXISTS idx_refresh_user ON refresh_tokens(user_id)")
    con.execute("CREATE INDEX IF NOT EXISTS idx_refresh_hash ON refresh_tokens(token_hash)")

    # ── System settings (single-row key/value config) ─────────────────────
    con.execute("""
        CREATE TABLE IF NOT EXISTS system_settings (
            key        TEXT PRIMARY KEY,
            value      TEXT NOT NULL,
            updated_at TEXT DEFAULT (datetime('now','localtime')),
            updated_by TEXT
        )
    """)

    # ── Audit log (every action, by user or agent) ────────────────────────
    con.execute("""
        CREATE TABLE IF NOT EXISTS audit_log (
            id              INTEGER PRIMARY KEY AUTOINCREMENT,
            timestamp       TEXT DEFAULT (datetime('now','localtime')),
            actor_type      TEXT NOT NULL CHECK (actor_type IN ('user','agent','system')),
            actor_id        TEXT NOT NULL,
            actor_name      TEXT,
            action          TEXT NOT NULL,
            entity_type     TEXT,
            entity_id       TEXT,
            details         TEXT,
            ip_address      TEXT
        )
    """)
    con.execute("CREATE INDEX IF NOT EXISTS idx_audit_time   ON audit_log(timestamp)")
    con.execute("CREATE INDEX IF NOT EXISTS idx_audit_actor  ON audit_log(actor_id)")

    # ── Agent health (latest snapshot of each agent's stuck/failed items) ──
    con.execute("""
        CREATE TABLE IF NOT EXISTS agent_health (
            agent_id    TEXT PRIMARY KEY,
            snapshot    TEXT NOT NULL,
            updated_at  TEXT DEFAULT (datetime('now','localtime'))
        )
    """)
    # Owner "delete this stuck item" requests, reconciled by the agent on its
    # next health POST (the agent deletes the queue row / failed file, so it
    # stops retrying, then it drops out of the snapshot and we prune the row).
    con.execute("""
        CREATE TABLE IF NOT EXISTS agent_cancellations (
            id           INTEGER PRIMARY KEY AUTOINCREMENT,
            agent_id     TEXT NOT NULL,
            item_type    TEXT NOT NULL,
            item_id      TEXT NOT NULL,
            requested_at TEXT DEFAULT (datetime('now','localtime')),
            UNIQUE (agent_id, item_type, item_id)
        )
    """)
    con.execute("CREATE INDEX IF NOT EXISTS idx_audit_entity ON audit_log(entity_type, entity_id)")

    # One-time migration: encrypt any legacy plaintext audit details
    n = _migrate_audit_to_encrypted(con)
    if n:
        con.commit()

    con.commit()
    con.close()


# ── System settings (key/value) ───────────────────────────────────────────────

def set_setting(db_path: str, key: str, value: str, updated_by: str = None) -> None:
    con = _connect(db_path)
    con.execute(
        """INSERT INTO system_settings (key, value, updated_by) VALUES (?, ?, ?)
           ON CONFLICT(key) DO UPDATE SET
             value      = excluded.value,
             updated_by = excluded.updated_by,
             updated_at = datetime('now','localtime')""",
        (key, value, updated_by),
    )
    con.commit()
    con.close()


def get_setting(db_path: str, key: str) -> str | None:
    con = _connect(db_path)
    row = con.execute(
        "SELECT value FROM system_settings WHERE key = ?", (key,)
    ).fetchone()
    con.close()
    return row[0] if row else None


# ── Users ─────────────────────────────────────────────────────────────────────

def create_user(
    db_path: str,
    username: str,
    password_hash: str,
    role: str,
    full_name: str = None,
) -> int:
    con = _connect(db_path)
    cur = con.execute(
        "INSERT INTO users (username, password_hash, role, full_name) "
        "VALUES (?, ?, ?, ?)",
        (username, password_hash, role, full_name),
    )
    user_id = cur.lastrowid
    con.commit()
    con.close()
    return user_id


def get_user_by_username(db_path: str, username: str) -> dict | None:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        "SELECT * FROM users WHERE username = ?", (username,)
    ).fetchone()
    con.close()
    return dict(row) if row else None


def get_user_by_id(db_path: str, user_id: int) -> dict | None:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        "SELECT * FROM users WHERE id = ?", (user_id,)
    ).fetchone()
    con.close()
    return dict(row) if row else None


def list_users(db_path: str) -> list[dict]:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    rows = con.execute(
        "SELECT id, username, role, full_name, active, created_at, last_login_at "
        "FROM users ORDER BY id"
    ).fetchall()
    con.close()
    return [dict(r) for r in rows]


def update_user(db_path: str, user_id: int, **fields) -> bool:
    allowed = {"password_hash", "role", "full_name", "active"}
    fields = {k: v for k, v in fields.items() if k in allowed}
    if not fields:
        return False
    set_clause = ", ".join(f"{k}=?" for k in fields)
    con = _connect(db_path)
    con.execute(
        f"UPDATE users SET {set_clause} WHERE id=?",
        list(fields.values()) + [user_id],
    )
    con.commit()
    con.close()
    return True


def touch_user_login(db_path: str, user_id: int) -> None:
    con = _connect(db_path)
    con.execute(
        "UPDATE users SET last_login_at = datetime('now','localtime') WHERE id=?",
        (user_id,),
    )
    con.commit()
    con.close()


# ── API keys (agents) ─────────────────────────────────────────────────────────

def create_api_key(
    db_path: str,
    agent_id: str,
    key_hash: str,
    description: str = None,
) -> int:
    con = _connect(db_path)
    # Use upsert so a previously-revoked agent_id can be reissued without
    # hitting the UNIQUE constraint on agent_id.
    cur = con.execute(
        """
        INSERT INTO api_keys (agent_id, key_hash, description, active, created_at,
                              last_seen_at, last_seen_ip)
        VALUES (?, ?, ?, 1, datetime('now','localtime'), NULL, NULL)
        ON CONFLICT(agent_id) DO UPDATE SET
            key_hash    = excluded.key_hash,
            description = excluded.description,
            active      = 1,
            created_at  = datetime('now','localtime'),
            last_seen_at = NULL,
            last_seen_ip = NULL
        """,
        (agent_id, key_hash, description),
    )
    key_id = cur.lastrowid
    con.commit()
    con.close()
    return key_id


def get_api_key_by_agent(db_path: str, agent_id: str) -> dict | None:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        "SELECT * FROM api_keys WHERE agent_id = ? AND active = 1",
        (agent_id,),
    ).fetchone()
    con.close()
    return dict(row) if row else None


def list_api_keys(db_path: str) -> list[dict]:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    rows = con.execute(
        "SELECT id, agent_id, description, active, created_at, last_seen_at, last_seen_ip "
        "FROM api_keys ORDER BY id"
    ).fetchall()
    con.close()
    return [dict(r) for r in rows]


def touch_api_key(db_path: str, agent_id: str, ip: str) -> None:
    con = _connect(db_path)
    con.execute(
        "UPDATE api_keys SET last_seen_at = datetime('now','localtime'), "
        "last_seen_ip = ? WHERE agent_id = ?",
        (ip, agent_id),
    )
    con.commit()
    con.close()


# ── Refresh tokens ────────────────────────────────────────────────────────────

def store_refresh_token(
    db_path: str,
    user_id: int,
    token_hash: str,
    expires_at: str,
) -> None:
    con = _connect(db_path)
    con.execute(
        "INSERT INTO refresh_tokens (user_id, token_hash, expires_at) "
        "VALUES (?, ?, ?)",
        (user_id, token_hash, expires_at),
    )
    con.commit()
    con.close()


def get_refresh_token(db_path: str, token_hash: str) -> dict | None:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        "SELECT * FROM refresh_tokens WHERE token_hash = ? AND revoked = 0",
        (token_hash,),
    ).fetchone()
    con.close()
    return dict(row) if row else None


def revoke_refresh_token(db_path: str, token_hash: str) -> None:
    con = _connect(db_path)
    con.execute(
        "UPDATE refresh_tokens SET revoked = 1 WHERE token_hash = ?",
        (token_hash,),
    )
    con.commit()
    con.close()


def revoke_all_user_tokens(db_path: str, user_id: int) -> None:
    con = _connect(db_path)
    con.execute(
        "UPDATE refresh_tokens SET revoked = 1 WHERE user_id = ?",
        (user_id,),
    )
    con.commit()
    con.close()


# ── Single session ────────────────────────────────────────────────────────────

def set_user_session(db_path: str, user_id: int, session_id: str | None) -> None:
    """Set the user's current session id. Any access token carrying a different
    id is rejected by auth, so this is how we invalidate other devices."""
    con = _connect(db_path)
    con.execute("UPDATE users SET session_id = ? WHERE id = ?", (session_id, user_id))
    con.commit()
    con.close()


def count_active_sessions(db_path: str, user_id: int) -> int:
    """Number of live (non-revoked, non-expired) refresh tokens for the user —
    i.e. how many devices currently hold a session."""
    con = _connect(db_path)
    rows = con.execute(
        "SELECT expires_at FROM refresh_tokens WHERE user_id = ? AND revoked = 0",
        (user_id,),
    ).fetchall()
    con.close()
    now = dt.datetime.now(dt.timezone.utc)
    n = 0
    for (exp,) in rows:
        try:
            if dt.datetime.fromisoformat(exp) > now:
                n += 1
        except Exception:
            n += 1  # unparseable expiry → count it to be safe
    return n


# ── Audit log ─────────────────────────────────────────────────────────────────

def log_audit(
    db_path: str,
    actor_type: str,
    actor_id: str,
    actor_name: str,
    action: str,
    entity_type: str = None,
    entity_id: str = None,
    details: str = None,
    ip_address: str = None,
) -> None:
    """Append an audit row. The `details` field is encrypted at rest using the
    same Fernet that protects records — only this server (with its salt + db
    password) can read it back."""
    enc_details = _encrypt_details(details)
    con = _connect(db_path)
    con.execute(
        "INSERT INTO audit_log "
        "(actor_type, actor_id, actor_name, action, entity_type, entity_id, details, ip_address) "
        "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        (actor_type, actor_id, actor_name, action, entity_type, entity_id, enc_details, ip_address),
    )
    con.commit()
    con.close()


def get_audit_log(
    db_path: str,
    actor_id: str = None,
    entity_type: str = None,
    entity_id: str = None,
    limit: int = 100,
    offset: int = 0,
) -> list[dict]:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    where, params = [], []
    if actor_id:
        where.append("actor_id = ?")
        params.append(actor_id)
    if entity_type:
        where.append("entity_type = ?")
        params.append(entity_type)
    if entity_id:
        where.append("entity_id = ?")
        params.append(entity_id)
    clause = ("WHERE " + " AND ".join(where)) if where else ""
    rows = con.execute(
        f"SELECT * FROM audit_log {clause} ORDER BY id DESC LIMIT ? OFFSET ?",
        params + [limit, offset],
    ).fetchall()
    con.close()
    out = []
    for r in rows:
        d = dict(r)
        d["details"] = _decrypt_details(d.get("details"))
        out.append(d)
    return out


# ── CRUD ──────────────────────────────────────────────────────────────────────

def upsert_record(
    db_path: str,
    f: Fernet,
    data: dict,
    agent_id: str = None,
    processed_at: str = None,
) -> tuple[int, str]:
    """Insert or update a record matched by patient_id + date.

    patient_id is the big 10-digit identifier (e.g. 2606030003).
    serial_no is just the daily sequence counter and is NOT used for matching.

    Conflict resolution uses processed_at (when the agent processed the PDF):
      - newer processed_at → archives current to history, updates record
      - older processed_at → archives incoming to history, keeps current
      - first insert       → just stored

    Returns (record_id, action) where action ∈ {"inserted", "updated", "stale"}.
    """
    blob         = f.encrypt(json.dumps(data, ensure_ascii=False).encode())
    patient_id   = data.get("patient_id")
    patient_name = data.get("patient_name")
    serial_no    = data.get("serial_no")
    date         = data.get("date")

    if not patient_id:
        raise ValueError("upsert_record requires data['patient_id']")

    con = _connect(db_path)
    existing = con.execute(
        "SELECT id, paid_status, total_charged, balance, processed_at, blob "
        "FROM records WHERE patient_id = ? AND date = ?",
        (patient_id, date),
    ).fetchone()

    if existing:
        record_id          = existing[0]
        stored_processed_at = existing[4]

        # Decide which version is the "current" one based on processed_at
        incoming_is_newer = True   # default if no timestamps to compare
        if processed_at and stored_processed_at:
            incoming_is_newer = processed_at > stored_processed_at

        version = con.execute(
            "SELECT COUNT(*) FROM record_history WHERE record_id = ?", (record_id,)
        ).fetchone()[0] + 1

        if incoming_is_newer:
            # Archive the current (older) version, then overwrite with incoming
            con.execute(
                """INSERT INTO record_history
                   (record_id, version, paid_status, total_charged, balance, blob)
                   VALUES (?, ?, ?, ?, ?, ?)""",
                (record_id, version, existing[1], existing[2], existing[3], existing[5]),
            )
            con.execute(
                """UPDATE records
                   SET paid_status=?, total_charged=?, discount=?, balance=?, blob=?,
                       patient_name=?,
                       agent_id=?, processed_at=?,
                       updated_at=datetime('now','localtime')
                   WHERE id=?""",
                (data.get("paid_status"), data.get("total_charged", 0),
                 data.get("discount", 0), data.get("balance", 0), blob,
                 patient_name,
                 agent_id, processed_at, record_id),
            )
            con.commit()
            con.close()
            return record_id, "updated"

        # Stale arrival — archive the incoming version, keep current record
        con.execute(
            """INSERT INTO record_history
               (record_id, version, paid_status, total_charged, balance, blob)
               VALUES (?, ?, ?, ?, ?, ?)""",
            (record_id, version,
             data.get("paid_status"), data.get("total_charged", 0),
             data.get("balance", 0), blob),
        )
        con.commit()
        con.close()
        return record_id, "stale"

    cur = con.execute(
        """INSERT INTO records
           (patient_id, patient_name, serial_no, date,
            paid_status, total_charged, discount, balance,
            agent_id, processed_at, blob)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
        (patient_id, patient_name, serial_no, date, data.get("paid_status"),
         data.get("total_charged", 0), data.get("discount", 0), data.get("balance", 0),
         agent_id, processed_at, blob),
    )
    record_id = cur.lastrowid
    con.commit()
    con.close()
    return record_id, "inserted"


def update_record(db_path: str, f: Fernet, record_id: int, data: dict) -> bool:
    """Overwrite a record's data + index columns (manual owner edit). Archives the
    current version to record_history first. Returns True if a row was updated."""
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        "SELECT paid_status, total_charged, balance, blob FROM records WHERE id = ?",
        (record_id,),
    ).fetchone()
    if not row:
        con.close()
        return False

    version = con.execute(
        "SELECT COUNT(*) FROM record_history WHERE record_id = ?", (record_id,)
    ).fetchone()[0] + 1
    con.execute(
        """INSERT INTO record_history
           (record_id, version, paid_status, total_charged, balance, blob)
           VALUES (?, ?, ?, ?, ?, ?)""",
        (record_id, version, row["paid_status"], row["total_charged"],
         row["balance"], row["blob"]),
    )

    blob = f.encrypt(json.dumps(data, ensure_ascii=False).encode())
    con.execute(
        """UPDATE records
           SET patient_id=?, patient_name=?, serial_no=?, date=?,
               paid_status=?, total_charged=?, discount=?, balance=?,
               blob=?, updated_at=datetime('now','localtime')
           WHERE id=?""",
        (data.get("patient_id"), data.get("patient_name"), data.get("serial_no"),
         data.get("date"), data.get("paid_status"),
         data.get("total_charged", 0), data.get("discount", 0), data.get("balance", 0),
         blob, record_id),
    )
    con.commit()
    con.close()
    return True


def delete_record(db_path: str, record_id: int) -> list[str] | None:
    """Hard-delete a record and its history. Returns the report file paths to
    clean up on disk, or None if the record did not exist."""
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        "SELECT report_path, report_raw_path FROM records WHERE id = ?",
        (record_id,),
    ).fetchone()
    if not row:
        con.close()
        return None
    files = [row["report_path"], row["report_raw_path"]]
    con.execute("DELETE FROM record_history WHERE record_id = ?", (record_id,))
    con.execute("DELETE FROM records WHERE id = ?", (record_id,))
    con.commit()
    con.close()
    return [p for p in files if p]


def get_records(
    db_path: str,
    date: str        = None,
    paid_status: str = None,
    search: str      = None,
    report_status: str = None,   # 'ready' | 'pending' | 'sent'
    limit: int       = 100,
    offset: int      = 0,
) -> tuple[list[dict], int]:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row

    where, params = [], []
    if date:
        where.append("date = ?")
        params.append(date)
    if paid_status == "paid":
        where.append("balance = 0")
    elif paid_status == "due":
        where.append("balance > 0")
    elif paid_status:
        where.append("paid_status = ?")
        params.append(paid_status)
    if search:
        # Substring match on either name or patient_id (case-insensitive)
        where.append(
            "(LOWER(patient_name) LIKE ? OR LOWER(patient_id) LIKE ? "
            "OR LOWER(serial_no) LIKE ?)"
        )
        like = f"%{search.lower()}%"
        params.extend([like, like, like])
    if report_status == "ready":
        where.append("report_ready = 1 AND report_sent = 0")
    elif report_status == "pending":
        where.append("report_ready = 0")
    elif report_status == "sent":
        where.append("report_sent = 1")

    clause = ("WHERE " + " AND ".join(where)) if where else ""

    rows = [
        dict(r)
        for r in con.execute(
            f"SELECT id, patient_id, patient_name, serial_no, date, paid_status, "
            f"total_charged, discount, balance, "
            f"phone_number, whatsapp_flag, expected_report_time, "
            f"report_ready, report_uploaded_at, "
            f"report_sent, report_sent_at, "
            f"created_at, updated_at "
            f"FROM records {clause} ORDER BY id DESC LIMIT ? OFFSET ?",
            params + [limit, offset],
        ).fetchall()
    ]
    total = con.execute(
        f"SELECT COUNT(*) FROM records {clause}", params
    ).fetchone()[0]

    con.close()
    return rows, total


def get_record(db_path: str, f: Fernet, record_id: int) -> dict | None:
    """Return the full decrypted record + all plaintext meta fields.

    The blob holds the patient/tests/financial body; the plaintext columns
    hold contact info and report status — merge both so the GUI/app can
    render everything from a single query.
    """
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        """SELECT id, patient_id, patient_name, serial_no, date, paid_status,
                  total_charged, balance, agent_id, processed_at,
                  phone_number, whatsapp_flag, expected_report_time,
                  contact_added_at, contact_added_by,
                  report_ready, report_path, report_raw_path,
                  report_uploaded_at, report_uploaded_by,
                  report_sent, report_sent_at, report_sent_by,
                  created_at, updated_at, blob
           FROM records WHERE id = ?""",
        (record_id,),
    ).fetchone()
    con.close()
    if not row:
        return None

    data = json.loads(f.decrypt(row["blob"]))
    # Plaintext meta fields override any stale values in the blob
    for k in (
        "id", "patient_id", "patient_name", "serial_no", "date",
        "paid_status", "total_charged", "balance",
        "agent_id", "processed_at",
        "phone_number", "expected_report_time",
        "contact_added_at", "contact_added_by",
        "report_path", "report_raw_path", "report_uploaded_at", "report_uploaded_by",
        "report_sent_at", "report_sent_by",
        "created_at", "updated_at",
    ):
        data[k] = row[k]
    data["whatsapp_flag"] = bool(row["whatsapp_flag"])
    data["report_ready"]  = bool(row["report_ready"])
    data["report_sent"]   = bool(row["report_sent"])
    return data


def get_record_history(db_path: str, f: Fernet, record_id: int) -> list[dict]:
    """Return all archived versions for a record, oldest first.

    Each entry is the decrypted patient data with extra keys:
        _version     — version number (1 = original, 2 = first update, …)
        _recorded_at — when this version was captured (i.e. when it was superseded)
    """
    con = _connect(db_path)
    rows = con.execute(
        "SELECT blob, version, recorded_at FROM record_history "
        "WHERE record_id = ? ORDER BY version",
        (record_id,),
    ).fetchall()
    con.close()

    result = []
    for blob, version, recorded_at in rows:
        entry = json.loads(f.decrypt(blob))
        entry["_version"]     = version
        entry["_recorded_at"] = recorded_at
        result.append(entry)
    return result


def backfill_discount(db_path: str, f: Fernet) -> int:
    """One-time fill of the discount column for rows created before it existed
    (discount IS NULL). Reads each record's blob, writes its discount, so
    revenue = payable is correct for historical records too. Cheap after the
    first run (no NULL rows remain). Returns the number of rows filled."""
    con = _connect(db_path)
    rows = con.execute("SELECT id, blob FROM records WHERE discount IS NULL").fetchall()
    filled = 0
    for rid, blob in rows:
        try:
            disc = int(json.loads(f.decrypt(blob).decode()).get("discount") or 0)
        except Exception:
            disc = 0
        con.execute("UPDATE records SET discount=? WHERE id=?", (disc, rid))
        filled += 1
    con.commit()
    con.close()
    return filled


def get_stats(db_path: str, revenue_days: int = 30) -> dict:
    con = _connect(db_path)
    def scalar(q, *p):
        return con.execute(q, p).fetchone()[0] or 0

    total_records = scalar("SELECT COUNT(*) FROM records")
    # Revenue = PAYABLE: what the clinic earned after discounts
    # (total_charged − discount), regardless of how much is collected yet.
    # Collected is the part actually received; dues are the rest.
    total_revenue     = scalar("SELECT SUM(total_charged - COALESCE(discount,0)) FROM records")
    total_collected   = scalar("SELECT SUM(total_charged - COALESCE(discount,0) - balance) FROM records")
    total_discount    = scalar("SELECT SUM(COALESCE(discount,0)) FROM records")
    total_charged_all = scalar("SELECT SUM(total_charged) FROM records")

    result = {
        "total_records":   total_records,
        "total_revenue":   total_revenue,      # payable (charged − discount)
        "total_collected": total_collected,    # actually received so far
        "total_discount":  total_discount,     # total discounts given
        "total_charged":   total_charged_all,  # gross, before discount
        "total_due":       scalar("SELECT SUM(balance) FROM records WHERE balance > 0"),
        "due_count":       scalar("SELECT COUNT(*) FROM records WHERE balance > 0"),
        "today_records":   scalar(
            "SELECT COUNT(*) FROM records "
            "WHERE date = strftime('%d/%m/%Y','now','localtime')"
        ),
        "today_revenue":   scalar(
            "SELECT SUM(total_charged - COALESCE(discount,0)) FROM records "
            "WHERE date = strftime('%d/%m/%Y','now','localtime')"
        ),
        # Report pipeline counts
        "reports_ready":    scalar(
            "SELECT COUNT(*) FROM records WHERE report_ready = 1 AND report_sent = 0"
        ),
        "reports_pending":  scalar(
            "SELECT COUNT(*) FROM pending_reports WHERE status = 'pending'"
        ),
        "reports_mismatch": scalar(
            "SELECT COUNT(*) FROM pending_reports WHERE status = 'mismatch'"
        ),
        "reports_stuck":    scalar(
            "SELECT COUNT(*) FROM pending_reports WHERE status IN ('stuck','expired')"
        ),
        "reports_sent_today": scalar(
            "SELECT COUNT(*) FROM records "
            "WHERE report_sent = 1 AND DATE(report_sent_at) = DATE('now','localtime')"
        ),
        # Business metrics
        # Average payable per bill (after discount).
        "avg_bill_value": round(total_revenue / total_records, 2) if total_records else 0,
        # collected ÷ payable across all records (0..1)
        "collection_rate": round(total_collected / total_revenue, 4) if total_revenue else 0,
    }

    # Dues aging — bucket outstanding balance by record age. created_at is
    # always present (ISO), so we use it for a robust age; rows with a missing
    # age fall into the oldest bucket so the buckets always sum to total_due.
    aging = con.execute(
        """
        SELECT
          SUM(CASE WHEN age <= 7              THEN balance ELSE 0 END),
          SUM(CASE WHEN age > 7 AND age <= 30 THEN balance ELSE 0 END),
          SUM(CASE WHEN age > 30 OR age IS NULL THEN balance ELSE 0 END)
        FROM (
          SELECT balance,
            CAST(julianday('now','localtime') - julianday(created_at) AS INTEGER) AS age
          FROM records WHERE balance > 0
        )
        """
    ).fetchone()
    result["dues_0_7"]     = aging[0] or 0
    result["dues_8_30"]    = aging[1] or 0
    result["dues_30_plus"] = aging[2] or 0

    # Daily revenue, attributed to the booking date (DD/MM/YYYY → ISO) to match
    # today_revenue. Gap-filled in Python so the sparkline has continuous points.
    rows = con.execute(
        """
        SELECT
          substr(date,7,4)||'-'||substr(date,4,2)||'-'||substr(date,1,2) AS iso,
          SUM(total_charged - COALESCE(discount,0)) AS revenue,
          COUNT(*) AS bookings,
          SUM(CASE WHEN balance > 0 THEN balance ELSE 0 END) AS due,
          SUM(CASE WHEN balance > 0 THEN 1 ELSE 0 END) AS due_count
        FROM records
        WHERE date IS NOT NULL AND length(date) = 10
        GROUP BY iso
        """
    ).fetchall()
    con.close()

    by_day = {r[0]: (r[1] or 0, r[2] or 0) for r in rows}
    today = dt.date.today()
    series = []
    for i in range(revenue_days - 1, -1, -1):
        iso = (today - dt.timedelta(days=i)).isoformat()
        rev, bk = by_day.get(iso, (0, 0))
        series.append({"date": iso, "revenue": rev, "bookings": bk})
    result["revenue_series"] = series

    # What is still owed for the bookings of each day the apps show (the series,
    # and the current month, which can begin a day earlier). Without this they
    # have to download every unpaid record just to add it up.
    first = min(today.replace(day=1), today - dt.timedelta(days=revenue_days - 1)).isoformat()
    result["dues_by_day"] = [
        {"date": r[0], "amount": r[3], "count": r[4]}
        for r in sorted(rows, key=lambda r: r[0]) if r[4] and first <= r[0] <= today.isoformat()
    ]

    return result


# ── Contact details ───────────────────────────────────────────────────────────

def get_record_id_by_patient(db_path: str, patient_id: str, date: str) -> int | None:
    con = _connect(db_path)
    row = con.execute(
        "SELECT id FROM records WHERE patient_id = ? AND date = ?",
        (patient_id, date),
    ).fetchone()
    con.close()
    return row[0] if row else None


def update_contact(
    db_path: str,
    record_id: int,
    phone_number: str = None,
    whatsapp_flag: bool = None,
    expected_report_time: str = None,
    actor_name: str = None,
) -> bool:
    """Update contact fields for a record. Only non-None fields are written."""
    sets, vals = [], []
    if phone_number is not None:
        sets.append("phone_number = ?")
        vals.append(phone_number)
    if whatsapp_flag is not None:
        sets.append("whatsapp_flag = ?")
        vals.append(1 if whatsapp_flag else 0)
    if expected_report_time is not None:
        sets.append("expected_report_time = ?")
        vals.append(expected_report_time)
    if not sets:
        return False
    sets.append("contact_added_at = datetime('now','localtime')")
    if actor_name is not None:
        sets.append("contact_added_by = ?")
        vals.append(actor_name)
    sets.append("updated_at = datetime('now','localtime')")

    con = _connect(db_path)
    cur = con.execute(
        f"UPDATE records SET {', '.join(sets)} WHERE id = ?",
        vals + [record_id],
    )
    con.commit()
    ok = cur.rowcount > 0
    con.close()
    return ok


# ── Reports ───────────────────────────────────────────────────────────────────

def find_record_by_patient_id(
    db_path: str, f: Fernet, patient_id: str,
) -> list[dict]:
    """Return all records matching patient_id, decrypted.

    Used by the report ingest to find candidate records and verify
    name + age + gender match what's in the filename.
    """
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    rows = con.execute(
        "SELECT id, patient_id, serial_no, date, blob, report_ready, report_path "
        "FROM records WHERE patient_id = ?",
        (patient_id,),
    ).fetchall()
    con.close()

    result = []
    for r in rows:
        entry = json.loads(f.decrypt(r["blob"]))
        entry["id"]            = r["id"]
        entry["patient_id"]    = r["patient_id"]
        entry["serial_no"]     = r["serial_no"]
        entry["date"]          = r["date"]
        entry["report_ready"]  = bool(r["report_ready"])
        entry["report_path"]   = r["report_path"]
        result.append(entry)
    return result


def mark_report_sent(
    db_path: str,
    record_id: int,
    sent_by: str,
) -> bool:
    """Flip report_sent=1 for a record. Returns True if a row was updated."""
    con = _connect(db_path)
    cur = con.execute(
        """UPDATE records
           SET report_sent = 1,
               report_sent_at = datetime('now','localtime'),
               report_sent_by = ?,
               updated_at = datetime('now','localtime')
           WHERE id = ? AND report_ready = 1""",
        (sent_by, record_id),
    )
    con.commit()
    ok = cur.rowcount > 0
    con.close()
    return ok


def link_report(
    db_path: str,
    record_id: int,
    report_path: str,
    uploaded_by_agent_id: str,
    report_raw_path: str | None = None,
) -> bool:
    """Mark a record as having a report. Returns True if updated.

    report_path is the branded copy (viewed / shared / sent); report_raw_path is
    the un-branded original (printed on the clinic's own letterhead)."""
    con = _connect(db_path)
    cur = con.execute(
        """UPDATE records
           SET report_ready = 1,
               report_path = ?,
               report_raw_path = ?,
               report_uploaded_at = datetime('now','localtime'),
               report_uploaded_by = ?,
               updated_at = datetime('now','localtime')
           WHERE id = ?""",
        (report_path, report_raw_path, uploaded_by_agent_id, record_id),
    )
    con.commit()
    ok = cur.rowcount > 0
    con.close()
    return ok


# ── Pending reports ───────────────────────────────────────────────────────────

def enqueue_pending_report(
    db_path: str,
    patient_id: str,
    patient_name: str,
    age: str,
    gender: str,
    file_path: str,
    agent_id: str,
) -> int:
    con = _connect(db_path)
    cur = con.execute(
        """INSERT INTO pending_reports
           (patient_id, patient_name, age, gender, file_path, agent_id)
           VALUES (?, ?, ?, ?, ?, ?)""",
        (patient_id, patient_name, age, gender, file_path, agent_id),
    )
    pid = cur.lastrowid
    con.commit()
    con.close()
    return pid


def list_pending_reports(db_path: str, status: str = "pending") -> list[dict]:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    rows = con.execute(
        "SELECT * FROM pending_reports WHERE status = ? ORDER BY id",
        (status,),
    ).fetchall()
    con.close()
    return [dict(r) for r in rows]


def mark_pending_attempted(db_path: str, pending_id: int) -> None:
    con = _connect(db_path)
    con.execute(
        "UPDATE pending_reports SET attempts = attempts + 1, "
        "last_attempt = datetime('now','localtime') WHERE id = ?",
        (pending_id,),
    )
    con.commit()
    con.close()


def update_pending_status(db_path: str, pending_id: int, status: str) -> None:
    con = _connect(db_path)
    con.execute(
        "UPDATE pending_reports SET status = ? WHERE id = ?",
        (status, pending_id),
    )
    con.commit()
    con.close()


def get_pending_report(db_path: str, pending_id: int) -> dict | None:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        "SELECT * FROM pending_reports WHERE id = ?", (pending_id,),
    ).fetchone()
    con.close()
    return dict(row) if row else None


# ── Agent health + owner cancellations of stuck items ─────────────────────────

def upsert_agent_health(db_path: str, agent_id: str, snapshot_json: str) -> None:
    con = _connect(db_path)
    con.execute(
        """INSERT INTO agent_health (agent_id, snapshot, updated_at)
           VALUES (?, ?, datetime('now','localtime'))
           ON CONFLICT(agent_id) DO UPDATE SET
             snapshot   = excluded.snapshot,
             updated_at = excluded.updated_at""",
        (agent_id, snapshot_json),
    )
    con.commit()
    con.close()


def get_agent_health(db_path: str, agent_id: str) -> dict | None:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    row = con.execute(
        "SELECT agent_id, snapshot, updated_at FROM agent_health WHERE agent_id = ?",
        (agent_id,),
    ).fetchone()
    con.close()
    return dict(row) if row else None


def add_agent_cancellation(db_path: str, agent_id: str,
                           item_type: str, item_id: str) -> None:
    con = _connect(db_path)
    con.execute(
        "INSERT OR IGNORE INTO agent_cancellations (agent_id, item_type, item_id) "
        "VALUES (?, ?, ?)",
        (agent_id, item_type, item_id),
    )
    con.commit()
    con.close()


def get_agent_cancellations(db_path: str, agent_id: str) -> list[dict]:
    con = _connect(db_path)
    con.row_factory = sqlite3.Row
    rows = con.execute(
        "SELECT item_type, item_id FROM agent_cancellations WHERE agent_id = ?",
        (agent_id,),
    ).fetchall()
    con.close()
    return [dict(r) for r in rows]


def prune_agent_cancellations(db_path: str, agent_id: str,
                              alive: set[tuple]) -> None:
    """Drop cancellations whose item is no longer in the agent's latest snapshot
    (the agent has deleted it = the delete is done)."""
    con = _connect(db_path)
    rows = con.execute(
        "SELECT id, item_type, item_id FROM agent_cancellations WHERE agent_id = ?",
        (agent_id,),
    ).fetchall()
    for cid, itype, iid in rows:
        if (itype, iid) not in alive:
            con.execute("DELETE FROM agent_cancellations WHERE id = ?", (cid,))
    con.commit()
    con.close()
