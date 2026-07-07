#!/usr/bin/env python3
"""
thermal_formatter.py
Convert RAGINI DIAGNOSTIC A4 booking-slip PDFs to thermal receipt PDFs
(roll width set by ROLL_MM below — default 80 mm; use 58 for a 58 mm printer).

Usage:
    python thermal_formatter.py input.pdf [more.pdf ...]
    python thermal_formatter.py --diagnose input.pdf

Requires:
    pip install pymupdf reportlab pytesseract Pillow
    brew install tesseract          (macOS)
    # Windows: download installer from https://github.com/UB-Mannheim/tesseract/wiki
"""

import re
import sys
import json
from pathlib import Path

import fitz  # PyMuPDF

# The render half (reportlab layout) lives in thermal_render so the server can
# reuse it for manual reprints/sharing. Re-exported here as tf.render_thermal /
# tf.ROLL_MM so booking_watcher and this module's CLI keep working unchanged.
from thermal_render import ROLL_MM, render_thermal  # noqa: F401  (re-export)

# ── Lab identity (hardcoded — same on every slip) ─────────────────────────────
LAB_NAME    = "RAGINI DIAGNOSTIC"
LAB_ADDRESS = [
    "01, SWASTIK PLAZA, NEAR RAVIDAS GATE,",
    "NEAR AXIS BANK, LANKA, VARANASI",
    "Contact: 0542-2369226, 8004367679, 7499064104",
]

# Layout, fonts and the SHOW section toggles live in thermal_render (shared with
# the server). Tune the receipt there.

# Lines from the A4 PDF that must never appear as test sub-items or parsed text
_NOISE = {
    "for ragini diagnostic", "ragini diagnostic",
    "rag", "for ragini", "for rag",
}

def _is_noise(text: str) -> bool:
    t = text.lower().strip()
    return t in _NOISE or (t.startswith("for ") and "ragini" in t)


# ── Diagnose mode ─────────────────────────────────────────────────────────────

def diagnose(pdf_path):
    doc  = fitz.open(pdf_path)
    page = doc[0]
    print(f"\nPage rect: {page.rect}\n")

    print("=" * 60)
    print("get_text('words')  —  x0  y0  x1  y1  word")
    print("=" * 60)
    for w in page.get_text("words", sort=True):
        print(f"  {w[0]:7.1f}  {w[1]:7.1f}  {w[2]:7.1f}  {w[3]:7.1f}  {w[4]!r}")

    print("\n" + "=" * 60)
    print("Widgets (form fields)")
    print("=" * 60)
    found = False
    for w in page.widgets():
        found = True
        print(f"  {w.field_type_string:20s}  rect={w.rect}  value={w.field_value!r}")
    if not found:
        print("  (none)")

    print("\n" + "=" * 60)
    print("OCR preview (requires pytesseract + tesseract)")
    print("=" * 60)
    try:
        ocr = _ocr_items(pdf_path)
        for i in ocr:
            print(f"  x={i['x']:7.1f}  y={i['y']:7.1f}  {i['text']!r}")
    except Exception as exc:
        print(f"  OCR failed: {exc}")

    doc.close()


# ── OCR fallback ──────────────────────────────────────────────────────────────

def _ocr_items(pdf_path, zoom=3.0, page_no=0):
    """
    Render page to image and return all visible words with PDF-coordinate positions.
    Requires:  pip install pytesseract Pillow
               brew install tesseract   (macOS)
    """
    import pytesseract
    from PIL import Image

    doc  = fitz.open(pdf_path)
    page = doc[page_no]
    mat  = fitz.Matrix(zoom, zoom)
    pix  = page.get_pixmap(matrix=mat)
    img  = Image.frombytes("RGB", [pix.width, pix.height], pix.samples)
    doc.close()

    data = pytesseract.image_to_data(
        img, config="--psm 6",
        output_type=pytesseract.Output.DICT,
    )

    items = []
    for i, word in enumerate(data["text"]):
        word = word.strip()
        conf = int(data["conf"][i])
        if not word or conf < 20:
            continue
        x = data["left"][i]  / zoom
        y = data["top"][i]   / zoom
        w = data["width"][i] / zoom
        h = data["height"][i]/ zoom
        items.append(dict(text=word, x=x, y=y, x1=x+w, y1=y+h))
    return items


# ── Primary text extraction (PyMuPDF) ────────────────────────────────────────

def _fitz_items(pdf_path, page_no=0):
    doc  = fitz.open(pdf_path)
    page = doc[page_no]
    out  = []
    for w in page.get_text("words"):
        t = w[4].strip()
        if not t:
            continue
        x0, y0, x1, y1 = w[0], w[1], w[2], w[3]
        if any(e["text"] == t and abs(e["x"] - x0) < 4.0 and abs(e["y"] - y0) < 4.0
               for e in out):
            continue
        out.append(dict(text=t, x=x0, y=y0, x1=x1, y1=y1))
    doc.close()
    return out


