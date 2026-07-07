"""
local_db.py — Agent-side SQLite for duplicate detection and outbound queue.

Two tables:

  records_index
    Lightweight 45-day cache of (serial_no, date) → record_type
    Used to determine if an incoming PDF is NEW or an UPDATE without
    having to ping the server.

  outbound_queue
    Holds every record/report POST that hasn't been confirmed by the
    server yet. Background sender drains this in processed_at order.
    Items removed only after HTTP 200.

No sensitive data is stored here — financial fields, patient details
and encrypted blobs all live on the server only.
"""

from __future__ import annotations

import json
import sqlite3
from datetime import datetime, timedelta
from pathlib import Path


def init_local_db(db_path: str) -> None:
    Path(db_path).parent.mkdir(parents=True, exist_ok=True)
    con = sqlite3.connect(db_path)

    # WAL is a persistent, file-level setting (survives restarts): it lets the
    # queue sender, the watchers' enqueue, and the health reporter's delete all
    # touch local.db concurrently without "database is locked" errors, and keeps
    # the DB consistent if the PC is powered off mid-write.
    con.execute("PRAGMA journal_mode=WAL")

    con.execute("""
        CREATE TABLE IF NOT EXISTS records_index (
            id           INTEGER PRIMARY KEY AUTOINCREMENT,
            patient_id   TEXT NOT NULL,
            serial_no    TEXT,
            date         TEXT NOT NULL,
            patient_name TEXT,
            first_seen   TEXT DEFAULT (datetime('now','localtime')),
            last_seen    TEXT DEFAULT (datetime('now','localtime')),
            UNIQUE (patient_id, date)
        )
    """)
    con.execute("CREATE INDEX IF NOT EXISTS idx_idx_pid    ON records_index(patient_id)")
    con.execute("CREATE INDEX IF NOT EXISTS idx_idx_date   ON records_index(date)")

    con.execute("""
        CREATE TABLE IF NOT EXISTS outbound_queue (
            id            INTEGER PRIMARY KEY AUTOINCREMENT,
            endpoint      TEXT NOT NULL,
            processed_at  TEXT NOT NULL,
            payload_json  TEXT NOT NULL,
            file_path     TEXT,
            attempts      INTEGER DEFAULT 0,
            last_error    TEXT,
            created_at    TEXT DEFAULT (datetime('now','localtime')),
            next_retry_at TEXT,
            sent_at       TEXT
        )
    """)
    # Migration for older queues that lack file_path
    try:
        con.execute("ALTER TABLE outbound_queue ADD COLUMN file_path TEXT")
    except Exception:
        pass
    con.execute(
        "CREATE INDEX IF NOT EXISTS idx_q_pending ON outbound_queue(sent_at, next_retry_at)"
    )

    con.commit()
    con.close()


# ── records_index ─────────────────────────────────────────────────────────────

def record_exists(db_path: str, patient_id: str, date: str) -> bool:
    """Return True if (patient_id, date) is already in the local cache."""
    con = sqlite3.connect(db_path)
    row = con.execute(
        "SELECT 1 FROM records_index WHERE patient_id = ? AND date = ?",
        (patient_id, date),
    ).fetchone()
    con.close()
    return row is not None


def mark_record_seen(
    db_path: str,
    patient_id: str,
    date: str,
    serial_no: str = None,
    patient_name: str = None,
) -> None:
    """Insert or refresh last_seen for the (patient_id, date) pair."""
    con = sqlite3.connect(db_path)
    con.execute(
        """INSERT INTO records_index (patient_id, serial_no, date, patient_name)
           VALUES (?, ?, ?, ?)
           ON CONFLICT(patient_id, date) DO UPDATE SET
             last_seen    = datetime('now','localtime'),
             serial_no    = COALESCE(excluded.serial_no, serial_no),
             patient_name = COALESCE(excluded.patient_name, patient_name)""",
        (patient_id, serial_no, date, patient_name),
    )
    con.commit()
    con.close()


def prune_records_index(db_path: str, days: int = 45) -> int:
    """Delete cache rows older than N days. Returns count deleted."""
    cutoff = (datetime.now() - timedelta(days=days)).strftime("%Y-%m-%d %H:%M:%S")
    con = sqlite3.connect(db_path)
    cur = con.execute(
        "DELETE FROM records_index WHERE first_seen < ?", (cutoff,)
    )
    deleted = cur.rowcount
    con.commit()
    con.close()
    return deleted


