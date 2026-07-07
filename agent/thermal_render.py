#!/usr/bin/env python3
"""
thermal_render.py — Render a parsed booking-slip dict to a thermal-receipt PDF.

This is the *rendering* half of the thermal pipeline (reportlab only — no
PyMuPDF/OCR). It is split out from thermal_formatter.py so the SERVER can render
the same receipt on demand (for "Print" / "Share" from the web + mobile apps)
without pulling in the parser's heavy fitz/tesseract dependencies.

KEEP IN SYNC: an identical copy lives at server/thermal_render.py. If you change
the layout here, copy the file across (they must stay byte-for-byte identical so
a bill prints the same whether the agent rendered it automatically or the server
rendered it for a manual reprint).

`render_thermal(data, out)` accepts a filesystem path *or* a writable file-like
object (e.g. io.BytesIO) as `out`, so the server can render straight to memory.
"""

from reportlab.lib.units import mm
from reportlab.pdfgen import canvas as rl_canvas
from reportlab.lib.utils import simpleSplit
from reportlab.pdfbase.pdfmetrics import stringWidth

# ── Thermal receipt layout — toggle sections on/off ──────────────────────────
SHOW = {
    "patient_name":      True,   # Patient: Mr. SURENDAR SINGH
    "patient_id":        True,   # ID: 2606030003
    "date_serial":       True,   # Date: 03/06/2026  Sl#3
    "time":              True,   # Time: 8:57:05 AM
    "age_sex":           True,   # Age/Sex: 86 Yrs. / Male
    "ref_doctor":        True,   # Ref Dr: Dr. H.N.Singh
    "test_sub_items":    True,   # Sub-tests inside packages (e.g. HB A1C, T3 ...)
    "financial_summary": True,   # Charged / Received / Balance breakdown
    "signature_line":    True,   # User ID + Authorised Signatory
}

# ── Static header lines (clinic-wide — not parsed from each slip) ─────────────
# Printed in the receipt header, just under the address/phone numbers. They are
# identical on every bill so they live here. Replace SAMPLE_COLLECTION_NO with
# the real home sample-collection number when you have it.
LAB_TIMINGS = (
    "Mon-Sat: 8 AM to 8 PM",
    "Sunday: 8 AM to 6 PM",
)
SAMPLE_COLLECTION_NO = "8799142390"

# ── Page geometry ─────────────────────────────────────────────────────────────
# ROLL_MM is the physical paper width (used only for the output filename).
ROLL_MM = 80
# PRINT_MM is the *printable* width. Thermal printers print only part of the
# paper, starting from the LEFT edge — an 80 mm printer usually prints ~72 mm
# and clips anything past it. The receipt is laid out to PRINT_MM, so it hugs
# the left of the paper and the right side is never cut off.
#   → If the right edge STILL clips, lower this (e.g. 70, 68).
#   → If your printer prints the full width, raise it toward ROLL_MM (80).
# Every column, centre line and right-aligned charge derives from PW/CW, so
# this is the only value to change.
PRINT_MM = 72
PW = PRINT_MM * mm
# Shift the whole receipt LEFT by this many mm: it trims the left margin and pads
# the right margin by the same amount, so content moves left AND the right edge
# pulls inward to clear the printhead — without anything falling off the page.
#   → increase if the right still clips; 0 = symmetric/centred.
LEFT_SHIFT_MM = 4
_BASE_M = 3.0 * mm
ML = max(1.0 * mm, _BASE_M - LEFT_SHIFT_MM * mm)
MR = _BASE_M + LEFT_SHIFT_MM * mm
MT = 5.0 * mm             # top margin — blank space above the first line
MB = 2.0 * mm             # bottom margin baked into the height
# Extra blank feed added below the last line so the cutter/tear has clearance.
# Lower TAIL_MM to cut trailing whitespace; raise it if the last line prints too
# close to the cut. (Top whitespace is MT.)
TAIL_MM = 4.0
CW = PW - ML - MR
CX = ML + CW / 2          # centre of the content area (centred text anchors here)

B = "Helvetica-Bold"
R = "Helvetica"

FS_LAB   = 13.0   # lab name — main heading (enlarged for readability)
FS_TITLE = 11.5   # "BOOKING SLIP" heading (enlarged for readability)
FS_BODY  = 8.5
FS_SMALL = 7.0

LH_LAB   = 15.0
LH_TITLE = 13.5
LH_BODY  = 11.0
LH_SMALL =  9.0

GAP  = 3.0
RULE = 1.0

SR_W  = 14.0
CHG_W = 30.0
NM_W  = CW - SR_W - CHG_W

# ── Separator line gaps (points below each horizontal rule) ───────────────────
# Increase a value to push the text further down from that line.
SEP_AFTER_BOOKING    = 7  # line below "BOOKING SLIP" → first patient row
SEP_AFTER_PATIENTS   = 6   # line below patient section → "# / Test / Rs." header
SEP_AFTER_COL_HEADER = 5   # line below "# / Test / Rs." → first test row
SEP_AFTER_TESTS      = 7   # line below last test row → TOTAL
SEP_AFTER_PAID       = 7   # line below [ PAID / DUE ] → Charged/Received
SEP_AFTER_BALANCE    = 0   # line after Balance (bottom of receipt)