def extract_items(pdf_path, page_no=0):
    """
    Primary: fitz text extraction (fast, accurate for embedded text).
    Fallback: OCR for the right column when charges are vector graphics.
    """
    items = _fitz_items(pdf_path, page_no)

    table_y = None
    for it in sorted(items, key=lambda i: i["y"]):
        if re.search(r'Particulars', it["text"]):
            table_y = it["y"]
            break

    page_w   = max(i["x1"] for i in items) if items else 595.0
    charge_x = page_w * 0.65
    right_items = [i for i in items
                   if i["x"] >= charge_x and (table_y is None or i["y"] >= table_y)]

    if not right_items:
        print("  [INFO] Charges column not in text layer — running OCR fallback...")
        try:
            ocr = _ocr_items(pdf_path, page_no=page_no)

            # Find the Y-gap in fitz content — that's where Total Charge row
            # and footer amounts live (both are also vector graphics).
            fitz_ys = sorted(set(round(i["y"]) for i in items))
            gap_start, gap_end = None, None
            if len(fitz_ys) > 1:
                max_g = 0
                for j in range(len(fitz_ys) - 1):
                    g = fitz_ys[j + 1] - fitz_ys[j]
                    if g > max_g:
                        max_g = g
                        gap_start = fitz_ys[j]
                        gap_end   = fitz_ys[j + 1]

            added = 0
            for item in ocr:
                in_right_col = item["x"] >= charge_x
                in_gap = (gap_start is not None
                          and gap_start + 8 <= item["y"] <= gap_end + 5)
                # Only accept OCR items from regions fitz cannot see:
                #   • right column  → individual charges
                #   • Y-gap         → Total Charge row + footer amounts
                if in_right_col or in_gap:
                    items.append(item)
                    added += 1

            print(f"  [INFO] OCR added {added} items "
                  f"(right-col or gap y={gap_start}–{gap_end}).")
        except ImportError:
            print(
                "\n  *** OCR NOT AVAILABLE ***\n"
                "  Install: pip install pytesseract Pillow\n"
                "           brew install tesseract\n"
            )

    items.sort(key=lambda i: (round(i["y"] / 2) * 2, i["x"]))
    return items


def _dedup_row(row):
    """Within one Y-row, keep only the first occurrence of each word text."""
    seen, result = set(), []
    for item in sorted(row, key=lambda i: i["x"]):
        if item["text"] not in seen:
            seen.add(item["text"])
            result.append(item)
    return result


def group_rows(items, tol=4.0):
    rows, cur, cy = [], [], None
    for it in items:
        if cy is None or abs(it["y"] - cy) > tol:
            if cur:
                rows.append(_dedup_row(cur))
            cur, cy = [it], it["y"]
        else:
            cur.append(it)
    if cur:
        rows.append(_dedup_row(cur))
    return rows


# ── Parse the slip ────────────────────────────────────────────────────────────

