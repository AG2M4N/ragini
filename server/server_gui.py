"""
server_gui.py — Desktop control window for the Ragini Diagnostic server.

Runs the FastAPI/uvicorn server in a background thread and shows a small window
with live logs and a single "Stop & Exit" button. Stopping (button or the window
X) triggers uvicorn's *graceful* shutdown, which runs the app lifespan cleanup —
the backup scheduler and the pending-report retry scheduler are stopped, and any
in-flight request is allowed to finish — before the process exits. SQLite commits
are already durable, so a graceful stop means nothing is left half-written.

Run:
    python server_gui.py
    python server_gui.py --test
"""

import logging
import queue
import threading
import tkinter as tk
from tkinter import messagebox, scrolledtext

import uvicorn

# Warm-dark "ledger" palette, matching the web/mobile UI.
BG     = "#0e0d0b"
CARD   = "#15140f"
FG     = "#f5eedc"
FG_DIM = "#a59d8a"
ACCENT = "#e6a648"
GOOD   = "#86b89c"
BAD    = "#d8654a"

_MAX_LOG_LINES = 1000


class _QueueLogHandler(logging.Handler):
    """Funnels log records to the Tk thread via a thread-safe queue."""

    def __init__(self, q: "queue.Queue[str]"):
        super().__init__()
        self.q = q

    def emit(self, record: logging.LogRecord) -> None:
        try:
            self.q.put_nowait(self.format(record))
        except Exception:
            pass


def run_gui(app, cfg: dict) -> None:
    """Serve `app` with uvicorn in a background thread and show the control
    window. `cfg` provides server_host / server_port. A graceful stop runs the
    app's lifespan shutdown (schedulers stopped, in-flight requests finished)."""
    log_queue: "queue.Queue[str]" = queue.Queue()
    handler = _QueueLogHandler(log_queue)
    handler.setFormatter(
        logging.Formatter("%(asctime)s  %(levelname)-7s  %(message)s",
                          datefmt="%H:%M:%S")
    )
    root_logger = logging.getLogger()
    root_logger.addHandler(handler)
    root_logger.setLevel(logging.INFO)

    host = cfg["server_host"]
    port = int(cfg["server_port"])
    url  = f"http://{'<this-pc-ip>' if host == '0.0.0.0' else host}:{port}"

    server = uvicorn.Server(uvicorn.Config(app, host=host, port=port,
                                           log_config=None,
                                           # Same as KEEP_ALIVE_SECONDS in server.py.
                                           timeout_keep_alive=75))
    server_thread = threading.Thread(target=server.run, daemon=True)
    server_thread.start()

    root = tk.Tk()
    root.title("Ragini Diagnostic — Server")
    root.configure(bg=BG)
    root.geometry("640x440")
    root.minsize(540, 380)

    head = tk.Frame(root, bg=BG)
    head.pack(fill="x", padx=16, pady=(14, 6))
    tk.Label(head, text="Ragini Diagnostic — Server", bg=BG, fg=FG,
             font=("Segoe UI", 14, "bold")).pack(anchor="w")
    status_var = tk.StringVar(value="Starting…")
    status_lbl = tk.Label(head, textvariable=status_var, bg=BG, fg=ACCENT,
                          font=("Segoe UI", 10))
    status_lbl.pack(anchor="w", pady=(2, 0))

    logbox = scrolledtext.ScrolledText(root, bg=CARD, fg=FG_DIM, bd=0,
                                       insertbackground=FG,
                                       font=("Consolas", 9), wrap="none")
    logbox.pack(fill="both", expand=True, padx=16, pady=8)
    logbox.configure(state="disabled")

    foot = tk.Frame(root, bg=BG)
    foot.pack(fill="x", padx=16, pady=(0, 14))
    tk.Label(foot, text=f"API: {url}", bg=BG, fg=FG_DIM,
             font=("Consolas", 9)).pack(side="left")

    stopping = {"active": False}

    def do_exit() -> None:
        if stopping["active"]:
            return
        if not messagebox.askokcancel(
            "Stop server",
            "Stop the Ragini server safely and close?\n\n"
            "In-flight requests finish and the backup scheduler is shut\n"
            "down cleanly first — no data is lost."
        ):
            return
        stopping["active"] = True
        status_var.set("Stopping safely — please wait…")
        status_lbl.configure(fg=BAD)
        exit_btn.configure(state="disabled", text="Stopping…")
        server.should_exit = True

        def wait_for_stop() -> None:
            if server_thread.is_alive():
                root.after(150, wait_for_stop)
            else:
                root.destroy()
        root.after(150, wait_for_stop)

    exit_btn = tk.Button(foot, text="Stop & Exit", command=do_exit,
                         bg=BAD, fg="#1a0f0a", activebackground="#e07a5f",
                         relief="flat", font=("Segoe UI", 10, "bold"),
                         padx=16, pady=6, cursor="hand2")
    exit_btn.pack(side="right")

    root.protocol("WM_DELETE_WINDOW", do_exit)

    def drain() -> None:
        while True:
            try:
                line = log_queue.get_nowait()
            except queue.Empty:
                break
            logbox.configure(state="normal")
            logbox.insert("end", line + "\n")
            line_count = int(logbox.index("end-1c").split(".")[0])
            if line_count > _MAX_LOG_LINES:
                logbox.delete("1.0", f"{line_count - _MAX_LOG_LINES}.0")
            logbox.see("end")
            logbox.configure(state="disabled")

        if not stopping["active"]:
            if server.started:
                status_var.set(f"Running · {url}")
                status_lbl.configure(fg=GOOD)
            else:
                status_var.set("Starting…")
                status_lbl.configure(fg=ACCENT)
        root.after(200, drain)

    root.after(200, drain)
    root.mainloop()


if __name__ == "__main__":
    # Standalone dev launch: `python server_gui.py [--test]`.
    import server as srv
    run_gui(srv.app, srv.cfg)
