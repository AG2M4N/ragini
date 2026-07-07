"""
backup.py — Daily automated backup of the database and salt file.

Uses APScheduler (BackgroundScheduler) to run at a configured wall-clock time.
Keeps the N most-recent backup pairs; older files are pruned automatically.
"""

import logging
import shutil
import sqlite3
from datetime import datetime
from pathlib import Path

from apscheduler.schedulers.background import BackgroundScheduler

log = logging.getLogger(__name__)
_scheduler: BackgroundScheduler | None = None


def do_backup(
    db_path: str,
    salt_path: str,
    backup_dir: str,
    keep_n: int = 30,
) -> None:
    bdir = Path(backup_dir)
    bdir.mkdir(parents=True, exist_ok=True)

    ts = datetime.now().strftime("%Y%m%d_%H%M%S")

    # Database: use SQLite's online backup API, not a file copy. In WAL mode the
    # latest commits can still be in the -wal sidecar, so copying just the .db
    # file could miss them or capture a torn state; .backup() takes a consistent
    # snapshot (and is safe to run while the server is writing).
    db_p = Path(db_path)
    if db_p.exists():
        dest = bdir / f"{db_p.stem}_{ts}{db_p.suffix}"
        src_con = sqlite3.connect(db_path, timeout=30)
        dst_con = sqlite3.connect(str(dest))
        try:
            with dst_con:
                src_con.backup(dst_con)
        finally:
            dst_con.close()
            src_con.close()
        log.info("Backup: %s → %s", db_p, dest)

    # Salt: a small static file — a plain copy is correct and simplest.
    salt_p = Path(salt_path)
    if salt_p.exists():
        dest = bdir / f"{salt_p.stem}_{ts}{salt_p.suffix}"
        shutil.copy2(salt_p, dest)
        log.info("Backup: %s → %s", salt_p, dest)

    # Prune old copies — keeps the last keep_n files for each stem
    for src in (db_path, salt_path):
        stem = Path(src).stem
        suffix = Path(src).suffix
        copies = sorted(bdir.glob(f"{stem}_*{suffix}"))
        for old in copies[:-keep_n]:
            old.unlink(missing_ok=True)
            log.info("Pruned old backup: %s", old)


def list_backups(backup_dir: str, db_path: str, salt_path: str) -> list[dict]:
    """Return all available backup pairs, newest first."""
    bdir = Path(backup_dir)
    if not bdir.exists():
        return []

    db_stem, db_suffix     = Path(db_path).stem,   Path(db_path).suffix
    salt_stem, salt_suffix = Path(salt_path).stem, Path(salt_path).suffix

    results = []
    for db_file in sorted(bdir.glob(f"{db_stem}_*{db_suffix}"), reverse=True):
        ts        = db_file.stem[len(db_stem) + 1:]   # strip "stem_"
        salt_file = bdir / f"{salt_stem}_{ts}{salt_suffix}"
        try:
            label = datetime.strptime(ts, "%Y%m%d_%H%M%S").strftime("%d/%m/%Y  %H:%M:%S")
        except ValueError:
            label = ts
        results.append({
            "timestamp":  ts,
            "label":      label,
            "db_file":    str(db_file),
            "salt_file":  str(salt_file),
            "has_salt":   salt_file.exists(),
            "db_size_kb": round(db_file.stat().st_size / 1024, 1),
        })
    return results


def restore_backup(
    timestamp: str,
    backup_dir: str,
    db_path: str,
    salt_path: str,
) -> None:
    """Restore DB and salt from a backup snapshot.

    Before overwriting, the current live files are saved as a
    pre-restore safety snapshot so the restore itself can be undone.
    """
    bdir      = Path(backup_dir)
    db_stem,   db_suffix   = Path(db_path).stem,   Path(db_path).suffix
    salt_stem, salt_suffix = Path(salt_path).stem, Path(salt_path).suffix

    src_db   = bdir / f"{db_stem}_{timestamp}{db_suffix}"
    src_salt = bdir / f"{salt_stem}_{timestamp}{salt_suffix}"

    if not src_db.exists():
        raise FileNotFoundError(f"Backup not found: {src_db}")

    # Safety snapshot of the current live files
    safety_ts = datetime.now().strftime("%Y%m%d_%H%M%S") + "_prerestore"
    for live, stem, suffix in (
        (Path(db_path),   db_stem,   db_suffix),
        (Path(salt_path), salt_stem, salt_suffix),
    ):
        if live.exists():
            shutil.copy2(live, bdir / f"{stem}_{safety_ts}{suffix}")
            log.info("Safety snapshot: %s", bdir / f"{stem}_{safety_ts}{suffix}")

    shutil.copy2(src_db, db_path)
    log.info("Restored DB   : %s → %s", src_db, db_path)

    if src_salt.exists():
        shutil.copy2(src_salt, salt_path)
        log.info("Restored salt : %s → %s", src_salt, salt_path)
    else:
        log.warning("Salt backup not found for %s — existing salt kept", timestamp)


def start_scheduler(
    db_path: str,
    salt_path: str,
    backup_dir: str,
    backup_time: str,
    keep_n: int = 30,
) -> None:
    global _scheduler
    hour, minute = map(int, backup_time.split(":"))
    _scheduler = BackgroundScheduler()
    _scheduler.add_job(
        do_backup,
        trigger="cron",
        hour=hour,
        minute=minute,
        args=[db_path, salt_path, backup_dir, keep_n],
        id="daily_backup",
        replace_existing=True,
    )
    _scheduler.start()
    log.info("Backup scheduler started — daily at %02d:%02d", hour, minute)


def stop_scheduler() -> None:
    global _scheduler
    if _scheduler and _scheduler.running:
        _scheduler.shutdown(wait=False)
        _scheduler = None
        log.info("Backup scheduler stopped")
