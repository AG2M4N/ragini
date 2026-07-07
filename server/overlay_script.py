"""
overlay_script.py — Image overlays for branded lab-report PDFs.

Six positions per page, each fully configurable from the agent's config.json:

    top_left      top_right
                                       right_margin
            center

    bottom_left   bottom_right

Each position takes:
  - image:  path to a PNG file (placed in /assets/)
  - rect:   width, height, scale_x, scale_y plus position-dependent
            margins/offsets (see _DEFAULT_RECTS for the keys each uses)

Drop the six PNG files into ragini/agent/assets/ (or wherever your config
points). Missing images are skipped with a warning, not a hard error.

Can also be run as a CLI so the server brands reports in an isolated, killable
subprocess (a malformed PDF can wedge PyMuPDF in C code that an in-process
timeout cannot interrupt). Usage:
    python overlay_script.py <src.pdf> <dest.pdf>      # config JSON on stdin
"""

from __future__ import annotations

import logging
from pathlib import Path

import fitz  # PyMuPDF

log = logging.getLogger(__name__)

# ─ Default rectangle configs (overridable via agent config) ───────────────
_DEFAULT_RECTS = {
    "top_left":     {"width": 195, "height": 195, "margin_x": 0,   "margin_y": -42,
                      "scale_x": 0.95, "scale_y": 0.95},
    "top_right":    {"width": 200, "height": 200, "margin_x": 20,  "margin_y": -60,
                      "scale_x": 1.0, "scale_y": 1.0},
    "bottom_right": {"width": 350, "height": 350, "margin_x": 20,  "margin_y": -130,
                      "scale_x": 1.0, "scale_y": 1.0},
    "center":       {"width": 300, "height": 300, "offset_x": 0,   "offset_y": 0,
                      "scale_x": 2.0, "scale_y": 2.0},
    "bottom_left":  {"width": 140, "height": 140, "margin_x": -7,  "margin_y": 0,
                      "scale_x": 0.65, "scale_y": 0.65},
    "right_margin": {"width": 150, "height": 400, "margin_x": -72, "offset_y": 0,
                      "scale_x": 1.0, "scale_y": 2.5},
}

# ─ Helpers ────────────────────────────────────────────────────────────────

def _resolve(path: str | None) -> str | None:
    """Return a usable filesystem path or None if missing/unset."""
    if not path:
        return None
    p = Path(path)
    return str(p) if p.exists() else None


def _safe_insert(page, rect: fitz.Rect, image_path: str | None):
    if not image_path:
        return
    try:
        page.insert_image(rect, filename=image_path)
    except Exception as exc:
        log.warning("Failed to insert %s at %s: %s", image_path, rect, exc)


# ─ Rect builders (one per position) ───────────────────────────────────────

def _rect_top_left(page_w, page_h, c):
    w = c["width"]  * c.get("scale_x", 1.0)
    h = c["height"] * c.get("scale_y", 1.0)
    return fitz.Rect(c["margin_x"],         c["margin_y"],
                     c["margin_x"] + w,     c["margin_y"] + h)


def _rect_top_right(page_w, page_h, c):
    w = c["width"]  * c.get("scale_x", 1.0)
    h = c["height"] * c.get("scale_y", 1.0)
    return fitz.Rect(page_w - c["margin_x"] - w, c["margin_y"],
                     page_w - c["margin_x"],     c["margin_y"] + h)


def _rect_bottom_right(page_w, page_h, c):
    w = c["width"]  * c.get("scale_x", 1.0)
    h = c["height"] * c.get("scale_y", 1.0)
    return fitz.Rect(page_w - c["margin_x"] - w, page_h - c["margin_y"] - h,
                     page_w - c["margin_x"],     page_h - c["margin_y"])


def _rect_bottom_left(page_w, page_h, c):
    w = c["width"]  * c.get("scale_x", 1.0)
    h = c["height"] * c.get("scale_y", 1.0)
    return fitz.Rect(c["margin_x"],         page_h - c["margin_y"] - h,
                     c["margin_x"] + w,     page_h - c["margin_y"])


def _rect_center(page_w, page_h, c):
    w = c["width"]  * c.get("scale_x", 1.0)
    h = c["height"] * c.get("scale_y", 1.0)
    return fitz.Rect((page_w - w) / 2 + c["offset_x"],
                     (page_h - h) / 2 + c["offset_y"],
                     (page_w + w) / 2 + c["offset_x"],
                     (page_h + h) / 2 + c["offset_y"])


def _rect_right_margin(page_w, page_h, c):
    w = c["width"]  * c.get("scale_x", 1.0)
    h = c["height"] * c.get("scale_y", 1.0)
    return fitz.Rect(page_w - c["margin_x"] - w,
                     (page_h - h) / 2 + c["offset_y"],
                     page_w - c["margin_x"],
                     (page_h + h) / 2 + c["offset_y"])


_BUILDERS = {
    "top_left":     _rect_top_left,
    "top_right":    _rect_top_right,
    "bottom_right": _rect_bottom_right,
    "bottom_left":  _rect_bottom_left,
    "center":       _rect_center,
    "right_margin": _rect_right_margin,
}


# ─ Public API ─────────────────────────────────────────────────────────────

def apply_overlay(
    src: Path,
    dest: Path,
    overlay_config: dict | None = None,
) -> None:
    """Apply image overlays to every page of `src`, saving to `dest`.

    overlay_config (all optional):
        images: { top_left, top_right, bottom_right,
                  center, bottom_left, right_margin } → path string
        rects : same keys → rect config dict (see _DEFAULT_RECTS for keys)

    Missing image files are silently skipped (with a log warning).
    """
    cfg     = overlay_config or {}
    images  = cfg.get("images", {}) or {}
    rects   = {**_DEFAULT_RECTS, **(cfg.get("rects") or {})}

    # Resolve and validate each image path once
    resolved = {pos: _resolve(p) for pos, p in images.items()}
    for pos, path in images.items():
        if path and not resolved[pos]:
            log.warning("Overlay image missing for %s: %s — skipping", pos, path)

    doc = fitz.open(str(src))
    try:
        for page in doc:
            w, h = page.rect.width, page.rect.height
            for pos, builder in _BUILDERS.items():
                rect = builder(w, h, rects[pos])
                _safe_insert(page, rect, resolved.get(pos))

        dest.parent.mkdir(parents=True, exist_ok=True)
        doc.save(str(dest))
        log.info("Overlay applied: %s → %s", src.name, dest.name)
    finally:
        doc.close()


# ─ CLI entry (run as a killable subprocess from the server) ────────────────

def _main(argv: list[str]) -> int:
    import json
    import sys
    if len(argv) < 3:
        print("usage: overlay_script.py <src.pdf> <dest.pdf>  (config on stdin)",
              file=sys.stderr)
        return 2
    raw = sys.stdin.read()
    overlay_config = json.loads(raw) if raw.strip() else None
    apply_overlay(Path(argv[1]), Path(argv[2]), overlay_config=overlay_config)
    return 0


if __name__ == "__main__":
    import sys
    raise SystemExit(_main(sys.argv))
