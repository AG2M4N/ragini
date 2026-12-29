#!/usr/bin/env python3
"""Drives the real app on an Android emulator: signs in to the disposable test
server (native/testserver) and walks the main screens, saving a screenshot of
each. Used by the "Native · smoke test" workflow.

After that it starts the app once more without any network, and checks that Home
is there at once with the last known figures and no patient's name, and that it
catches up by itself when the network is back.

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


def in_front():
    """Whether the app is what the user sees, rather than gone after a crash."""
    top = adb("shell", "dumpsys", "activity", "activities", check=False)
    return any(PACKAGE in line for line in top.splitlines()
               if "ResumedActivity" in line or "topResumedActivity" in line)


def save_logs():
    (shots_dir / "crash.txt").write_text(adb("logcat", "-b", "crash", "-d", check=False))
    (shots_dir / "logcat.txt").write_text(adb("logcat", "-d", "-t", "1500", check=False))


def shot(name, checked=True):
    if checked and not in_front():
        fail(f"the app was no longer open at \"{name}\"")
    global shot_number
    shot_number += 1
    path = shots_dir / f"{shot_number:02d}-{name}.png"
    path.write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    print(f"screenshot: {path.name}", flush=True)


def fail(message):
    save_logs()
    shot("FAILED", checked=False)
    crash = (shots_dir / "crash.txt").read_text().strip()
    if crash:
        print("Crash log:\n" + "\n".join(crash.splitlines()[:80]))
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

# The built-in Tailscale has to start and reach Tailscale's servers. This phone
# is not signed in there, so asking for that is as far as it can get.
for _ in range(2):
    adb("shell", "input", "swipe", "500", "700", "500", "1800", "400")
    time.sleep(1)
tap_text("Tailscale")
wait_for(lambda t: t == "Sign in with Tailscale", "Tailscale's request to sign in", timeout=90)
time.sleep(1)
shot("tailscale-sign-in")
tap_text("Automatic")
wait_for(lambda t: t.startswith("Connected"), "the direct connection", timeout=40)
time.sleep(2)
shot("automatic-again")


# ── Without a network ───────────────────────────────────────────────────────

# What the connection bar says while there is no way to the server.
BAR_TEXTS = {
    "Connecting to the clinic…",
    "Not connected",
    "This phone needs a Tailscale sign-in",
    "Waiting for approval in Tailscale",
}


def airplane_mode(on):
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if on else "disable")
    state = adb("shell", "cmd", "connectivity", "airplane-mode").strip()
    if state != ("enabled" if on else "disabled"):
        fail(f"airplane mode could not be switched {'on' if on else 'off'}: {state!r}")


def no_patients():
    """Fails when anything on screen names a patient of the test server."""
    names = {r["patient_name"] for r in info["records"]} | {"TESTPATIENT"}
    for text, _, _ in nodes():
        if any(name in text for name in names):
            fail(f"a patient's name is shown without a connection: {text!r}")


def swipe(y1, y2):
    adb("shell", "input", "swipe", "500", str(y1), "500", str(y2), "500")
    time.sleep(1)


airplane_mode(True)
try:
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/ragini.mobile.MainActivity")
    wait_for(lambda t: t == "Average per day", "the last known revenue", timeout=15)
    wait_for(lambda t: t.startswith("Numbers from "), "the time of the figures", timeout=10)
    wait_for(lambda t: t in BAR_TEXTS, "the connection bar", timeout=10)
    if not any(re.match(r"₹[\d,]*[1-9]", t) for t, _, _ in nodes()):
        fail("Home shows no amounts without a connection")
    no_patients()
    shot("offline-start")

    # Down to the end of the page and back: complete, but without any names.
    seen = set()
    for _ in range(5):
        seen |= {t.lower() for t, _, _ in nodes()}
        no_patients()
        swipe(1700, 600)
    for text in ("total records", "needs attention", "recent activity"):
        if text not in seen | {t.lower() for t, _, _ in nodes()}:
            fail(f'"{text}" is missing from Home without a connection')
    no_patients()
    shot("offline-lower")
    for _ in range(7):
        swipe(700, 1800)
finally:
    airplane_mode(False)

wait_for(lambda t: t == "Server online", "the figures of the server", timeout=60)
# It has to stay that way: what was still being tried without the network must
# not undo it when it gives up.
time.sleep(12)
shot("back-online")
texts = {t for t, _, _ in nodes()}
if "Server online" not in texts or texts & BAR_TEXTS:
    fail(f"the connection did not last: {sorted(texts & BAR_TEXTS)}")


# ── On film ─────────────────────────────────────────────────────────────────

def film():
    """The walk above runs with animations off. This records a short one with
    them on, to look at; it checks nothing, so it cannot fail the test."""
    for scale in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        adb("shell", "settings", "put", "global", scale, "1")
    # Both are looked up now: finding them later would wait for the animations.
    names = ("Home", "Records", "Reports", "Account")
    tabs = {t: c for t, _, c in nodes() if t in names}
    adb("shell", "am", "force-stop", PACKAGE)
    camera = subprocess.Popen(["adb", "shell", "screenrecord", "--time-limit", "40", "--size", "540x1200",
                               "/sdcard/motion.mp4"])
    time.sleep(2)
    adb("shell", "am", "start", "-n", f"{PACKAGE}/ragini.mobile.MainActivity")
    time.sleep(7)
    week = [c for t, _, c in nodes() if t == "Previous week"]
    if week:
        tap(week[0])
        time.sleep(2)
    tap(tabs["Records"])
    time.sleep(4)
    rows = [c for t, _, c in nodes() if "TESTPATIENT" in t]
    if rows:
        tap(rows[0])
        time.sleep(3)
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
    tap(tabs["Account"])
    time.sleep(2)
    tap(tabs["Home"])
    camera.wait(timeout=60)
    adb("pull", "/sdcard/motion.mp4", str(shots_dir / "motion.mp4"))


try:
    film()
except Exception as e:  # noqa: BLE001 — see above
    print(f"The film could not be made: {e!r}")

print("SMOKE TEST PASSED")