# Blank vertical space left for a physical signature, between the User ID and the
# "Authorised Signatory" label. Raise for more signing room (points; ~40 ≈ 14 mm).
SIGN_GAP = 40


# ── Text helpers ──────────────────────────────────────────────────────────────

def sw(text, font, size):
    return stringWidth(text, font, size)

def wraplines(text, font, size, width):
    lines = simpleSplit(text, font, size, width)
    return lines if lines else [text]


# ── Render thermal PDF (ROLL_MM wide) ─────────────────────────────────────────

def _patient_rows(data):
    """Return (label, value) pairs for patient section, filtered by SHOW."""
    rows = []
    if SHOW["patient_name"]:  rows.append(("Patient", data["patient_name"]))
    if SHOW["patient_id"]:    rows.append(("ID",      data["patient_id"]))
    if SHOW["date_serial"]:   rows.append(("Date",    f"{data['date']}  Sl#{data['serial_no']}"))
    if SHOW["time"]:          rows.append(("Time",    data["time"]))
    if SHOW["age_sex"]:       rows.append(("Age/Sex", f"{data['age']} / {data['sex']}"))
    if SHOW["ref_doctor"]:    rows.append(("Ref Dr",  data["ref_doctor"]))
    return rows


def _estimate_height(data):
    h = MT + MB
    h += LH_LAB - 5
    for line in data["address"]:
        h += len(wraplines(line, R, FS_SMALL, CW)) * LH_SMALL
    h += LH_SMALL + 1                     # sample-collection number → timings gap
    h += LH_SMALL                         # "Lab Timings" label
    h += len(LAB_TIMINGS) * LH_SMALL - 4  # opening-hours lines (tight last)
    h += GAP + RULE                       # gap below timings + top rule
    h += 2 * 5.0 + FS_TITLE               # centred BOOKING SLIP (slight over-est)
    h += RULE + SEP_AFTER_BOOKING

    for label, value in _patient_rows(data):
        lw = sw(label + ": ", B, FS_BODY)
        h += len(wraplines(value, R, FS_BODY, CW - lw)) * (LH_BODY + 1)
    h += RULE + SEP_AFTER_PATIENTS

    h += LH_BODY + 1 + RULE + SEP_AFTER_COL_HEADER
    for t in data["tests"]:
        h += len(wraplines(t["name"], B, FS_BODY, NM_W)) * LH_BODY
        if SHOW["test_sub_items"]:
            for sub in t["sub_items"]:
                h += len(wraplines(sub, R, FS_SMALL, NM_W + SR_W - 2)) * LH_SMALL
        h += 1
    h += RULE + SEP_AFTER_TESTS
    has_disc = data.get("discount", 0) > 0
    h += (LH_BODY + 1)
    if has_disc:
        h += 2 * (LH_BODY + 1)   # Discount row + Payable row
    h += (LH_BODY + 2) + RULE + SEP_AFTER_PAID
    if SHOW["financial_summary"]:
        n = 3 + (1 if has_disc else 0)
        h += n * (LH_BODY + 1) + RULE + SEP_AFTER_BALANCE
    if SHOW["signature_line"]:
        h += 5 + SIGN_GAP + (LH_BODY + 6)
        if str(data.get("operator", "")).strip():
            h += LH_BODY + 1
    return h + TAIL_MM * mm


def render_thermal(data, out):
    ph = _estimate_height(data)
    # `out` may be a path (str/Path) or a writable file object (BytesIO). reportlab
    # treats a stringified BytesIO as a filename, so branch explicitly.
    target = out if hasattr(out, "write") else str(out)
    c = rl_canvas.Canvas(target, pagesize=(PW, ph))
    _draw(c, data, ph)
    c.save()


