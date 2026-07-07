"""
main.py — Agent PC entry point.

Loads config, initialises the local DB, starts:
  - LocalQueue background sender
  - booking_watcher  (booking hot folder → thermal + ingest)
  - report_watcher   (report hot folder → upload raw; server brands + stores)
  - print_watcher    (print_queue → thermal printer)
  - contact_popup    (modal on every new booking, runs in main thread)

Run:
    python main.py
    python main.py --test       # config.test.json with simulate printer
    python main.py --headless   # no contact popup (for automated tests)
"""

import json
import logging
import os
import queue
import signal
import sys
import threading
import time
from pathlib import Path

# Frozen-bundle awareness — when run as the PyInstaller exe, switch to the
# install directory so relative paths in config.json resolve correctly.
if getattr(sys, "frozen", False):
    os.chdir(Path(sys.executable).resolve().parent)

import booking_watcher as _booking
import contact_popup   as _popup
import health_reporter as _hr
import housekeeping    as _hk
import local_db        as _ldb
import local_queue     as _lq
import print_ledger    as _ledger
import prompt          as _prompt
import print_server    as _print_srv
import print_watcher   as _print
import report_watcher  as _report

# ── Mode ──────────────────────────────────────────────────────────────────────

TEST_MODE     = "--test"     in sys.argv
HEADLESS_MODE = "--headless" in sys.argv
CFG_PATH      = Path("config.test.json" if TEST_MODE else "config.json")


_DEFAULTS = {
    "agent_id":             "agent-pc-1",
    "api_key":              "",
    # How THIS PC reaches the server. PREFER the server's COMPUTER NAME over its
    # IP (e.g. "http://RAGINI-SERVER:8000") so agent→server survives the server's
    # IP changing. (Remote/phone access goes over Tailscale, which is stable.)
    "server_url":           "http://192.168.1.10:8000",
    "booking_hot_folder":   "./data/booking_hot_folder",
    "report_hot_folder":    "./data/report_hot_folder",
    "print_queue":          "./data/print_queue",
    "local_queue":          "./data/local_queue",
    "local_db":             "./data/local.db",
    "local_db_days":        45,
    "printer_name":         "",
    "printer_simulate":     False,
    "sumatra_path":         "SumatraPDF.exe",
    "queue_poll_seconds":   5,
    "backoff_initial_s":    30,
    "backoff_max_s":        300,
    # A bill that fails to parse is NOT auto-retried (0 = off): re-running a bad
    # PDF every few seconds can peg/stall the agent. It's quarantined in failed/
    # and reported to the owner, who reviews + deletes it from the app.
    "failed_retry_seconds": 0,
    # Re-scan the booking/report hot folders for files that arrived while the
    # agent was down (PC restart) or whose watchdog event was missed.
    "intake_sweep_seconds": 60,
    # Pop the contact-details window (phone / WhatsApp / time) on every new
    # booking. OFF by default — set true to enable it. When off, the agent runs
    # with NO Tkinter GUI at all; contact details can still be added later from
    # the app's record → Contact card.
    "contact_popup_enabled": False,
    # When a bill is UPDATED (re-detected for an existing patient+date), show a
    # native Yes/No dialog asking whether to print the updated bill. NEW/entry
    # bills always print. Uses a Win32 MessageBox (not Tkinter) for reliability.
    "confirm_update_print": True,
    # Remote-print listener: lets the server forward a bill to THIS agent's
    # thermal printer when staff tap "Print" in the web/mobile app. Only the
    # PC physically wired to the POS80 needs this on.
    "print_listener_enabled": True,
    "print_listener_host":    "0.0.0.0",
    "print_listener_port":    9180,
    "print_listener_token":   "",
    # Document/A4 printer on THIS PC for lab reports (separate from the POS80
    # thermal bill printer). Staff pick this PC from the app's printer dropdown;
    # the server forwards the RAW report to /print-report and it prints here.
    # Leave blank if this PC has no report printer.
    "report_printer_name":    "",
    "report_print_queue":     "./data/report_print_queue",
    # ── Thermal bill printer location (one printer shared by all agents) ───────
    # has_printer : true ONLY on the PC physically wired to the POS80. That PC
    #               prints bills and owns the print ledger that decides copies
    #               (entry bill → 2, later updates → 1) for EVERY agent's bills.
    # print_host  : on the OTHER agents, the printer PC's address — they forward
    #               each bill there instead of printing locally. Blank on the
    #               host. PREFER the printer PC's COMPUTER NAME over its IP, e.g.
    #               "RAGINI-PRINTER:9180": the name is re-resolved on every print,
    #               so it keeps working when DHCP changes that PC's IP.
    "has_printer":            True,
    "print_host":             "",
    "entry_bill_copies":      2,
    "print_ledger_db":        "./data/print_ledger.db",
    "print_ledger_days":      60,
    # Delete successfully-handled PDFs (processed/ + printed/) older than this so
    # they don't fill the disk. 0 disables. failed/ files are always kept.
    "success_pdf_retention_days": 7,
    "housekeeping_interval_s":    3600,
    # How often this agent reports its stuck/failed items to the server so the
    # owner can see and clear them from the app.
    "health_interval_s":          60,
}


