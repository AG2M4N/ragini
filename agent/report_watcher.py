"""
report_watcher.py — Watches the report hot folder for lab report PDFs.

Filename format expected:
    {patient_id}_{Name}_{age}Y_{Gender}.pdf
e.g. 2606030014_SURENDAR SINGH_86Y_Male.pdf

Flow:
  1. PDF lands in /data/report_hot_folder/
  2. Wait for file size to stabilise
  3. Parse filename → patient_id, name, age, gender
  4. Stage a raw copy in /data/report_staging/
  5. Enqueue upload to server via local_queue
       endpoint: /ingest/report  (multipart)
       fields:   patient_id, patient_name, age, gender + PDF file
  6. Move source PDF to /processed/

Branding overlay is applied on the SERVER (it keeps both a raw copy for
printing on letterhead and a branded copy for viewing / sharing / sending),
so the agent just forwards the untouched PDF.
"""

from __future__ import annotations

import logging
import re
import shutil
import threading
import time
from datetime import datetime
from pathlib import Path

from watchdog.events import FileSystemEventHandler
from watchdog.observers import Observer

log = logging.getLogger(__name__)

# Filename pattern: serialid_name_ageY_gender.pdf
# Underscores and spaces in the name are both tolerated.
_FILENAME_RE = re.compile(
    r"^(?P<patient_id>\d+)_(?P<name>.+?)_(?P<age>\d+)\s*Y_(?P<gender>Male|Female|M|F)\.pdf$",
    re.IGNORECASE,
)


def _wait_for_stable(path: Path, settle_ms: int = 1000, timeout_s: int = 30) -> bool:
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
    return False


def _isoformat_now() -> str:
    return datetime.now().astimezone().isoformat(timespec="seconds")


def parse_filename(name: str) -> dict | None:
    """Returns {patient_id, name, age, gender} or None on failure."""
    m = _FILENAME_RE.match(name)
    if not m:
        return None
    return {
        "patient_id": m.group("patient_id"),
        "name":       m.group("name").strip(),
        "age":        m.group("age"),
        "gender":     m.group("gender").upper(),
    }


class ReportHandler(FileSystemEventHandler):
    def __init__(self, config: dict, queue):
        self.config        = config
        self.queue         = queue
        self.staging_dir   = Path(config["report_hot_folder"]).parent / "report_staging"
        self.processed_dir = Path(config["report_hot_folder"]) / "processed"
        self.failed_dir    = Path(config["report_hot_folder"]) / "failed"
        for d in (self.staging_dir, self.processed_dir, self.failed_dir):
            d.mkdir(parents=True, exist_ok=True)
        # Guard so a report is never processed twice at once — the startup/
        # periodic catch-up sweep and a live watchdog event can race on a file.
        self._lock = threading.Lock()
        self._claimed: set[str] = set()

    def on_created(self, event):
        if event.is_directory:
            return
        self._maybe_handle(Path(event.src_path))

    def _maybe_handle(self, path: Path) -> None:
        if path.suffix.lower() != ".pdf":
            return
        if any(part in ("processed", "failed", "report_staging") for part in path.parts):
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

    # ── core ──────────────────────────────────────────────────────────────

    def _handle(self, src: Path) -> None:
        if not _wait_for_stable(src):
            self._move_to_failed(src, "file never stabilised")
            return

        log.info("Report PDF detected: %s", src.name)

        parsed = parse_filename(src.name)
        if not parsed:
            self._move_to_failed(
                src,
                f"filename does not match expected pattern "
                f"'<patient_id>_<Name>_<age>Y_<Gender>.pdf'",
            )
            return

        # Stage a raw copy to upload — the server applies branding and keeps
        # both the raw (for letterhead printing) and branded (for view/share).
        staged = self.staging_dir / f"{parsed['patient_id']}_{src.name}"
        try:
            shutil.copy2(src, staged)
        except Exception as exc:
            log.exception("Could not stage report %s", src.name)
            self._move_to_failed(src, f"staging error: {exc}")
            return

        # Enqueue upload — multipart-aware (file_path stored in queue)
        processed_at = _isoformat_now()
        payload = {
            "patient_id":   parsed["patient_id"],
            "patient_name": parsed["name"],
            "age":          parsed["age"],
            "gender":       parsed["gender"],
        }
        qid = self.queue.enqueue(
            "/ingest/report",
            processed_at,
            payload,
            file_path=str(staged),
        )
        log.info(
            "Enqueued report #%d patient_id=%s name=%s age=%s gender=%s",
            qid, parsed["patient_id"], parsed["name"],
            parsed["age"], parsed["gender"],
        )

        # Move source to processed/
        try:
            dest = self.processed_dir / f"{datetime.now().strftime('%Y%m%d_%H%M%S')}_{src.name}"
            shutil.move(str(src), str(dest))
        except Exception as exc:
            log.warning("Could not move processed file %s: %s", src.name, exc)

    def _move_to_failed(self, src: Path, reason: str) -> None:
        log.error("Marking failed: %s — %s", src.name, reason)
        try:
            dest = self.failed_dir / f"{datetime.now().strftime('%Y%m%d_%H%M%S')}_{src.name}"
            shutil.move(str(src), str(dest))
            (dest.with_suffix(dest.suffix + ".reason.txt")).write_text(reason)
        except Exception:
            log.exception("Failed to move %s to failed/", src.name)


def start_report_watcher(config: dict, queue) -> Observer:
    folder = Path(config["report_hot_folder"])
    folder.mkdir(parents=True, exist_ok=True)
    handler = ReportHandler(config, queue)
    obs = Observer()
    obs.schedule(handler, str(folder), recursive=False)
    obs.start()
    log.info("Report watcher started on %s", folder)

    # Catch-up + safety-net sweep of the hot-folder ROOT. watchdog only reports
    # files created AFTER it starts, so a report that lands while the agent is
    # down (PC restart / crash) would otherwise never be ingested. Sweep once
    # immediately for anything waiting at startup, then periodically for any
    # dropped event. The claimed-set guard prevents double-processing.
    sweep_interval = max(10, int(config.get("intake_sweep_seconds", 60)))

    def _root_sweep():
        while True:
            try:
                for pdf in sorted(folder.glob("*.pdf")):
                    if pdf.is_file():
                        handler._maybe_handle(pdf)
            except Exception:
                log.exception("Report intake sweep error on %s", folder)
            time.sleep(sweep_interval)

    threading.Thread(target=_root_sweep, daemon=True, name="report-intake-sweep").start()

    return obs
