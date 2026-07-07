"""
prompt.py — reliable Yes/No desktop prompts for the agent, WITHOUT Tkinter.

The old Tkinter popup stopped appearing after a couple of bills — a Tk event
loop driven from a background thread is fragile and wedges. This uses the OS's
native modal dialog instead:

  • Windows → Win32 MessageBox via ctypes. No event loop, thread-safe, and it
    cannot get "stuck" after N prompts the way the Tk loop did.
  • macOS   → osascript dialog (dev convenience).
  • else / no GUI → defaults to Yes so nothing is silently dropped.

Prompts are shown ONE AT A TIME on a dedicated worker thread, so a slow operator
never blocks the booking/print pipeline — records keep syncing regardless; only
the (optional) printing of an updated bill waits for the answer.
"""

import logging
import queue
import threading
import platform

log = logging.getLogger(__name__)


def confirm(title: str, message: str) -> bool:
    """Show a native modal Yes/No dialog. True = Yes. Falls back to True where
    no interactive GUI is available (so a bill is never silently skipped)."""
    sysname = platform.system().lower()
    try:
        if sysname == "windows":
            import ctypes
            MB_YESNO         = 0x00000004
            MB_ICONQUESTION  = 0x00000020
            MB_SYSTEMMODAL   = 0x00001000   # always-on-top, no parent window needed
            MB_SETFOREGROUND = 0x00010000
            IDYES = 6
            res = ctypes.windll.user32.MessageBoxW(
                0, message, title,
                MB_YESNO | MB_ICONQUESTION | MB_SYSTEMMODAL | MB_SETFOREGROUND,
            )
            return res == IDYES
        if sysname == "darwin":
            import subprocess
            script = (f'display dialog {message!r} with title {title!r} '
                      'buttons {"No", "Yes"} default button "Yes"')
            r = subprocess.run(["osascript", "-e", script],
                               capture_output=True, text=True, timeout=300)
            return r.returncode == 0 and "Yes" in r.stdout
    except Exception:
        log.exception("Prompt failed; defaulting to Yes")
    return True


class PromptWorker:
    """Serialises Yes/No prompts on one daemon thread. Each job is
    (title, message, on_yes); on_yes() runs only if the operator clicks Yes."""

    def __init__(self):
        self._q: "queue.Queue" = queue.Queue()
        self._thread = None

    def start(self) -> None:
        if self._thread and self._thread.is_alive():
            return
        self._thread = threading.Thread(target=self._run, daemon=True, name="prompt")
        self._thread.start()
        log.info("Prompt worker started (native Yes/No dialogs)")

    def ask(self, title: str, message: str, on_yes) -> None:
        self._q.put((title, message, on_yes))

    def _run(self) -> None:
        while True:
            title, message, on_yes = self._q.get()
            try:
                if confirm(title, message):
                    on_yes()
            except Exception:
                log.exception("Prompt job failed")