def _parse_page(pdf_path, page_no):
    """Positional parse of ONE page. Returns (full_text, tests, table_total).

    Long slips repeat the patient header on every page and split the test table
    across pages (the LAST page carries the Total Charge + footer). parse_slip
    calls this per page, concatenates the tests, and reads the header + footer
    from the combined text.
    """
    items = extract_items(pdf_path, page_no)
    rows  = group_rows(items)

    charge_header = next(
        (i for i in items if re.search(r'Charges?\s*\(Rs', i["text"], re.I)), None
    )
    page_w   = max(i["x1"] for i in items) if items else 595.0
    charge_x = (charge_header["x"] - 5) if charge_header else page_w * 0.65

    def rleft(row):
        return " ".join(i["text"] for i in sorted(row, key=lambda i: i["x"])
                        if i["x"] < charge_x)

    def rright(row):
        return " ".join(i["text"] for i in sorted(row, key=lambda i: i["x"])
                        if i["x"] >= charge_x)

    def rall(row):
        return " ".join(i["text"] for i in sorted(row, key=lambda i: i["x"]))

    full = "\n".join(rall(r) for r in rows)

    # Collect right-column items for two-pass charge matching
    right_col_items = [
        i for i in items
        if i["x"] >= charge_x and re.match(r'^[\d,]+$', i["text"].strip())
    ]

    in_table    = False
    tests       = []
    cur_test    = None
    table_total = 0

    for row in rows:
        left  = rleft(row)
        right = rright(row).strip()
        all_  = rall(row)

        if re.search(r'Sr\.?\s+Particulars', all_):
            in_table = True
            continue
        if not in_table:
            continue
        if re.match(r'Report\s+Date', all_, re.I):
            continue
        if re.search(r'Total\s+Charge\b', all_, re.I):
            if cur_test:
                tests.append(cur_test)
                cur_test = None
            m = re.search(r'([\d,]{3,})', right)
            if m:
                table_total = int(m.group(1).replace(",", ""))
            in_table = False
            continue

        # Signature line — end of table regardless of Total Charge detection
        if _is_noise(all_):
            if cur_test:
                tests.append(cur_test)
                cur_test = None
            in_table = False
            continue

        m_num = re.match(r'^(\d+)\s+(.*)', left.strip())
        if m_num:
            if cur_test:
                tests.append(cur_test)
            sr     = m_num.group(1)
            name   = m_num.group(2).strip()
            charge = int(re.sub(r'[^\d]', '', right)) if re.search(r'\d', right) else 0
            cur_test = dict(sr=sr, name=name, sub_items=[], charge=charge,
                            _y=row[0]["y"])
        else:
            sub = re.sub(r'^[\s.]+', '', left).strip()
            if sub and cur_test is not None and not _is_noise(sub):
                cur_test["sub_items"].append(sub)

    if cur_test:
        tests.append(cur_test)

    # ── Two-pass: match right-column numbers to tests by Y proximity ──────
    for t in tests:
        if t["charge"] == 0 and right_col_items:
            ty      = t.get("_y", 0)
            closest = min(right_col_items, key=lambda i: abs(i["y"] - ty))
            if abs(closest["y"] - ty) < 40:
                t["charge"] = int(re.sub(r'[^\d]', '', closest["text"]))
                right_col_items.remove(closest)

    for t in tests:
        t.pop("_y", None)

    return full, tests, table_total


def parse_slip(pdf_path):
    """Parse a booking slip (1+ pages) into the record dict."""
    doc = fitz.open(pdf_path)
    n_pages = doc.page_count
    # Raw text layer (all pages) — the footer line stays intact here. The
    # positional rows are de-duplicated, which corrupts the footer when an
    # amount repeats (e.g. Charged == Balance), so header/footer fields are read
    # from raw text first.
    raw_full = "\n".join(doc[p].get_text("text") for p in range(n_pages))
    doc.close()

    fulls       = []
    tests       = []
    table_total = 0
    for pno in range(n_pages):
        page_full, page_tests, page_total = _parse_page(pdf_path, pno)
        fulls.append(page_full)
        tests.extend(page_tests)
        if page_total:
            table_total = page_total
    pos_full = "\n".join(fulls)

    # Prefer the raw text layer; fall back to the positional rows for the older
    # slip format whose amounts are vector graphics absent from the text layer.
    full = raw_full

    def g(pat, default=""):
        m = re.search(pat, raw_full, re.I | re.S)
        if not m:
            m = re.search(pat, pos_full, re.I | re.S)
        return m.group(1).strip() if m else default

    # ── Patient fields (identical on every page — first match wins) ────────
    patient_id = g(r'Patient\s+Id\s+(\S+)')
    date       = g(r'Date\s+(\d{2}/\d{2}/\d{4})')
    serial_no  = g(r'Srl\.No\.\s+(\d+)')
    _tm = re.search(r'Time\s+(\d{1,2}:\d{2}(?::\d{2})?)', full, re.I)
    if _tm:
        _ap = re.search(r'\b([AP]M)\b', full[_tm.start():_tm.end() + 40], re.I)
        time_val = _tm.group(1) + (" " + _ap.group(1).upper() if _ap else "")
    else:
        time_val = g(r'(\d{1,2}:\d{2}:\d{2}\s*[AP]M)')
    # Age can be in years OR, for infants, months/days/weeks: "38 Yrs.",
    # "16 Mn.", "12 Days", "6 Wks." — capture the number + its unit.
    age        = g(r'Age\s+(\d+\s*(?:Yrs?|Yr|Mns?|Mths?|Mons?|Months?|Days?|Wks?|Weeks?)\.?)')
    sex_raw    = g(r'Sex\s+([MF])\b')
    sex        = {"M": "Male", "F": "Female"}.get(sex_raw, sex_raw)

    m = re.search(r'Ref\.By\.\s+(.+?)(?:\n|$)', full, re.I)
    ref_doctor = m.group(1).strip() if m else ""
    ref_doctor = re.sub(r'(?i)^Ref\.By\.\s*', '', ref_doctor).strip()

    m = re.search(r'\bName\s+(.*?)\s+Age\s+\d', full, re.I)
    patient_name = m.group(1).strip() if m else ""

    # Operator / signatory code printed under "For RAGINI DIAGNOSTIC" on the slip
    # (e.g. "CHA"). Shown on the thermal bill above the Authorised Signatory line.
    m = re.search(r'For\s+RAGINI\s+DIAGNOSTIC\s*\n+\s*([A-Za-z][A-Za-z0-9]{1,3})\b',
                  raw_full, re.I)
    operator = m.group(1).strip().upper() if m else ""

    # Strip any noise that slipped through as test names or sub-items
    tests = [t for t in tests if not _is_noise(t["name"])]
    for t in tests:
        t["sub_items"] = [s for s in t["sub_items"] if not _is_noise(s)]

    # ── Footer amounts (on the last page only) ────────────────────────────
    def to_int(s):
        return int(re.sub(r'[^\d]', '', s)) if re.search(r'\d', s) else 0

    total_charged  = to_int(g(r'Total\s+Charges?\s*[:\s]\s*Rs\.?\s*([\d,]+)'))
    discount       = to_int(g(r'Discount\s*[:\s]\s*Rs\.?\s*([\d,]+)'))
    total_received = to_int(g(r'Total\s+Received\s*[:\s]\s*Rs\.?\s*([\d,]+)'))
    balance        = to_int(g(r'Balance\s*[:\s]\s*Rs\.?\s*([\d,]+)'))

    # Derive fallbacks if footer not found
    if total_charged == 0:
        total_charged = sum(t["charge"] for t in tests)
    if table_total == 0:
        table_total = total_charged
    net_charged = total_charged - discount
    if total_received == 0 and balance > 0:
        total_received = net_charged - balance
    elif total_received == 0 and balance == 0:
        total_received = net_charged

    paid_status = "** PAID **" if balance == 0 else f"DUE: Rs.{balance}"

    return dict(
        lab_name=LAB_NAME, address=LAB_ADDRESS,
        patient_id=patient_id, date=date, serial_no=serial_no,
        ref_doctor=ref_doctor, time=time_val, operator=operator,
        patient_name=patient_name, age=age, sex=sex,
        tests=tests, table_total=table_total,
        total_charged=total_charged, discount=discount,
        total_received=total_received, balance=balance, paid_status=paid_status,
    )


