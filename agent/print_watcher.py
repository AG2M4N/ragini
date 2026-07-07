"""
print_watcher.py — Watches /data/print_queue/ and gets each PDF onto the thermal
printer.

Two roles, chosen by what main.py passes in (see start_print_watcher):

  PRINTER HOST (ledger_db set)
    The one PC wired to the thermal printer. It PRINTS each bill, asking its
    print ledger how many copies (entry bill → 2, later updates → 1). Because
    every agent's bills funnel here, its ledger is the single source of truth for
    "first print or not" — this is what stops the multi-agent double-print.

  OTHER AGENTS (forward_to set)
    No printer of their own → they FORWARD each rendered bill to the host's print
    listener (forward_to = print_host) and let the host decide copies. If the
    host is momentarily unreachable the file simply stays in the queue and the
    periodic sweep retries it.

Decoupled from thermal_formatter so the backend (lp / SumatraPDF / IPP) lives in
one place. Printer backends:
  - macOS / Linux : `lp -d <printer_name> <file>`
  - Windows       : `SumatraPDF.exe -print-to <printer_name> -silent <file>`

Use printer_simulate in config to skip the actual print command (macOS dev).
"""

import logging
import platform
import shutil
import subprocess
import threading
import time
from datetime import datetime
from pathlib import Path

import requests

import print_ledger as _ledger
from fileutil import nonclashing_dest, parse_bill_identity
from watchdog.events import FileSystemEventHandler
from watchdog.observers import Observer

log = logging.getLogger(__name__)


def _wait_for_stable(path: Path, settle_ms: int = 500, timeout_s: int = 20) -> bool:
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
        time.sleep(0.1)
    return False


class PrintHandler(FileSystemEventHandler):
    def __init__(self, config: dict, queue_dir=None, printer_name=None,
                 forward_to=None, ledger_db=None, entry_copies=2):
        self.config        = config
        self.printer_name  = printer_name if printer_name is not None \
                             else config.get("printer_name", "")
        self.sumatra_path  = config.get("sumatra_path", "SumatraPDF.exe")
        self.simulate      = bool(config.get("printer_simulate", False))
        # forward_to: host:port to POST bills to (set on non-printer agents).
        # ledger_db : path to the print ledger (set only on the printer host).
        self.forward_to    = (forward_to or "").strip()
        self.ledger_db     = ledger_db
        self.entry_copies  = int(entry_copies)
        self.print_token   = config.get("print_listener_token", "") or ""
        qd = Path(queue_dir) if queue_dir else Path(config["print_queue"])
        self.printed_dir   = qd / "printed"
        self.failed_dir    = qd / "failed"
        self.printed_dir.mkdir(parents=True, exist_ok=True)
        self.failed_dir.mkdir(parents=True, exist_ok=True)
        # Guard so a file is never handled twice at once (startup sweep + a
        # watchdog event can both target the same file) — prevents double prints.
        self._lock = threading.Lock()
        self._claimed: set[str] = set()

    def _maybe_handle(self, path: Path) -> None:
        if path.suffix.lower() != ".pdf":
            return
        if any(part in ("printed", "failed") for part in path.parts):
            return
        key = str(path.resolve())   # normalise (a live event + the sweep can
        with self._lock:            # reference the same file via different paths)
            if key in self._claimed:
                return
            self._claimed.add(key)
        try:
            if path.exists():       # a late duplicate event may arrive after the
                self._handle(path)  # file was already printed and moved away
        finally:
            with self._lock:
                self._claimed.discard(key)

    def on_created(self, event):
        # booking_watcher renders the slip straight into the queue → on_created.
        if event.is_directory:
            return
        self._maybe_handle(Path(event.src_path))

    def on_moved(self, event):
        # The print listener (app-pushed bills/reports) writes <name>.part then
        # atomically renames it to <name>.pdf. An in-folder rename fires on_moved,
        # NOT on_created — without this those prints would sit in the queue
        # forever.
        if event.is_directory:
            return
        self._maybe_handle(Path(event.dest_path))

    def _handle(self, src: Path) -> None:
        if not _wait_for_stable(src):
            log.warning("Print file never stabilised: %s", src.name)
            return

        # Non-printer agent → hand the bill to the printer host and let its
        # ledger decide the copies. On failure leave the file in place so the
        # periodic sweep retries it (the host may be briefly down/unreachable).
        if self.forward_to:
            if self._forward(src):
                self._move_printed(src, verb="Forwarded")
            else:
                log.warning("Print host unreachable; will retry: %s", src.name)
            return

        # Printer host (or a plain local printer): how many copies?
        copies = 1
        ident = parse_bill_identity(src.name)
        if ident and self.ledger_db:
            copies = _ledger.decide_copies(
                self.ledger_db, ident[0], ident[1], self.entry_copies
            )

        if self.simulate:
            log.info("[SIMULATE] would print %s x%d on %r",
                     src.name, copies, self.printer_name)
            ok = True
        else:
            ok = all(self._send_to_printer(src) for _ in range(copies))

        if ok:
            self._move_printed(src, copies=copies)
        else:
            self._move_failed(src)

    def _move_printed(self, src: Path, copies: int = 1, verb: str = "Printed") -> None:
        try:
            dest = nonclashing_dest(self.printed_dir, src.name)
            shutil.move(str(src), str(dest))
            if verb == "Printed" and copies != 1:
                log.info("Printed x%d and archived: %s", copies, dest.name)
            else:
                log.info("%s and archived: %s", verb, dest.name)
        except Exception:
            log.exception("Failed to move printed file %s", src.name)

    def _move_failed(self, src: Path) -> None:
        try:
            dest = self.failed_dir / f"{datetime.now().strftime('%Y%m%d_%H%M%S')}_{src.name}"
            shutil.move(str(src), str(dest))
        except Exception:
            log.exception("Failed to move failed file %s", src.name)

    def _forward(self, src: Path) -> bool:
        """POST the bill to the printer host's /print listener. The filename
        (which carries the bill identity) is preserved via X-Filename so the host
        can look it up in its ledger and decide the copy count."""
        url = self.forward_to
        if not url.startswith("http"):
            url = "http://" + url
        url = url.rstrip("/") + "/print"
        try:
            headers = {"Content-Type": "application/pdf", "X-Filename": src.name}
            if self.print_token:
                headers["X-Print-Token"] = self.print_token
            r = requests.post(url, data=src.read_bytes(), headers=headers, timeout=10)
            if r.status_code == 200:
                return True
            log.error("Print host %s rejected %s: HTTP %d %s",
                      url, src.name, r.status_code, r.text[:200])
            return False
        except Exception as exc:
            log.error("Could not reach print host %s: %s", url, exc)
            return False

    def _send_to_printer(self, pdf: Path) -> bool:
        sys = platform.system().lower()
        try:
            if sys == "windows":
                # "fit" scales each page to the printer's printable area so the
                # receipt fills the roll width without manual paper setup.
                cmd = [self.sumatra_path, "-print-to", self.printer_name,
                       "-print-settings", "fit", "-silent", str(pdf)]
            else:
                # macOS / Linux
                cmd = ["lp", "-d", self.printer_name, str(pdf)] \
                      if self.printer_name else ["lp", str(pdf)]

            log.info("Print cmd: %s", " ".join(cmd))
            r = subprocess.run(cmd, capture_output=True, text=True, timeout=30)
            if r.returncode != 0:
                log.error("Print failed: %s", r.stderr or r.stdout)
                return False
            return True
        except FileNotFoundError as exc:
            log.error("Print binary not found: %s", exc)
            return False
        except subprocess.TimeoutExpired:
            log.error("Print command timed out for %s", pdf.name)
            return False
        except Exception:
            log.exception("Unexpected print error for %s", pdf.name)
            return False


