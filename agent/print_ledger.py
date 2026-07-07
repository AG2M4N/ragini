"""
print_ledger.py — Host-side "have we printed this bill before?" ledger.

Lives on the ONE reception PC physically wired to the thermal printer
(has_printer=true). Because every booking slip from every agent is funnelled to
that PC's printer, its ledger is the single, COMPLETE record of what has been
printed — so it can decide the copy count correctly no matter which agent the
bill came from:

    first time a bill (patient_id + date) is printed  → entry_copies (2)
    every print after that (updates, reprints)         → 1

This is what fixes the multi-agent double-print: the decision is made once, on
the printer host, instead of independently on each agent's local cache (which
only knows what that one PC has seen).

Keyed on (patient_id, date) — the same identity the system uses to tell a NEW
booking from an UPDATE. `date` here is the compact YYYYMMDD form carried in the
slip filename (see fileutil.bill_basename / parse_bill_identity).
"""

import sqlite3
from datetime import datetime, timedelta
from pathlib import Path


def init_ledger(db_path: str) -> None:
    Path(db_path).parent.mkdir(parents=True, exist_ok=True)
    con = sqlite3.connect(db_path)
    con.execute(
        """CREATE TABLE IF NOT EXISTS print_ledger (
               patient_id TEXT NOT NULL,
               date       TEXT NOT NULL,
               first_at   TEXT DEFAULT (datetime('now','localtime')),
               last_at    TEXT DEFAULT (datetime('now','localtime')),
               prints     INTEGER DEFAULT 1,
               PRIMARY KEY (patient_id, date)
           )"""
    )
    con.commit()
    con.close()


def decide_copies(db_path: str, patient_id: str, date: str,
                  entry_copies: int = 2) -> int:
    """Atomically record a print and return how many copies to print.

    First print of (patient_id, date) → entry_copies; every print after → 1.
    The check-and-insert runs in one BEGIN IMMEDIATE transaction, so two agents
    printing the same brand-new bill at the same instant cannot both get the
    entry count — SQLite serialises the writers and exactly one sees "first".
    """
    con = sqlite3.connect(db_path, timeout=15)
    try:
        con.isolation_level = None          # we manage the transaction ourselves
        cur = con.cursor()
        cur.execute("BEGIN IMMEDIATE")
        row = cur.execute(
            "SELECT 1 FROM print_ledger WHERE patient_id=? AND date=?",
            (patient_id, date),
        ).fetchone()
        if row is None:
            cur.execute(
                "INSERT INTO print_ledger (patient_id, date) VALUES (?, ?)",
                (patient_id, date),
            )
            copies = max(1, int(entry_copies))
        else:
            cur.execute(
                "UPDATE print_ledger SET prints = prints + 1, "
                "last_at = datetime('now','localtime') "
                "WHERE patient_id=? AND date=?",
                (patient_id, date),
            )
            copies = 1
        cur.execute("COMMIT")
        return copies
    finally:
        con.close()


def flush_old(db_path: str, days: int) -> int:
    """Delete ledger rows whose first print is older than `days`. Returns count.

    Safe to call when the file does not exist yet (returns 0)."""
    if days <= 0 or not Path(db_path).exists():
        return 0
    cutoff = (datetime.now() - timedelta(days=days)).strftime("%Y-%m-%d %H:%M:%S")
    con = sqlite3.connect(db_path)
    cur = con.execute("DELETE FROM print_ledger WHERE first_at < ?", (cutoff,))
    deleted = cur.rowcount
    con.commit()
    con.close()
    return deleted