# ── Arithmetic validation ─────────────────────────────────────────────────────

def validate(data):
    line_sum    = sum(t["charge"] for t in data["tests"])
    net_charged = data["total_charged"] - data["discount"]
    errs = []

    if line_sum != data["total_charged"]:
        errs.append(
            f"Line items sum Rs.{line_sum} != Total Charged Rs.{data['total_charged']}"
        )
    if data["table_total"] and data["table_total"] != data["total_charged"]:
        errs.append(
            f"Table total Rs.{data['table_total']} != Footer total Rs.{data['total_charged']}"
        )
    computed = net_charged - data["total_received"]
    if computed != data["balance"]:
        errs.append(
            f"Computed balance Rs.{computed} != PDF balance Rs.{data['balance']}"
        )

    if errs:
        raise ValueError("Arithmetic validation failed:\n  " + "\n  ".join(errs))


# ── Entry point ───────────────────────────────────────────────────────────────

def main():
    args = sys.argv[1:]
    if not args:
        print("Usage: python thermal_formatter.py [--diagnose] <input.pdf> [more.pdf ...]")
        sys.exit(1)

    if args[0] == "--diagnose":
        for pdf in args[1:]:
            print(f"\n{'='*60}\nDIAGNOSING: {pdf}\n{'='*60}")
            diagnose(pdf)
        return

    for arg in args:
        src = Path(arg)
        if not src.exists():
            print(f"ERROR: file not found: {src}")
            continue

        print(f"\nProcessing: {src.name}")

        try:
            data = parse_slip(str(src))
        except Exception as exc:
            print(f"  PARSE ERROR: {exc}")
            import traceback; traceback.print_exc()
            continue

        print(json.dumps(data, indent=2))

        print(f"  Patient : {data['patient_name']}")
        print(f"  Tests   : {len(data['tests'])}")
        for t in data["tests"]:
            print(f"    [{t['sr']}] {t['name']}  Rs.{t['charge']}")
        print(f"  Total   : Rs.{data['total_charged']}  "
              f"Rcvd: Rs.{data['total_received']}  Bal: Rs.{data['balance']}")

        try:
            validate(data)
            print("  Arithmetic OK")
        except ValueError as exc:
            print(f"  VALIDATION FAILED: {exc}")
            print("  Output suppressed.")
            continue

        out = src.parent / (src.stem + f"_thermal_{ROLL_MM}mm" + src.suffix)
        try:
            render_thermal(data, str(out))
            print(f"  Saved: {out.name}")
        except Exception as exc:
            print(f"  RENDER ERROR: {exc}")
            import traceback; traceback.print_exc()


if __name__ == "__main__":
    main()
