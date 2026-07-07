"""
booking_watcher.py — Watches the booking hot folder for A4 booking-slip PDFs.

Flow:
  1. PDF lands in /data/booking_hot_folder/
  2. Wait for file size to stabilise (PDF printer might still be writing)
  3. Parse with thermal_formatter
  4. Local DB lookup: patient_id + date → new or update?
        NEW    → render thermal slip x2 → /data/print_queue/ (prints twice)
        UPDATE → render thermal slip x1 → /data/print_queue/ (prints once)
                 enqueue 'new' / 'update' record for server
  5. Mark seen in local DB (so future arrivals on same patient_id are updates)
  6. Move processed source PDF to /processed/ subfolder

On any failure the source PDF is quarantined to /failed/ with a .reason.txt.
A background FailedRetryWorker re-feeds everything in /failed/ back through the
pipeline every `failed_retry_seconds` (default 30) until each one succeeds, so
a transient problem (e.g. Tesseract not yet installed) heals itself.
"""

from __future__ import annotations

import logging
import re
import shutil
import threading
import time
from datetime import datetime
from pathlib import Path

from fileutil import nonclashing_dest, bill_basename

from watchdog.events import FileSystemEventHandler
from watchdog.observers import Observer

import local_db as _ldb
import thermal_formatter as tf

log = logging.getLogger(__name__)


def _wait_for_stable(path: Path, settle_ms: int = 1000, timeout_s: int = 30) -> bool:
    """Wait until the file's size hasn't changed for settle_ms.

    Returns False on timeout.
    """
    start = time.time()
    last_size = -1
    stable_since = None

    while time.time() - start < timeout_s:
        try:
            size = path.stat().st_size
        except FileNotFoundError:
            return False

        if size == last_size and size > 0:
            if stable_since is None:
                stable_since = time.time()
            elif (time.time() - stable_since) * 1000 >= settle_ms:
                return True
        else:
            stable_since = None
            last_size = size

        time.sleep(0.2)

    log.warning("File never stabilised within %ds: %s", timeout_s, path)
    return False


def _isoformat_now() -> str:
    return datetime.now().astimezone().isoformat(timespec="seconds")