_TEST_DEFAULTS = {
    **_DEFAULTS,
    "agent_id":             "agent-test",
    "api_key":              "",
    "server_url":           "http://127.0.0.1:8000",
    "printer_simulate":     True,
}


def _fatal_startup_error(msg: str) -> None:
    """Report an unrecoverable startup problem clearly, then exit.

    Prints to stderr AND — on Windows — shows a modal message box, so a
    double-clicked exe doesn't just flash a console the operator can't read.
    A malformed config.json used to crash here with a raw Python traceback
    (json.decoder.JSONDecodeError ...) that clinic staff can't act on; now they
    get the offending file, line, and what to fix.
    """
    print(msg, file=sys.stderr)
    if sys.platform == "win32":
        try:
            import ctypes
            MB_OK            = 0x00000000
            MB_ICONERROR     = 0x00000010
            MB_SYSTEMMODAL   = 0x00001000
            MB_SETFOREGROUND = 0x00010000
            ctypes.windll.user32.MessageBoxW(
                0, msg, "Ragini Agent — cannot start",
                MB_OK | MB_ICONERROR | MB_SYSTEMMODAL | MB_SETFOREGROUND,
            )
        except Exception:
            pass
    sys.exit(1)


def _data_dir_paths(base: str) -> dict:
    """The agent's own data paths rooted under `base` (local DB, queues, print
    ledger). The booking/report HOT folders are NOT here — those are where the
    lab software drops files and stay at their own configured location."""
    b = base.rstrip("/\\")
    return {
        "local_db":           f"{b}/local.db",
        "local_queue":        f"{b}/local_queue",
        "print_queue":        f"{b}/print_queue",
        "print_ledger_db":    f"{b}/print_ledger.db",
        "report_print_queue": f"{b}/report_print_queue",
    }


def _choose_data_dir(default: str) -> str:
    """Decide where the agent's data lives on first run. In priority order:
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
        print("\n  Ragini Agent — first-time setup")
        print("  Where should this PC's data (queue, print spool) be stored?")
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


def _log_print_host_resolution(print_host: str) -> None:
    """At startup, resolve the configured print_host to its current IP so a
    name-based config is visibly working (or visibly not). The name is also
    re-resolved on every forward, so a changed IP is picked up automatically —
    this is only a check + a clear warning if the name can't be resolved."""
    import socket
    log = logging.getLogger("agent")
    host = print_host.strip()
    for scheme in ("http://", "https://"):
        if host.lower().startswith(scheme):
            host = host[len(scheme):]
    host = host.split("/")[0].split(":")[0]   # drop any /path and :port
    if not host:
        return
    try:
        ip = socket.gethostbyname(host)
        if ip == host:
            log.info("print_host is a fixed IP (%s) — using the printer PC's "
                     "computer name instead would survive DHCP IP changes", host)
        else:
            log.info("print_host '%s' resolves to %s", host, ip)
    except Exception as exc:
        log.warning("print_host '%s' does NOT resolve (%s) — forwarded printing "
                    "will fail until the name resolves. Check the printer PC is "
                    "on and on the same network.", host, exc)