def start_print_watcher(config: dict, queue_dir=None, printer_name=None,
                        forward_to=None, ledger_db=None, entry_copies=2) -> Observer:
    """Watch a print-queue folder and get each PDF onto the printer.

    Bill watcher (printer host):  pass ledger_db → prints, copies from the ledger.
    Bill watcher (other agents):  pass forward_to → forwards to the printer host.
    Report watcher:               pass neither → prints locally, one copy (the
                                  default, so the document/report printer is
                                  unaffected by the bill ledger/forward logic)."""
    folder = Path(queue_dir) if queue_dir else Path(config["print_queue"])
    folder.mkdir(parents=True, exist_ok=True)
    handler = PrintHandler(config, queue_dir=folder, printer_name=printer_name,
                           forward_to=forward_to, ledger_db=ledger_db,
                           entry_copies=entry_copies)

    obs = Observer()
    obs.schedule(handler, str(folder), recursive=False)
    obs.start()
    log.info("Print watcher started on %s (%s, simulate=%s)",
             folder,
             f"forward→{handler.forward_to}" if handler.forward_to
             else f"printer={handler.printer_name!r}"
                  + (", ledger" if handler.ledger_db else ""),
             handler.simulate)

    # Safety-net sweeper: watchdog events drive immediate printing, but to stay
    # robust against a missed event (Windows ReadDirectoryChangesW can drop events
    # under load) or files queued before startup, poll the queue periodically and
    # print anything still sitting there. The handler's claimed-set guard means
    # this never double-prints a file an event already took. Runs once right away
    # so startup leftovers print immediately.
    sweep_interval = max(5, int(config.get("print_sweep_seconds", 15)))

    def _sweeper():
        while True:
            try:
                for pdf in sorted(folder.glob("*.pdf")):
                    if pdf.is_file():
                        handler._maybe_handle(pdf)
            except Exception:
                log.exception("Print sweep error on %s", folder)
            time.sleep(sweep_interval)

    threading.Thread(target=_sweeper, daemon=True, name="print-sweep").start()

    return obs
