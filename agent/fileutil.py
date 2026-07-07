"""Small filesystem helpers shared by the agent watchers."""

import re
from datetime import datetime
from pathlib import Path

# A booking slip carries its bill identity (patient_id + date) in its filename so
# the PRINTER HOST can look it up in its print ledger and decide the copy count
# (entry bill → 2, later updates → 1). The date is stored compact (YYYYMMDD)
# because a filename can't hold the slip's dd/mm/yyyy slashes.
#   ragbill_<patient_id>_<YYYYMMDD>.pdf   (collision suffix _2, _3 … tolerated)
_BILL_RE = re.compile(r"^ragbill_([A-Za-z0-9]+)_(\d{8})(?:_\d+)?$")


def date_compact(date_str: str) -> str:
    """dd/mm/yyyy → YYYYMMDD; falls back to the first 8 digits of the string."""
    for fmt in ("%d/%m/%Y", "%Y-%m-%d", "%d-%m-%Y"):
        try:
            return datetime.strptime((date_str or "").strip(), fmt).strftime("%Y%m%d")
        except ValueError:
            continue
    digits = re.sub(r"\D", "", date_str or "")
    return digits[:8] if len(digits) >= 8 else (digits or "00000000")


def bill_basename(patient_id: str, date_str: str) -> str:
    """Name a rendered bill so its identity survives to the printer host."""
    pid = re.sub(r"[^A-Za-z0-9]", "", str(patient_id)) or "x"
    return f"ragbill_{pid}_{date_compact(date_str)}.pdf"


def parse_bill_identity(name: str):
    """Return (patient_id, YYYYMMDD) parsed from a bill filename, else None."""
    stem = name[:-4] if name.lower().endswith(".pdf") else name
    m = _BILL_RE.match(stem)
    return (m.group(1), m.group(2)) if m else None


def nonclashing_dest(dest_dir: Path, name: str) -> Path:
    """Return ``dest_dir/name`` unchanged, or ``dest_dir/<stem>_2<suffix>``,
    ``_3`` … if a file of that name already exists.

    This keeps the original filename through processing (no timestamp prefixes
    or ``_thermal`` suffixes) while never overwriting an existing file.
    """
    dest = dest_dir / name
    if not dest.exists():
        return dest
    stem, suffix = Path(name).stem, Path(name).suffix
    i = 2
    while True:
        cand = dest_dir / f"{stem}_{i}{suffix}"
        if not cand.exists():
            return cand
        i += 1