def load_config() -> dict:
    defaults = _TEST_DEFAULTS if TEST_MODE else _DEFAULTS
    if not CFG_PATH.exists():
        new_cfg = dict(defaults)
        if not TEST_MODE:
            base = _choose_data_dir(default="./data")
            new_cfg.update(_data_dir_paths(base))
        CFG_PATH.write_text(json.dumps(new_cfg, indent=2))
        print(f"Created default {CFG_PATH} — fill in api_key before starting.")
        sys.exit(0)
    # utf-8-sig so a config re-saved from Notepad as "UTF-8 with BOM" still parses.
    raw = CFG_PATH.read_text(encoding="utf-8-sig")
    try:
        loaded = json.loads(raw)
    except json.JSONDecodeError as e:
        lines = raw.splitlines()
        near = lines[e.lineno - 1].strip() if 0 < e.lineno <= len(lines) else ""
        _fatal_startup_error(
            f"{CFG_PATH.resolve()} is not valid JSON:\n\n"
            f"    {e.msg} (line {e.lineno}, column {e.colno})\n"
            f"    near: {near}\n\n"
            "This is almost always a missing or extra comma — check the end of the\n"
            "line just ABOVE the one shown. Paste the file into jsonlint.com if\n"
            "unsure, fix it, save, and start the agent again."
        )
    cfg = {**defaults, **loaded}
    if not cfg.get("api_key"):
        print(f"Missing api_key in {CFG_PATH} — get one via owner login and POST /agent-keys")
        sys.exit(1)
    return cfg


# ── Popup dispatcher — runs in main thread alongside Tk mainloop ──────────────

def _make_popup_handler(root, queue_obj, server_queue):
    """Returns a callable that polls the popup_queue every 300ms and shows
    one popup at a time. Submits trigger a POST /agent/contact via the
    outbound queue (which retries on failure)."""
    state = {"active": False}

    def _on_submit(patient: dict, contact: dict):
        payload = {
            "patient_id":           patient["patient_id"],
            "date":                 patient["date"],
            "phone_number":         contact.get("phone_number"),
            "whatsapp_flag":        contact.get("whatsapp_flag"),
            "expected_report_time": contact.get("expected_report_time"),
        }
        from datetime import datetime
        ts = datetime.now().astimezone().isoformat(timespec="seconds")
        server_queue.enqueue("/agent/contact", ts, payload)

    def _on_close():
        state["active"] = False

    def _tick():
        if not state["active"]:
            try:
                patient = queue_obj.get_nowait()
                state["active"] = True
                _popup.show_contact_popup(
                    root, patient,
                    on_submit=lambda contact: _on_submit(patient, contact),
                    on_close=_on_close,
                )
            except queue.Empty:
                pass
        root.after(300, _tick)

    return _tick


# ── Main ──────────────────────────────────────────────────────────────────────

def _disable_console_quickedit() -> None:
    """Stop a stray console click from freezing the agent.

    Windows consoles default to "QuickEdit Mode": clicking (or accidentally
    selecting text) in the window enters select mode and BLOCKS the process the
    next time it writes to stdout — which our logging does constantly. Because
    Python's logging holds a lock during that write, one blocked write stalls
    every thread (the booking watcher AND the contact-details popup), and only a
    keypress in the console clears the selection and unfreezes everything. Turn
    QuickEdit off so a click can't do this. No-op off Windows or when no console
    is attached (e.g. running as a service).
    """
    if sys.platform != "win32":
        return
    try:
        import ctypes
        kernel32 = ctypes.windll.kernel32
        STD_INPUT_HANDLE       = -10
        ENABLE_EXTENDED_FLAGS  = 0x0080
        ENABLE_QUICK_EDIT_MODE = 0x0040
        handle = kernel32.GetStdHandle(STD_INPUT_HANDLE)
        mode = ctypes.c_uint()
        if not kernel32.GetConsoleMode(handle, ctypes.byref(mode)):
            return  # no console (service / redirected) — nothing to do
        new_mode = (mode.value | ENABLE_EXTENDED_FLAGS) & ~ENABLE_QUICK_EDIT_MODE
        kernel32.SetConsoleMode(handle, new_mode)
    except Exception:
        pass