class BookingHandler(FileSystemEventHandler):
    def __init__(self, config: dict, queue, popup_queue=None, prompt=None):
        self.config       = config
        self.queue        = queue
        self.popup_queue  = popup_queue        # main-thread Tk queue (or None)
        self.prompt       = prompt             # PromptWorker for update-bill Yes/No
        self.local_db_path  = config["local_db"]
        self.print_queue    = Path(config["print_queue"])
        self.processed_dir  = Path(config["booking_hot_folder"]) / "processed"
        self.failed_dir     = Path(config["booking_hot_folder"]) / "failed"
        self.processed_dir.mkdir(parents=True, exist_ok=True)
        self.failed_dir.mkdir(parents=True, exist_ok=True)
        self.print_queue.mkdir(parents=True, exist_ok=True)
        # Guard so a slip is never processed twice at once — the startup/periodic
        # catch-up sweep and a live watchdog event can both target the same file.
        self._lock = threading.Lock()
        self._claimed: set[str] = set()

    def on_created(self, event):
        if event.is_directory:
            return
        self._maybe_handle(Path(event.src_path))

    def _maybe_handle(self, path: Path) -> None:
        if path.suffix.lower() != ".pdf":
            return
        # Ignore files inside processed/ or failed/ subfolders
        if any(part in ("processed", "failed") for part in path.parts):
            return
        key = str(path.resolve())   # normalise (a live event + the sweep can
        with self._lock:            # reference the same file via different paths)
            if key in self._claimed:
                return
            self._claimed.add(key)
        try:
            if path.exists():       # a late duplicate event may arrive after the
                self._handle(path)  # file was already processed and moved away
        finally:
            with self._lock:
                self._claimed.discard(key)

    # ── core processing ───────────────────────────────────────────────────

    def _handle(self, src: Path) -> None:
        log.info("Booking PDF detected: %s", src.name)
        ok, reason = self._process(src)
        if ok:
            self._move_to_processed(src)
        else:
            self._move_to_failed(src, reason or "unknown error")

    def _process(self, src: Path, log_tracebacks: bool = True) -> tuple[bool, str | None]:
        """Run the full booking pipeline on src.

        On success the 58mm thermal slip is rendered and the record is queued
        for the server. Returns (ok, reason); the caller decides where to move
        the file. Shared by the live watcher and the failed/ retry worker, so
        it must not move src itself. `log_tracebacks` is set False on retries to
        keep a persistent failure from dumping a traceback every cycle.
        """
        if not _wait_for_stable(src):
            return False, "file never stabilised"

        try:
            data = tf.parse_slip(str(src))
        except Exception as exc:
            if log_tracebacks:
                log.exception("Parse failed for %s", src)
            return False, f"parse error: {exc}"

        try:
            tf.validate(data)
        except ValueError as exc:
            log.warning("Validation warning for %s: %s", src.name, exc)
            # Non-fatal — still send the record, server can flag it

        patient_id = data.get("patient_id")
        serial_no  = data.get("serial_no")
        date       = data.get("date")
        if not patient_id or not date:
            return False, "missing patient_id or date"

        is_update = _ldb.record_exists(self.local_db_path, patient_id, date)
        record_type = "update" if is_update else "new"
        processed_at = _isoformat_now()

        # Render ONE thermal slip, named with the bill's identity. The PRINTER
        # HOST decides how many copies to actually print from its print ledger
        # (entry bill → 2, later updates → 1) — see print_ledger / print_watcher.
        # The count must be decided there, not here: only the single printer ever
        # sees every agent's bills, so only it can know "first print or not".
        # Deciding it locally per-agent is what caused the multi-agent
        # double-print (each PC's cache thought the bill was new).
        def _render_print():
            out_path = nonclashing_dest(
                self.print_queue, bill_basename(patient_id, date)
            )
            tf.render_thermal(data, str(out_path))
            log.info("Thermal queued for printing (%s): %s",
                     record_type, out_path.name)

        # Exception: a 4-digit serial starting with 3 (3xxx) always asks before
        # printing — even on a brand-new bill — so the operator decides. Other
        # NEW/entry bills print automatically; UPDATES always ask.
        is_special_serial = re.fullmatch(r"3\d{3}", str(serial_no or "").strip()) is not None
        ask_before_print = self.prompt is not None and (is_update or is_special_serial)

        if ask_before_print:
            # Ask the operator whether to print (non-blocking — runs on the
            # prompt worker thread). The record is still synced to the server
            # below either way; only the printing is gated by the answer.
            if is_update:
                title, question = "Print updated bill?", "Do you want to print this updated bill?"
            else:
                title, question = "Print bill?", "Do you want to print this bill?"
            self.prompt.ask(
                title,
                f"{data.get('patient_name', '')}  (Sl#{serial_no})\n"
                f"Total Rs.{data.get('total_charged', 0)}  "
                f"{data.get('paid_status', '')}\n\n"
                + question,
                _render_print,
            )
        else:
            try:
                _render_print()
            except Exception as exc:
                if log_tracebacks:
                    log.exception("Thermal render failed for %s", src.name)
                return False, f"thermal render error: {exc}"

        # Enqueue for server
        payload = {
            "processed_at": processed_at,
            "record_type":  record_type,
            "data":         data,
        }
        qid = self.queue.enqueue("/ingest/booking", processed_at, payload)
        log.info("Enqueued #%d (%s) for patient_id=%s serial=%s date=%s",
                 qid, record_type, patient_id, serial_no, date)

        # Remember this (patient_id, date) so future PDFs are detected as updates
        _ldb.mark_record_seen(
            self.local_db_path, patient_id, date,
            serial_no=serial_no,
            patient_name=data.get("patient_name"),
        )

        # Trigger contact-details popup on NEW bills only
        if not is_update and self.popup_queue is not None:
            self.popup_queue.put({
                "patient_id":   patient_id,
                "serial_no":    serial_no,
                "date":         date,
                "patient_name": data.get("patient_name"),
            })

        return True, None

    def _move_to_processed(self, src: Path) -> None:
        try:
            dest = nonclashing_dest(self.processed_dir, src.name)
            shutil.move(str(src), str(dest))
        except Exception as exc:
            log.warning("Could not move processed file %s: %s", src.name, exc)

    def _move_to_failed(self, src: Path, reason: str) -> None:
        log.error("Marking failed: %s — %s", src.name, reason)
        try:
            dest = self.failed_dir / f"{datetime.now().strftime('%Y%m%d_%H%M%S')}_{src.name}"
            shutil.move(str(src), str(dest))
            self._write_reason(dest, reason, attempts=1)
        except Exception:
            log.exception("Failed to move %s to failed/", src.name)

    def reprocess(self, src: Path) -> bool:
        """Re-run a file already sitting in failed/. On success it moves on to
        processed/ and its .reason.txt is removed; on failure it stays in
        failed/ (no rename) with the reason + attempt count refreshed, so the
        retry worker tries it again next cycle. Returns True on success.
        """
        reason_file = src.with_suffix(src.suffix + ".reason.txt")
        prev_reason, attempts = self._read_reason(reason_file)
        ok, reason = self._process(src, log_tracebacks=False)
        if ok:
            log.info("Reprocessed OK after %d attempt(s): %s",
                     attempts + 1, src.name)
            self._move_to_processed(src)
            try:
                reason_file.unlink(missing_ok=True)
            except Exception:
                pass
            return True

        reason = reason or "unknown error"
        # Stay quiet when it is the same persistent error so we don't spam the
        # log every cycle; shout only when the failure reason changes.
        if reason != prev_reason:
            log.warning("Reprocess still failing: %s — %s", src.name, reason)
        else:
            log.debug("Reprocess still failing (unchanged, attempt %d): %s",
                      attempts + 1, src.name)
        self._write_reason(src, reason, attempts + 1)
        return False

    @staticmethod
    def _read_reason(reason_file: Path) -> tuple[str, int]:
        if not reason_file.exists():
            return "", 0
        try:
            lines = reason_file.read_text(errors="replace").splitlines()
        except Exception:
            return "", 0
        reason = lines[0] if lines else ""
        attempts = 0
        for ln in lines:
            if ln.lower().startswith("attempts:"):
                try:
                    attempts = int(ln.split(":", 1)[1].strip())
                except ValueError:
                    pass
        return reason, attempts

    def _write_reason(self, src: Path, reason: str, attempts: int) -> None:
        reason_file = src.with_suffix(src.suffix + ".reason.txt")
        try:
            reason_file.write_text(
                f"{reason}\n"
                f"attempts: {attempts}\n"
                f"last attempt: {_isoformat_now()}\n"
            )
        except Exception:
            log.exception("Could not write reason for %s", src.name)