# ── outbound_queue ────────────────────────────────────────────────────────────

def enqueue(
    db_path: str,
    endpoint: str,
    processed_at: str,
    payload: dict,
    file_path: str = None,
) -> int:
    """Append a row to the outbound queue.

    If file_path is given, the sender will do a multipart upload with the
    payload fields as form data and the file as the 'file' field.
    """
    con = sqlite3.connect(db_path)
    cur = con.execute(
        """INSERT INTO outbound_queue (endpoint, processed_at, payload_json, file_path)
           VALUES (?, ?, ?, ?)""",
        (endpoint, processed_at, json.dumps(payload, ensure_ascii=False), file_path),
    )
    qid = cur.lastrowid
    con.commit()
    con.close()
    return qid


def fetch_pending(db_path: str, limit: int = 50) -> list[dict]:
    """Return unsent queue items ready for retry, oldest processed_at first."""
    now = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    con = sqlite3.connect(db_path)
    con.row_factory = sqlite3.Row
    rows = con.execute(
        """SELECT * FROM outbound_queue
           WHERE sent_at IS NULL
             AND (next_retry_at IS NULL OR next_retry_at <= ?)
           ORDER BY processed_at
           LIMIT ?""",
        (now, limit),
    ).fetchall()
    con.close()
    return [dict(r) for r in rows]


def mark_sent(db_path: str, queue_id: int) -> None:
    con = sqlite3.connect(db_path)
    con.execute(
        "UPDATE outbound_queue SET sent_at = datetime('now','localtime') WHERE id = ?",
        (queue_id,),
    )
    con.commit()
    con.close()


def mark_failed(
    db_path: str,
    queue_id: int,
    error: str,
    backoff_seconds: int,
) -> None:
    next_retry = (datetime.now() + timedelta(seconds=backoff_seconds)).strftime("%Y-%m-%d %H:%M:%S")
    con = sqlite3.connect(db_path)
    con.execute(
        """UPDATE outbound_queue
           SET attempts = attempts + 1,
               last_error = ?,
               next_retry_at = ?
           WHERE id = ?""",
        (error[:500], next_retry, queue_id),
    )
    con.commit()
    con.close()


def queue_stats(db_path: str) -> dict:
    con = sqlite3.connect(db_path)
    def s(q): return con.execute(q).fetchone()[0]
    result = {
        "pending":   s("SELECT COUNT(*) FROM outbound_queue WHERE sent_at IS NULL"),
        "sent":      s("SELECT COUNT(*) FROM outbound_queue WHERE sent_at IS NOT NULL"),
        "failed":    s("SELECT COUNT(*) FROM outbound_queue WHERE sent_at IS NULL AND attempts > 0"),
        "total":     s("SELECT COUNT(*) FROM outbound_queue"),
    }
    con.close()
    return result


def prune_sent_queue(db_path: str, days: int = 7) -> int:
    """Drop confirmed-sent queue items older than N days."""
    cutoff = (datetime.now() - timedelta(days=days)).strftime("%Y-%m-%d %H:%M:%S")
    con = sqlite3.connect(db_path)
    cur = con.execute(
        "DELETE FROM outbound_queue WHERE sent_at IS NOT NULL AND sent_at < ?",
        (cutoff,),
    )
    deleted = cur.rowcount
    con.commit()
    con.close()
    return deleted


def list_failing_queue(db_path: str) -> list[dict]:
    """Outbound items that have failed at least once and aren't sent — i.e. the
    ones stuck retrying. Surfaced to the owner via the health reporter."""
    con = sqlite3.connect(db_path)
    con.row_factory = sqlite3.Row
    rows = con.execute(
        """SELECT id, endpoint, payload_json, file_path, attempts, last_error,
                  created_at, next_retry_at
           FROM outbound_queue
           WHERE sent_at IS NULL AND attempts > 0
           ORDER BY created_at""",
    ).fetchall()
    con.close()
    return [dict(r) for r in rows]


def delete_queue_item(db_path: str, queue_id: int) -> str | None:
    """Delete one outbound item (the owner cancelled it so it stops retrying).
    Returns its file_path, if any, so the caller can remove the staged file."""
    con = sqlite3.connect(db_path)
    row = con.execute(
        "SELECT file_path FROM outbound_queue WHERE id = ?", (queue_id,)
    ).fetchone()
    con.execute("DELETE FROM outbound_queue WHERE id = ?", (queue_id,))
    con.commit()
    con.close()
    return row[0] if row else None