def main() -> None:
    _disable_console_quickedit()
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s  %(levelname)-8s  %(name)s: %(message)s",
    )
    log = logging.getLogger("agent")

    cfg = load_config()

    # Mirror logs to a rotating file in the data dir so the standalone monitor
    # can tail them for errors. The agent runs in the user session (not a
    # service), so unlike the server there is no NSSM stdout/stderr capture.
    if not TEST_MODE:
        try:
            from logging.handlers import RotatingFileHandler
            log_file = Path(cfg["local_db"]).parent / "agent.log"
            log_file.parent.mkdir(parents=True, exist_ok=True)
            fh = RotatingFileHandler(log_file, maxBytes=2_000_000,
                                     backupCount=3, encoding="utf-8")
            fh.setFormatter(logging.Formatter(
                "%(asctime)s  %(levelname)-8s  %(name)s: %(message)s"))
            logging.getLogger().addHandler(fh)
            log.info("Logging to %s", log_file)
        except Exception:
            log.exception("Could not set up file logging")

    log.info("=" * 60)
    log.info("Ragini agent starting (%s%s)",
             "TEST" if TEST_MODE else "PROD",
             ", HEADLESS" if HEADLESS_MODE else "")
    log.info("  agent_id   : %s", cfg["agent_id"])
    log.info("  server_url : %s", cfg["server_url"])
    log.info("  config     : %s", CFG_PATH)
    log.info("=" * 60)

    # 1. Local DB (+ print ledger on the PC physically wired to the printer)
    _ldb.init_local_db(cfg["local_db"])
    is_print_host = bool(cfg.get("has_printer", True))
    if is_print_host:
        _ledger.init_ledger(cfg["print_ledger_db"])

    # 2. Outbound queue sender
    server_queue = _lq.LocalQueue(
        db_path=cfg["local_db"],
        agent_id=cfg["agent_id"],
        api_key=cfg["api_key"],
        server_url=cfg["server_url"],
        poll_interval=cfg["queue_poll_seconds"],
        backoff_initial=cfg["backoff_initial_s"],
        backoff_max=cfg["backoff_max_s"],
    )
    server_queue.start()

    if server_queue.ping_server():
        log.info("✓ Server reachable")
    else:
        log.warning("Server not reachable yet — queue will retry automatically")

    # 3. Popup queue — only used when not in headless mode AND the popup is enabled
    popup_enabled = cfg.get("contact_popup_enabled", False)
    popup_queue = queue.Queue() if (not HEADLESS_MODE and popup_enabled) else None
    if not popup_enabled:
        log.info("Contact-details popup is PAUSED (contact_popup_enabled=false)")

    # 4. Watchers
    # Native Yes/No prompt for "print this updated bill?" (replaces the old
    # Tkinter popup). Disabled when headless or turned off in config.
    update_prompt = None
    if cfg.get("confirm_update_print", True) and not HEADLESS_MODE:
        update_prompt = _prompt.PromptWorker()
        update_prompt.start()

    booking_obs = _booking.start_booking_watcher(cfg, server_queue,
                                                 popup_queue=popup_queue,
                                                 prompt=update_prompt)
    report_obs  = _report.start_report_watcher(cfg, server_queue)
    # Bill print watcher. Printer host → prints, ledger decides copies. Other
    # agents → forward each bill to the host (print_host) and let it decide.
    print_obs   = _print.start_print_watcher(
        cfg,
        forward_to=(None if is_print_host else cfg.get("print_host", "")),
        ledger_db=(cfg["print_ledger_db"] if is_print_host else None),
        entry_copies=int(cfg.get("entry_bill_copies", 2)),
    )
    if not is_print_host and cfg.get("print_host"):
        _log_print_host_resolution(cfg["print_host"])
    # Second watcher for the document/A4 printer (lab reports), if this PC has
    # one. Reports print RAW (un-branded) onto the clinic's letterhead.
    report_print_obs = None
    if cfg.get("report_printer_name"):
        report_print_obs = _print.start_print_watcher(
            cfg,
            queue_dir=cfg.get("report_print_queue", "./data/report_print_queue"),
            printer_name=cfg["report_printer_name"],
        )
    # Remote-print listener (server / other agents → this agent's printers).
    print_srv   = _print_srv.start_print_server(cfg)

    # Periodic maintenance: flush the print ledger (host) + delete old
    # successfully-handled PDFs so they don't fill the disk.
    _hk.start_housekeeping(cfg)

    # Report stuck/failed items to the server (owner can view + clear them).
    _hr.start_health_reporter(cfg)

    # 5. Tk mainloop — or a no-GUI sleep loop when headless OR the contact popup
    # is disabled. With the popup off there's nothing for the Tk window to do, so
    # we skip it entirely (no Tkinter window appears at all).
    if HEADLESS_MODE or not popup_enabled:
        log.info("Running with NO GUI (%s)",
                 "headless" if HEADLESS_MODE else "contact popup disabled")

        stop_event = {"go": False}
        def handle_signal(signum, frame):
            log.info("Signal %d received, shutting down…", signum)
            stop_event["go"] = True
        signal.signal(signal.SIGINT, handle_signal)
        signal.signal(signal.SIGTERM, handle_signal)

        try:
            while not stop_event["go"]:
                time.sleep(0.5)
        finally:
            booking_obs.stop(); booking_obs.join(timeout=3)
            report_obs.stop();  report_obs.join(timeout=3)
            print_obs.stop();   print_obs.join(timeout=3)
            if report_print_obs: report_print_obs.stop(); report_print_obs.join(timeout=3)
            if print_srv: print_srv.shutdown()
            server_queue.stop()
            log.info("Agent stopped cleanly")
        return

    # Interactive mode — Tk root for popups
    import tkinter as tk
    root = tk.Tk()
    root.title(f"Ragini Agent — {cfg['agent_id']}")
    root.geometry("420x180")
    root.configure(bg="#1a1a2e")

    tk.Label(root, text=f"Ragini Agent · {cfg['agent_id']}",
             bg="#1a1a2e", fg="#ffffff",
             font=("Helvetica", 14, "bold")).pack(pady=(18, 4))
    tk.Label(root, text="Watching for booking slips and lab reports…",
             bg="#1a1a2e", fg="#aabbcc",
             font=("Helvetica", 10)).pack()
    tk.Label(root, text=f"Server: {cfg['server_url']}",
             bg="#1a1a2e", fg="#aabbcc",
             font=("Helvetica", 9)).pack(pady=(10, 0))
    tk.Label(root, text="(close this window to stop the agent)",
             bg="#1a1a2e", fg="#666b85",
             font=("Helvetica", 8)).pack(pady=(20, 0))

    # Start polling for popup requests (only when the popup is enabled)
    if popup_queue is not None:
        tick = _make_popup_handler(root, popup_queue, server_queue)
        root.after(300, tick)

    # Clean shutdown when window closed
    def _on_root_close():
        log.info("Window closed — shutting down…")
        booking_obs.stop()
        report_obs.stop()
        print_obs.stop()
        if report_print_obs:
            report_print_obs.stop()
        if print_srv:
            print_srv.shutdown()
        server_queue.stop()
        root.destroy()
        log.info("Agent stopped cleanly")

    root.protocol("WM_DELETE_WINDOW", _on_root_close)
    root.mainloop()


if __name__ == "__main__":
    main()
