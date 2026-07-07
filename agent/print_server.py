"""
print_server.py — Tiny HTTP listener that lets the SERVER trigger a reprint on
THIS agent's thermal printer.

Why this exists
---------------
The thermal printer is wired to exactly one reception PC. When a staff member
taps "Print bill" in the web or mobile app, the request goes to the central
server; the server renders the 80 mm receipt and POSTs the PDF here. We simply
drop that PDF into the existing print_queue/ folder — print_watcher then prints
it on the POS80 exactly like an auto-generated booking slip. No printer logic is
duplicated.

Two job types, each dropped into its own queue folder so a dedicated watcher
prints it on the right printer:
  - bill   → print_queue        → POS80 thermal printer (printer_name)
  - report → report_print_queue → document/A4 printer   (report_printer_name)

Reports are sent RAW (un-branded) so they print onto the clinic's letterhead.

Endpoints
---------
  GET  /healthz       → 200 {"status":"ok"}  (connectivity check, no auth)
  POST /print         → booking BILL  → print_queue (thermal)
  POST /print-report  → lab REPORT    → report_print_queue (document printer)
                        body = raw PDF bytes; X-Filename names the file.
                        Both require X-Print-Token to match print_listener_token
                        (when one is set).

Security
--------
Runs on the clinic LAN/Tailnet. If print_listener_token is set in config it is
required and compared with hmac.compare_digest; if it is blank the listener
still works but logs a warning on every start (set a token to lock it down).
"""

from __future__ import annotations

import hmac
import logging
import os
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from fileutil import nonclashing_dest

log = logging.getLogger(__name__)

_MAX_PDF_BYTES = 8 * 1024 * 1024   # 8 MB — a receipt is a few KB; reject abuse


class _PrintHTTPServer(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, addr, handler, print_queue: Path,
                 report_print_queue: Path, token: str):
        super().__init__(addr, handler)
        self.print_queue = print_queue
        self.report_print_queue = report_print_queue
        self.token = token


class _Handler(BaseHTTPRequestHandler):
    server_version = "RaginiPrint/1.0"

    # Quieten the default noisy stderr logging; route through our logger.
    def log_message(self, fmt, *args):
        log.debug("print-listener %s - %s", self.address_string(), fmt % args)

    def _send(self, code: int, payload: dict) -> None:
        import json
        body = json.dumps(payload).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.rstrip("/") in ("/healthz", ""):
            self._send(200, {"status": "ok", "service": "ragini-print-listener"})
        else:
            self._send(404, {"error": "not found"})

    def do_POST(self):
        path = self.path.rstrip("/")
        if path == "/print":
            queue_dir, default_name = self.server.print_queue, "bill.pdf"
        elif path == "/print-report":
            queue_dir, default_name = self.server.report_print_queue, "report.pdf"
        else:
            self._send(404, {"error": "not found"})
            return

        token = self.server.token
        if token:
            supplied = self.headers.get("X-Print-Token", "")
            if not hmac.compare_digest(supplied, token):
                log.warning("Rejected print request: bad/absent X-Print-Token")
                self._send(401, {"error": "unauthorized"})
                return

        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0
        if length <= 0:
            self._send(400, {"error": "empty body"})
            return
        if length > _MAX_PDF_BYTES:
            self._send(413, {"error": "payload too large"})
            return

        body = self.rfile.read(length)
        if body[:5] != b"%PDF-":
            self._send(415, {"error": "not a PDF"})
            return

        # Sanitise the requested filename to a bare, safe basename.
        raw_name = self.headers.get("X-Filename", default_name)
        name = os.path.basename(raw_name).strip() or default_name
        if not name.lower().endswith(".pdf"):
            name += ".pdf"

        try:
            dest = nonclashing_dest(queue_dir, name)
            # Write fully to a temp file, then atomically move into place so the
            # print_watcher only sees a complete PDF (its on_created fires once).
            tmp = dest.with_name(dest.name + ".part")
            tmp.write_bytes(body)
            os.replace(tmp, dest)
        except Exception:
            log.exception("Failed to enqueue print job %s", name)
            self._send(500, {"error": "could not queue for printing"})
            return

        log.info("Print job received from server → queued: %s (%d bytes)",
                 dest.name, len(body))
        self._send(200, {"status": "queued", "file": dest.name})


def start_print_server(config: dict):
    """Start the print listener in a background thread. Returns the server
    (call .shutdown() to stop) or None if disabled."""
    if not config.get("print_listener_enabled", True):
        log.info("Print listener disabled (print_listener_enabled=false)")
        return None

    port = int(config.get("print_listener_port", 9180))
    if port <= 0:
        log.info("Print listener disabled (print_listener_port<=0)")
        return None

    host = config.get("print_listener_host", "0.0.0.0")
    token = config.get("print_listener_token", "") or ""
    print_queue = Path(config["print_queue"])
    print_queue.mkdir(parents=True, exist_ok=True)
    report_print_queue = Path(config.get("report_print_queue")
                              or "./data/report_print_queue")
    report_print_queue.mkdir(parents=True, exist_ok=True)

    try:
        server = _PrintHTTPServer((host, port), _Handler, print_queue,
                                  report_print_queue, token)
    except OSError as exc:
        log.error("Could not start print listener on %s:%d — %s", host, port, exc)
        return None

    thread = threading.Thread(target=server.serve_forever, daemon=True,
                              name="print-listener")
    thread.start()
    log.info("Print listener started on %s:%d (bills=%s, reports=%s)",
             host, port, print_queue, report_print_queue)
    if not token:
        log.warning("Print listener has NO token set — set print_listener_token "
                    "in config to restrict who can print on the LAN.")
    return server