def _draw(c, data, ph):
    pen = [ph - MT]

    def down(d):   pen[0] -= d
    def gap(h=GAP): down(h)

    def hline(lw=0.5):
        c.setLineWidth(lw)
        c.line(ML, pen[0], PW - MR, pen[0])
        down(RULE)

    c.setFont(B, FS_LAB)
    c.drawCentredString(CX, pen[0], data["lab_name"])
    down(LH_LAB - 5)

    for addr in data["address"]:
        for wl in wraplines(addr, R, FS_SMALL, CW):
            c.setFont(R, FS_SMALL)
            c.drawCentredString(CX, pen[0], wl)
            down(LH_SMALL)

    # Sample-collection number, directly under the address/phone numbers.
    c.setFont(B, FS_BODY)
    c.drawCentredString(CX, pen[0], f"For Home Collection Call: {SAMPLE_COLLECTION_NO}")
    down(LH_SMALL + 1)            # tight gap down to the lab-timings block

    # Lab opening hours, under a label.
    c.setFont(B, FS_SMALL)
    c.drawCentredString(CX, pen[0], "Lab Timings")
    down(LH_SMALL)
    c.setFont(R, FS_SMALL)
    last = len(LAB_TIMINGS) - 1
    for i, tline in enumerate(LAB_TIMINGS):
        c.drawCentredString(CX, pen[0], tline)
        down(LH_SMALL if i < last else LH_SMALL - 4)   # tighter below last line

    gap(); hline()                # small gap below timings, then the top rule
    # Centre "BOOKING SLIP" vertically between the two rules.
    pad = 5.0
    down(pad + 0.718 * FS_TITLE - RULE)   # 0.718 = Helvetica cap-height fraction
    c.setFont(B, FS_TITLE)
    c.drawCentredString(CX, pen[0], "BOOKING SLIP")
    down(pad)
    hline(); down(SEP_AFTER_BOOKING)

    def kv(label, value):
        c.setFont(B, FS_BODY)
        c.drawString(ML, pen[0], label + ":")
        lw = sw(label + ": ", B, FS_BODY)
        c.setFont(R, FS_BODY)
        vlines = wraplines(value, R, FS_BODY, CW - lw)
        c.drawString(ML + lw, pen[0], vlines[0])
        down(LH_BODY + 1)
        for vl in vlines[1:]:
            c.setFont(R, FS_BODY)
            c.drawString(ML + lw, pen[0], vl)
            down(LH_BODY + 1)

    for label, value in _patient_rows(data):
        kv(label, value)

    hline(); down(SEP_AFTER_PATIENTS)

    c.setFont(B, FS_BODY)
    c.drawString(ML, pen[0], "#")
    c.drawString(ML + SR_W, pen[0], "Test")
    c.drawRightString(ML + CW, pen[0], "Rs.")
    down(LH_BODY + 1)
    hline(0.3); down(SEP_AFTER_COL_HEADER)

    for t in data["tests"]:
        name_lines = wraplines(t["name"], B, FS_BODY, NM_W)
        charge_str = str(t["charge"])

        c.setFont(B, FS_BODY)
        c.drawString(ML, pen[0], t["sr"])
        c.drawString(ML + SR_W, pen[0], name_lines[0])
        c.setFont(R, FS_BODY)
        c.drawRightString(ML + CW, pen[0], charge_str)
        down(LH_BODY)

        for nl in name_lines[1:]:
            c.setFont(B, FS_BODY)
            c.drawString(ML + SR_W, pen[0], nl)
            down(LH_BODY)

        if SHOW["test_sub_items"]:
            c.setFont(R, FS_SMALL)
            for sub in t["sub_items"]:
                for sl in wraplines(sub, R, FS_SMALL, NM_W + SR_W - 2):
                    c.drawString(ML + SR_W + 2, pen[0], sl)
                    down(LH_SMALL)
        down(1)

    hline(0.3); down(SEP_AFTER_TESTS)

    c.setFont(B, FS_BODY + 0.5)
    c.drawString(ML, pen[0], "TOTAL")
    c.drawRightString(ML + CW, pen[0], f"Rs.{data['total_charged']}")
    down(LH_BODY + 1)

    if data["discount"] > 0:
        net = data["total_charged"] - data["discount"]
        c.setFont(R, FS_BODY)
        c.drawString(ML, pen[0], "Discount")
        c.drawRightString(ML + CW, pen[0], f"- Rs.{data['discount']}")
        down(LH_BODY + 1)
        c.setFont(B, FS_BODY + 0.5)
        c.drawString(ML, pen[0], "Payable")
        c.drawRightString(ML + CW, pen[0], f"Rs.{net}")
        down(LH_BODY + 1)

    c.setFont(B, FS_BODY)
    c.drawCentredString(CX, pen[0], f"[ {data['paid_status']} ]")
    down(LH_BODY + 2)
    hline(); down(SEP_AFTER_PAID)

    if SHOW["financial_summary"]:
        c.setFont(R, FS_BODY)
        c.drawString(ML, pen[0], f"Charged  : Rs.{data['total_charged']}")
        down(LH_BODY + 1)
        if data["discount"] > 0:
            c.drawString(ML, pen[0], f"Discount : Rs.{data['discount']}")
            down(LH_BODY + 1)
        c.drawString(ML, pen[0], f"Received : Rs.{data['total_received']}")
        down(LH_BODY + 1)
        c.setFont(B, FS_BODY)
        c.drawString(ML, pen[0], f"Balance  : Rs.{data['balance']}")
        down(LH_BODY + 2)
        hline(0.3); down(SEP_AFTER_BALANCE)

    if SHOW["signature_line"]:
        down(5)
        operator = str(data.get("operator", "")).strip()
        if operator:
            c.setFont(B, FS_BODY)
            c.drawString(ML, pen[0], f"User ID : {operator}")
            down(LH_BODY + 1)
        down(SIGN_GAP)
        c.setFont(B, FS_BODY)
        c.drawString(ML, pen[0], "Authorised Signatory")
