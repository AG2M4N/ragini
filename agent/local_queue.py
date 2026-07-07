"""
local_queue.py — Background sender that drains outbound_queue to the server.

Watchers never POST directly. They enqueue, then this thread:

  - Polls the queue every `poll_interval` seconds
  - For each pending item, POSTs to the server with the agent's API key
  - HTTP 200 → mark sent, drop from active queue
  - Network error / 5xx → exponential backoff (30s → 60s → 2m → 5m max)
  - 4xx (other than 408/429) → mark sent and log (don't retry — server rejected it)

The 45-day local DB also gets pruned daily by this thread.
"""

import json
import logging
import threading
import time

import requests

import local_db as _ldb

log = logging.getLogger(__name__)


class LocalQueue:
    def __init__(
        self,
        db_path: str,
        agent_id: str,
        api_key: str,
        server_url: str,
        poll_interval: int = 5,
        backoff_initial: int = 30,
        backoff_max: int = 300,
        request_timeout: int = 10,
    ):
        self.db_path        = db_path
        self.agent_id       = agent_id
        self.api_key        = api_key
        self.server_url     = server_url.rstrip("/")
        self.poll_interval  = poll_interval
        self.backoff_initial = backoff_initial
        self.backoff_max    = backoff_max
        self.request_timeout = request_timeout

        self._stop_event = threading.Event()
        self._thread     = None
        self._last_prune = 0.0

    # ── lifecycle ─────────────────────────────────────────────────────────

    def start(self) -> None:
        if self._thread and self._thread.is_alive():
            return
        self._stop_event.clear()
        self._thread = threading.Thread(target=self._run, daemon=True)
        self._thread.start()
        log.info("Local queue sender started")

    def stop(self, timeout: float = 5.0) -> None:
        self._stop_event.set()
        if self._thread:
            self._thread.join(timeout=timeout)
        log.info("Local queue sender stopped")

    # ── public helpers used by watchers ───────────────────────────────────

    def enqueue(
        self,
        endpoint: str,
        processed_at: str,
        payload: dict,
        file_path: str = None,
    ) -> int:
        """Watchers call this instead of POSTing directly.

        If file_path is set, the sender will do a multipart upload
        (payload fields as form data, file as 'file').
        """
        qid = _ldb.enqueue(self.db_path, endpoint, processed_at, payload, file_path)
        log.debug("Enqueued #%d → %s%s", qid, endpoint,
                  f" (+file {file_path})" if file_path else "")
        return qid

    def ping_server(self) -> bool:
        """Returns True if /agent/ping responds 200."""
        try:
            r = requests.get(
                f"{self.server_url}/agent/ping",
                headers=self._headers(),
                timeout=self.request_timeout,
            )
            return r.ok
        except requests.RequestException:
            return False

    # ── internal ──────────────────────────────────────────────────────────

    def _headers(self, include_content_type: bool = True) -> dict:
        h = {
            "Authorization": f"Bearer {self.api_key}",
            "X-Agent-Id":    self.agent_id,
        }
        if include_content_type:
            h["Content-Type"] = "application/json"
        return h

    def _run(self) -> None:
        while not self._stop_event.is_set():
            try:
                self._drain_once()
                self._maybe_prune()
            except Exception:
                log.exception("Unexpected error in queue drain loop")
            self._stop_event.wait(self.poll_interval)

    def _drain_once(self) -> None:
        items = _ldb.fetch_pending(self.db_path, limit=20)
        if not items:
            return

        for item in items:
            if self._stop_event.is_set():
                return
            self._try_send(item)

    def _try_send(self, item: dict) -> None:
        url = f"{self.server_url}{item['endpoint']}"
        try:
            payload = json.loads(item["payload_json"])
        except json.JSONDecodeError as exc:
            log.error("Corrupt queue item #%d: %s — marking sent to skip", item["id"], exc)
            _ldb.mark_sent(self.db_path, item["id"])
            return

        file_path = item.get("file_path")
        try:
            if file_path:
                # multipart upload — payload fields become form data
                import os
                if not os.path.exists(file_path):
                    log.error("Queue #%d: file gone %s — marking sent", item["id"], file_path)
                    _ldb.mark_sent(self.db_path, item["id"])
                    return
                with open(file_path, "rb") as fh:
                    files = {"file": (os.path.basename(file_path), fh, "application/pdf")}
                    r = requests.post(
                        url,
                        data=payload,
                        files=files,
                        headers=self._headers(include_content_type=False),
                        timeout=max(self.request_timeout, 60),
                    )
            else:
                r = requests.post(
                    url,
                    json=payload,
                    headers=self._headers(),
                    timeout=self.request_timeout,
                )
        except requests.RequestException as exc:
            self._handle_failure(item, f"network: {exc}")
            return

        if r.ok:
            _ldb.mark_sent(self.db_path, item["id"])
            log.info("Sent queue #%d → %s (HTTP %d)", item["id"], item["endpoint"], r.status_code)
            # Delete the staged file once the server has accepted it
            if file_path:
                try:
                    import os
                    os.remove(file_path)
                except OSError:
                    pass
            return

        # 5xx and select 4xx → retry
        if r.status_code >= 500 or r.status_code in (408, 425, 429):
            self._handle_failure(item, f"HTTP {r.status_code}: {r.text[:200]}")
            return

        # Other 4xx → server rejected it permanently. Drop from active queue
        # but keep it in the table so we can audit what was rejected.
        log.error(
            "Server rejected queue #%d (HTTP %d): %s — marking sent to stop retry",
            item["id"], r.status_code, r.text[:300],
        )
        _ldb.mark_sent(self.db_path, item["id"])

    def _handle_failure(self, item: dict, error: str) -> None:
        attempts = item["attempts"] + 1
        backoff = min(self.backoff_initial * (2 ** (attempts - 1)), self.backoff_max)
        _ldb.mark_failed(self.db_path, item["id"], error, backoff)
        log.warning(
            "Queue #%d failed (attempt %d): %s — retry in %ds",
            item["id"], attempts, error, backoff,
        )

    def _maybe_prune(self) -> None:
        """Once a day: prune the 45-day cache + sent queue items > 7 days."""
        now = time.time()
        if now - self._last_prune < 86400:    # 24h
            return
        try:
            d1 = _ldb.prune_records_index(self.db_path, days=45)
            d2 = _ldb.prune_sent_queue(self.db_path, days=7)
            if d1 or d2:
                log.info("Prune: %d cache rows, %d sent queue rows", d1, d2)
        except Exception:
            log.exception("Prune failed")
        self._last_prune = now
