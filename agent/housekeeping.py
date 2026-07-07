"""
housekeeping.py — periodic agent maintenance, in one daemon thread.

Two jobs:
  • Flush the print ledger (PRINTER HOST only) of rows older than
    print_ledger_days (default 60) so it never grows without bound.
  • Delete successfully-handled PDFs — the processed/ (parsed booking + report
    slips) and printed/ (printed bills + reports) archives — older than
    success_pdf_retention_days, so they don't fill the reception PC's disk over
    months of use. failed/ files are KEPT for inspection/retry.

Runs the first pass shortly after startup, then every housekeeping_interval_s
(default hourly). Set success_pdf_retention_days / print_ledger_days to 0 to
disable that half.
"""

import logging
import threading
import time
from pathlib import Path

import print_ledger as _ledger

log = logging.getLogger(__name__)


def _archive_dirs(cfg: dict) -> list[Path]:
    """The 'successfully handled' folders whose PDFs are safe to delete."""
    dirs = [
        Path(cfg["booking_hot_folder"]) / "processed",
        Path(cfg["print_queue"]) / "printed",
    ]
    if cfg.get("report_hot_folder"):
        dirs.append(Path(cfg["report_hot_folder"]) / "processed")
    if cfg.get("report_print_queue"):
        dirs.append(Path(cfg["report_print_queue"]) / "printed")
    return dirs


def cleanup_pdfs(cfg: dict) -> int:
    days = int(cfg.get("success_pdf_retention_days", 7))
    if days <= 0:
        return 0
    cutoff = time.time() - days * 86400
    removed = 0
    for d in _archive_dirs(cfg):
        if not d.is_dir():
            continue
        for f in d.glob("*.pdf"):
            try:
                if f.is_file() and f.stat().st_mtime < cutoff:
                    f.unlink()
                    removed += 1
            except Exception:
                log.exception("Could not delete archived PDF %s", f)
    if removed:
        log.info("Housekeeping: deleted %d successful PDF(s) older than %dd",
                 removed, days)
    return removed


def maintain_once(cfg: dict) -> None:
    try:
        cleanup_pdfs(cfg)
    except Exception:
        log.exception("PDF cleanup failed")
    if cfg.get("has_printer", True) and cfg.get("print_ledger_db"):
        try:
            n = _ledger.flush_old(cfg["print_ledger_db"],
                                  int(cfg.get("print_ledger_days", 60)))
            if n:
                log.info("Housekeeping: flushed %d old print-ledger row(s)", n)
        except Exception:
            log.exception("Print-ledger flush failed")


def start_housekeeping(cfg: dict) -> None:
    interval = max(300, int(cfg.get("housekeeping_interval_s", 3600)))

    def _run():
        time.sleep(20)            # let startup settle before the first pass
        while True:
            maintain_once(cfg)
            time.sleep(interval)

    threading.Thread(target=_run, daemon=True, name="housekeeping").start()
    log.info("Housekeeping started (every %ds; pdf retention=%sd, ledger flush=%sd)",
             interval, cfg.get("success_pdf_retention_days", 7),
             cfg.get("print_ledger_days", 60))