# ── Failed-file retry worker ──────────────────────────────────────────────────

class FailedRetryWorker:
    """Re-feeds every PDF in the booking failed/ folder back through the
    pipeline on a fixed interval. A file is retried until it succeeds and thus
    leaves failed/ for processed/. This lets a batch that failed for a
    transient reason — e.g. Tesseract/OCR not yet installed — heal itself once
    the underlying problem is fixed, with no manual step.
    """

    def __init__(self, handler: BookingHandler, interval: int = 30):
        self.handler    = handler
        self.interval   = max(5, interval)
        self.failed_dir = handler.failed_dir
        self._stop      = threading.Event()
        self._thread: threading.Thread | None = None

    def start(self) -> None:
        if self._thread and self._thread.is_alive():
            return
        self._stop.clear()
        self._thread = threading.Thread(target=self._run, daemon=True)
        self._thread.start()
        log.info("Failed-booking retry worker started (every %ds) on %s",
                 self.interval, self.failed_dir)

    def stop(self, timeout: float = 5.0) -> None:
        self._stop.set()
        if self._thread:
            self._thread.join(timeout=timeout)

    def _run(self) -> None:
        while not self._stop.is_set():
            try:
                self._sweep()
            except Exception:
                log.exception("Failed-retry sweep error")
            self._stop.wait(self.interval)

    def _sweep(self) -> None:
        pdfs = sorted(p for p in self.failed_dir.glob("*.pdf") if p.is_file())
        if not pdfs:
            return
        log.info("Retrying %d failed booking file(s)…", len(pdfs))
        for pdf in pdfs:
            if self._stop.is_set():
                break
            self.handler.reprocess(pdf)


# ── Standalone entry point (for running just this watcher) ────────────────────

def start_booking_watcher(config: dict, queue, popup_queue=None, prompt=None) -> Observer:
    folder = Path(config["booking_hot_folder"])
    folder.mkdir(parents=True, exist_ok=True)
    handler = BookingHandler(config, queue, popup_queue=popup_queue, prompt=prompt)
    obs = Observer()
    obs.schedule(handler, str(folder), recursive=False)
    obs.start()
    log.info("Booking watcher started on %s", folder)

    # Auto-retry anything quarantined in failed/ every N seconds (default 30)
    # until it succeeds. Set failed_retry_seconds to 0 in config to disable.
    retry_interval = int(config.get("failed_retry_seconds", 30))
    if retry_interval > 0:
        FailedRetryWorker(handler, interval=retry_interval).start()

    # Catch-up + safety-net sweep of the hot-folder ROOT. watchdog only reports
    # files created AFTER it starts, so a slip that lands while the agent is down
    # (PC restart / crash) would otherwise sit here forever, never ingested — the
    # real data-loss path on a restart. Sweep once immediately so anything waiting
    # at startup is picked up, then periodically in case an event is dropped under
    # load. The claimed-set guard means this never double-processes a file a live
    # event already took.
    sweep_interval = max(10, int(config.get("intake_sweep_seconds", 60)))

    def _root_sweep():
        while True:
            try:
                for pdf in sorted(folder.glob("*.pdf")):
                    if pdf.is_file():
                        handler._maybe_handle(pdf)
            except Exception:
                log.exception("Booking intake sweep error on %s", folder)
            time.sleep(sweep_interval)

    threading.Thread(target=_root_sweep, daemon=True, name="booking-intake-sweep").start()

    return obs
