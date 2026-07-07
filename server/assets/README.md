# Report branding overlays

Drop the six branding PNGs here (exact names). The server stamps these onto
every page of each incoming lab report to produce the **branded** copy that
staff view / share / send on WhatsApp. The **raw** (un-branded) copy is kept
separately and is what gets printed on the clinic's own letterhead.

Required files:
- top_left.png
- top_right.png
- bottom_right.png
- center.png        (centre watermark)
- bottom_left.png
- right_margin.png

Positions/sizes are tuned in `overlay_script.py` (`_DEFAULT_RECTS`) or overridden
via the server config `overlay.rects`. Missing files are skipped (logged), not a
hard error. Point elsewhere with `overlay_assets_dir` in the server config.
