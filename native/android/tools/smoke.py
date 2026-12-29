#!/usr/bin/env python3
"""Drives the real app on an Android emulator: signs in to the disposable test
server (native/testserver) and walks the main screens, saving a screenshot of
each. Used by the "Native · smoke test" workflow.

It proves the app starts, talks to a server and draws its screens; it is not a
substitute for trying the app on a phone.

    smoke.py <screenshot-dir> <testserver.json>

Needs only adb on PATH. Elements are found through `uiautomator dump`, by the
text they show.
"""

import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "in.ragini.mobile"
shots_dir, info_path = Path(sys.argv[1]), Path(sys.argv[2])
shots_dir.mkdir(parents=True, exist_ok=True)
info = json.loads(info_path.read_text())
shot_number = 0


def adb(*args, check=True, binary=False):
    out = subprocess.run(["adb", *args], capture_output=True, check=check)
    return out.stdout if binary else out.stdout.decode(errors="replace")


def nodes():
    """Every element on screen, as (text, class, (x, y) of its centre)."""
    for _ in range(5):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
        xml = adb("shell", "cat", "/sdcard/ui.xml", check=False)
        if xml.strip().startswith("<?xml"):
            break
        time.sleep(1)  # the screen was still animating
    else:
        return []
    found = []
    for node in ET.fromstring(xml).iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        text = node.get("text") or node.get("content-desc") or ""
        found.append((text, node.get("class", ""), ((x1 + x2) // 2, (y1 + y2) // 2)))
    return found


def shot(name):
    global shot_number
    shot_number += 1
    path = shots_dir / f"{shot_number:02d}-{name}.png"
    path.write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    print(f"screenshot: {path.name}", flush=True)


def fail(message):
    shot("FAILED")
    print("On screen:", sorted({t for t, _, _ in nodes() if t})[:60])
    sys.exit(f"SMOKE TEST FAILED: {message}")


def wait_for(match, what, timeout=40):
    """Waits for an element whose text satisfies `match`; returns its centre."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        for text, _, centre in nodes():
            if match(text):
                return centre
        time.sleep(1)
    fail(f"{what} did not appear within {timeout}s")


def tap(point):
    adb("shell", "input", "tap", str(point[0]), str(point[1]))


def tap_text(text, timeout=40):
    tap(wait_for(lambda t: t == text, f'"{text}"', timeout))


def type_text(value):
    # `input text` goes through a shell: escape what the shell would eat.
    adb("shell", "input", "text", re.sub(r"([\\'\"`$ &|;<>()*?#~])", r"\\\1", value))


adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/ragini.mobile.MainActivity")
wait_for(lambda t: t == "Sign in", "the login screen", timeout=90)
shot("login")

def fill(field_index, value):
    """Types into the nth text field. The fields are looked up afresh each
    time, because the keyboard coming and going moves them."""
    fields = [c for _, cls, c in nodes() if cls.endswith("EditText")]
    if len(fields) <= field_index:
        fail(f"text field {field_index + 1} was not found")
    tap(fields[field_index])
    time.sleep(1)
    type_text(value)
    adb("shell", "input", "keyevent", "111")  # Escape: hide the keyboard
    time.sleep(1)


fill(0, info["owner"]["username"])
fill(1, info["owner"]["password"])
tap_text("Sign in")

# Another test run may hold this account's one session.
time.sleep(4)
if any(t == "Continue here" for t, _, _ in nodes()):
    tap_text("Continue here")

wait_for(lambda t: t == "Records", "the main screen after signing in", timeout=60)
wait_for(lambda t: t == "Server online", "the loaded dashboard", timeout=60)
time.sleep(2)  # let the charts draw
shot("home")
for part in ("home-charts", "home-lower"):
    adb("shell", "input", "swipe", "500", "1700", "500", "500", "500")
    time.sleep(1)
    shot(part)

tap_text("Records")
patient = wait_for(lambda t: "TESTPATIENT" in t, "today's seeded records")
shot("records")

tap(patient)
wait_for(lambda t: t.lower() == "total charged", "the record's financial summary")
shot("record-detail")
for part in ("record-detail-middle", "record-detail-lower"):
    adb("shell", "input", "swipe", "500", "1700", "500", "500", "500")
    time.sleep(1)
    shot(part)
adb("shell", "input", "keyevent", "4")  # Back

tap_text("Reports")
time.sleep(4)
shot("reports")

tap_text("Account")
time.sleep(4)
shot("account")
adb("shell", "input", "swipe", "500", "1600", "500", "500", "400")
time.sleep(1)
shot("account-lower")

print("SMOKE TEST PASSED")
