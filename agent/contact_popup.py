"""
contact_popup.py — Tkinter modal shown after a NEW booking arrives.

Collects:
  - Patient phone number (free text — staff can enter local format)
  - WhatsApp delivery flag (checkbox, on by default)
  - Expected report time (e.g. '5:00 PM', 'Tomorrow 10 AM')

Behaviour:
  - Modal, focus-stealing — so reception sees it immediately
  - Submit → returned to caller for upload to server
  - Skip   → returned as None; record exists without contact and can be
             edited from the web/mobile app later
  - One popup at a time — main.py serialises requests via a queue
"""

import logging
import tkinter as tk
from tkinter import ttk

log = logging.getLogger(__name__)


# ── Colour palette (matches the server GUI's look) ────────────────────────────
BG_DARK = "#1a1a2e"
BG_CARD = "#16213e"
FG_W    = "#ffffff"
FG_DIM  = "#aabbcc"
ACCENT  = "#0f8a4e"


def show_contact_popup(
    parent: tk.Tk,
    patient: dict,
    on_submit,
    on_close=None,
) -> None:
    """Show the popup as a Toplevel of `parent`.

    patient: {patient_id, date, patient_name, serial_no, ...}
    on_submit(contact: dict) — called when user clicks Submit
                                contact = {phone_number, whatsapp_flag,
                                           expected_report_time}
    on_close()              — called when the window closes (submit or skip)
    """
    win = tk.Toplevel(parent)
    win.title("New Booking — Contact Details")
    win.configure(bg=BG_DARK)
    win.geometry("440x360")
    win.resizable(False, False)
    try:
        win.transient(parent)
        win.grab_set()
        # Float above every other window — including other apps — so reception
        # never misses a booking even when a browser or another program has
        # focus. Stays on top until the popup is handled (it is modal anyway).
        win.attributes("-topmost", True)
        win.lift()
        win.focus_force()
        # Windows frequently ignores the first focus request when another
        # application currently owns the foreground; re-assert once the window
        # is actually mapped so it reliably jumps to the front.
        win.after(50, lambda: (win.lift(), win.focus_force()))
    except Exception:
        pass

    # ── Header ────────────────────────────────────────────────────────────
    header = tk.Frame(win, bg=BG_DARK, pady=12)
    header.pack(fill="x")
    tk.Label(header, text="📋  New Booking",
             bg=BG_DARK, fg=FG_W,
             font=("Helvetica", 14, "bold")).pack(anchor="w", padx=18)

    info = tk.Frame(win, bg=BG_CARD, padx=18, pady=10)
    info.pack(fill="x", padx=12)

    def _row(label, value):
        r = tk.Frame(info, bg=BG_CARD)
        r.pack(fill="x", pady=1)
        tk.Label(r, text=label, bg=BG_CARD, fg=FG_DIM,
                 width=10, anchor="w",
                 font=("Helvetica", 10)).pack(side="left")
        tk.Label(r, text=value, bg=BG_CARD, fg=FG_W,
                 font=("Helvetica", 10, "bold")).pack(side="left")

    _row("Patient :",  patient.get("patient_name", "—"))
    _row("Sl# :",      patient.get("serial_no", "—"))
    _row("ID :",       patient.get("patient_id", "—"))
    _row("Date :",     patient.get("date", "—"))

    # ── Form ──────────────────────────────────────────────────────────────
    form = tk.Frame(win, bg=BG_DARK, padx=18, pady=12)
    form.pack(fill="both", expand=True)

    tk.Label(form, text="Phone number",
             bg=BG_DARK, fg=FG_W,
             font=("Helvetica", 10)).grid(row=0, column=0, sticky="w", pady=4)
    phone_var = tk.StringVar()
    phone_entry = tk.Entry(form, textvariable=phone_var,
                            font=("Helvetica", 11), width=24)
    phone_entry.grid(row=0, column=1, sticky="w", pady=4, padx=8)
    phone_entry.focus()

    tk.Label(form, text="Expected report time",
             bg=BG_DARK, fg=FG_W,
             font=("Helvetica", 10)).grid(row=1, column=0, sticky="w", pady=4)
    rt_var = tk.StringVar()
    tk.Entry(form, textvariable=rt_var,
             font=("Helvetica", 11), width=24).grid(
        row=1, column=1, sticky="w", pady=4, padx=8)

    wa_var = tk.BooleanVar(value=True)
    tk.Checkbutton(form, text="Send report via WhatsApp",
                   variable=wa_var, bg=BG_DARK, fg=FG_W,
                   activebackground=BG_DARK, selectcolor=BG_DARK,
                   font=("Helvetica", 10)).grid(
        row=2, column=0, columnspan=2, sticky="w", pady=10)

    # ── Buttons ───────────────────────────────────────────────────────────
    btns = tk.Frame(win, bg=BG_DARK, pady=10)
    btns.pack(fill="x")

    def _close_and_callback():
        win.destroy()
        if on_close:
            try: on_close()
            except Exception: log.exception("on_close callback failed")

    def _do_submit(event=None):
        contact = {
            "phone_number":         phone_var.get().strip() or None,
            "whatsapp_flag":        bool(wa_var.get()),
            "expected_report_time": rt_var.get().strip() or None,
        }
        try:
            on_submit(contact)
        except Exception:
            log.exception("on_submit callback failed")
        _close_and_callback()

    def _do_skip():
        log.info("Contact popup skipped for %s", patient.get("patient_id"))
        _close_and_callback()

    tk.Button(btns, text="Submit", command=_do_submit,
              bg=ACCENT, fg=FG_W, font=("Helvetica", 11, "bold"),
              padx=20, pady=4, relief="flat").pack(side="right", padx=14)
    tk.Button(btns, text="Skip", command=_do_skip,
              bg=BG_CARD, fg=FG_W, font=("Helvetica", 11),
              padx=18, pady=4, relief="flat").pack(side="right")

    win.bind("<Return>", _do_submit)
    win.bind("<Escape>", lambda e: _do_skip())
    win.protocol("WM_DELETE_WINDOW", _do_skip)
