"""
health_reporter.py — pushes this agent's stuck/failed items to the server so the
OWNER can see and clear them from the web / mobile app, and applies whatever the
owner asked to delete.

Why push (not the server reaching in): agents always reach out to the server,
but the server can't reliably reach an agent (Wi-Fi / NAT). So every
health_interval_s the agent:
  1. builds a snapshot of what's stuck —
       • outbound-queue items still retrying to the server (reports, bills, …)
       • un-parseable PDFs sitting in booking/failed and report/failed
  2. POSTs it to /agent/health,
  3. applies the cancellations the server hands back (the owner pressed Delete):
     it deletes the queue row / failed file so it STOPS retrying.

Best-effort: if the server is unreachable the snapshot is simply skipped and
retried next interval (latest-wins, nothing is queued).
"""

import json
import logging
import threading
import time
from pathlib import Path

import requests

import local_db as _ldb

log = logging.getLogger(__name__)


def _label_for(endpoint: str, payload: dict) -> tuple[str, str]:
    """(kind, human-readable label) for a stuck queue item."""
    if "report" in endpoint:
        who = payload.get("patient_name") or payload.get("patient_id") or "?"
        return "report", f"Report · {who}"
    if "booking" in endpoint:
        data = payload.get("data", {})
        return "bill", f"Bill · patient {data.get('patient_id', '?')} / Sl#{data.get('serial_no', '?')}"
    if "contact" in endpoint:
        return "contact", f"Contact · {payload.get('patient_id', '?')}"
    return "sync", endpoint


def _reason_of(pdf: Path) -> str:
    rf = pdf.with_suffix(pdf.suffix + ".reason.txt")
    if rf.exists():
        try:
            return (rf.read_text(errors="replace").splitlines() or [""])[0][:300]
        except Exception:
            return ""
    return ""


def _failed_files(hot_folder: str) -> list[dict]:
    out = []
    fdir = Path(hot_folder) / "failed"
    if not fdir.is_dir():
        return out
    for f in sorted(fdir.glob("*.pdf")):
        try:
            age = int(time.time() - f.stat().st_mtime)
        except OSError:
            age = 0
        out.append({"name": f.name, "reason": _reason_of(f), "age_seconds": age})
    return out


def build_snapshot(cfg: dict) -> dict:
    queue_failed = []
    for it in _ldb.list_failing_queue(cfg["local_db"]):
        try:
            payload = json.loads(it["payload_json"])
        except Exception:
            payload = {}
        kind, label = _label_for(it["endpoint"], payload)
        queue_failed.append({
            "id":         it["id"],
            "kind":       kind,
            "label":      label,
            "endpoint":   it["endpoint"],
            "attempts":   it["attempts"],
            "last_error": (it["last_error"] or "")[:300],
            "created_at": it["created_at"],
        })
    return {
        "queue_failed":   queue_failed,
        "booking_failed": _failed_files(cfg["booking_hot_folder"]),
        "report_failed":  _failed_files(cfg["report_hot_folder"]),
    }


def _apply_cancellations(cfg: dict, cancels: list[dict]) -> None:
    for c in cancels:
        itype, iid = c.get("item_type"), str(c.get("item_id", ""))
        try:
            if itype == "queue":
                fp = _ldb.delete_queue_item(cfg["local_db"], int(iid))
                if fp:
                    Path(fp).unlink(missing_ok=True)
                log.info("Owner cancelled stuck sync item #%s — deleted", iid)
            elif itype in ("booking_failed", "report_failed"):
                base = (cfg["booking_hot_folder"] if itype == "booking_failed"
                        else cfg["report_hot_folder"])
                f = Path(base) / "failed" / iid
                # Guard against any path trickery in the supplied name.
                if f.name == iid and f.exists():
                    f.unlink(missing_ok=True)
                    f.with_suffix(f.suffix + ".reason.txt").unlink(missing_ok=True)
                    log.info("Owner cancelled failed file %s — deleted", iid)
        except Exception:
            log.exception("Could not apply cancellation %s:%s", itype, iid)


def start_health_reporter(cfg: dict) -> None:
    interval = max(15, int(cfg.get("health_interval_s", 60)))
    url = cfg["server_url"].rstrip("/") + "/agent/health"
    headers = {
        "Authorization": f"Bearer {cfg['api_key']}",
        "X-Agent-Id":    cfg["agent_id"],
        "Content-Type":  "application/json",
    }

    def _run():
        time.sleep(10)                       # let startup settle
        while True:
            try:
                snap = build_snapshot(cfg)
                r = requests.post(url, json=snap, headers=headers, timeout=10)
                if r.ok:
                    cancels = r.json().get("cancellations", [])
                    if cancels:
                        _apply_cancellations(cfg, cancels)
            except Exception as exc:
                log.debug("Health report skipped: %s", exc)
            time.sleep(interval)

    threading.Thread(target=_run, daemon=True, name="health-reporter").start()
    log.info("Health reporter started (every %ds → %s)", interval, url)
