"""Seeds a disposable Ragini server for the native apps' API tests.

Run by start.sh inside a temporary copy of ../../server — never against the
real server folder. Creates a fresh encrypted database with two users and a
few made-up patients, and writes testserver.json describing what it created so
the Swift and Kotlin tests know how to log in and what to expect.

Everything here is fake: the passwords exist only in this throwaway database.
"""

import json
import sys
from datetime import datetime, timedelta
from pathlib import Path

work, port, info_path = Path(sys.argv[1]), int(sys.argv[2]), Path(sys.argv[3])

OWNER = {"username": "test-owner", "password": "owner-pass-1234", "full_name": "Test Owner"}
STAFF = {"username": "test-staff", "password": "staff-pass-1234", "full_name": "Test Staff"}

cfg = {
    "db_password": "test-db-password",
    "db_path": str(work / "data" / "ragini_test.db"),
    "salt_path": str(work / "data" / "ragini_test.salt"),
    "backup_folder": str(work / "data" / "backups"),
    "report_storage": str(work / "data" / "report_storage"),
    "pending_reports": str(work / "data" / "pending_reports"),
    "mismatch_reports": str(work / "data" / "mismatch_reports"),
    "backup_time": "02:00",
    "backup_keep": 3,
    "server_host": "127.0.0.1",
    "server_port": port,
    "cors_origins": [],
    "jwt_secret": "",
    "print_agent_url": "",
    "print_agent_token": "",
    "report_print_agents": [],
    "overlay_assets_dir": "./assets",
}
(work / "data").mkdir(parents=True, exist_ok=True)
(work / "config.test.json").write_text(json.dumps(cfg, indent=2))

sys.path.insert(0, str(work))
import auth as _auth  # noqa: E402
import db as _db      # noqa: E402

fernet = _db.get_fernet(cfg["db_password"], cfg["salt_path"])
_db.set_fernet(fernet)
_db.init_db(cfg["db_path"])

for user, role in ((OWNER, "owner"), (STAFF, "staff")):
    _db.create_user(cfg["db_path"], user["username"],
                    _auth.hash_password(user["password"]), role, user["full_name"])

today = datetime.now()


def booking(n, name, age, sex, tests, received, discount=0, days_ago=0):
    day = today - timedelta(days=days_ago)
    # Each test line carries its row number, as the booking-slip parser emits.
    tests = [dict(t, sr=str(i)) for i, t in enumerate(tests, 1)]
    charged = sum(t["charge"] for t in tests)
    balance = charged - discount - received
    return {
        "lab_name": "TEST DIAGNOSTIC",
        "address": ["1 Example Road", "Testville"],
        "operator": "seed",
        "patient_name": name,
        "patient_id": f"{day:%y%m%d}{n:04d}",
        "serial_no": str(n),
        "date": f"{day:%d/%m/%Y}",
        "time": "9:15:00 AM",
        "age": f"{age} Yrs.",
        "sex": sex,
        "ref_doctor": "Dr. Example",
        "tests": tests,
        "total_charged": charged,
        "discount": discount,
        "total_received": received,
        "balance": balance,
        "paid_status": "** PAID **" if balance <= 0 else f"DUE: Rs.{balance}",
        "table_total": charged,
    }


cbc = {"name": "CBC", "charge": 400, "sub_items": ["Haemoglobin", "TLC", "DLC"]}
lft = {"name": "LFT", "charge": 800, "sub_items": []}
tsh = {"name": "TSH", "charge": 350, "sub_items": []}

bookings = [
    booking(1, "ASHA TESTPATIENT", 34, "Female", [cbc], received=400),
    booking(2, "RAVI TESTPATIENT", 52, "Male", [cbc, lft], received=500),
    booking(3, "MEENA TESTPATIENT", 61, "Female", [lft, tsh], received=1000, discount=150),
    booking(1, "OLD TESTPATIENT", 45, "Male", [tsh], received=0, days_ago=12),
]
# A month of ordinary days behind them, so the dashboard's charts and the
# dues-by-age figures have something to show. Fixed seed: the same every run.
import random  # noqa: E402

rng = random.Random(42)
panels = [cbc, lft, tsh,
          {"name": "Lipid Profile", "charge": 700, "sub_items": []},
          {"name": "HbA1c", "charge": 550, "sub_items": []},
          {"name": "Vitamin D", "charge": 1400, "sub_items": []}]
history = []
for days_ago in range(1, 30):
    quiet = (today - timedelta(days=days_ago)).weekday() == 6      # Sundays
    for n in range(rng.randint(0, 1) if quiet else rng.randint(2, 5)):
        tests = rng.sample(panels, rng.randint(1, 3))
        charged = sum(t["charge"] for t in tests)
        roll = rng.random()
        received = 0 if roll < 0.08 else charged // 2 if roll < 0.2 else charged
        history.append(booking(101 + n, f"HISTORY PATIENT {days_ago:02d}-{n + 1}",
                               rng.randint(19, 82), rng.choice(["Male", "Female"]),
                               tests, received=received, days_ago=days_ago))
import sqlite3  # noqa: E402

for b in history:
    record_id, _ = _db.upsert_record(cfg["db_path"], fernet, b, agent_id="seed",
                                     processed_at=today.isoformat(timespec="seconds"))
    # The server ages dues from when a record was created, and everything here
    # is created this instant; backdate the row to its booking date.
    booked = datetime.strptime(b["date"], "%d/%m/%Y").strftime("%Y-%m-%d 10:00:00")
    with sqlite3.connect(cfg["db_path"]) as con:
        con.execute("UPDATE records SET created_at = ? WHERE id = ?", (booked, record_id))

# One long-standing due, so the 30+ days bucket is not empty.
record_id, _ = _db.upsert_record(
    cfg["db_path"], fernet,
    booking(201, "LONGDUE PATIENT", 58, "Male", [panels[5]], received=400, days_ago=3),
    agent_id="seed", processed_at=today.isoformat(timespec="seconds"))
with sqlite3.connect(cfg["db_path"]) as con:
    con.execute("UPDATE records SET created_at = ? WHERE id = ?",
                (f"{today - timedelta(days=45):%Y-%m-%d} 10:00:00", record_id))

ids = []
for b in bookings:
    record_id, _ = _db.upsert_record(cfg["db_path"], fernet, b, agent_id="seed",
                                     processed_at=today.isoformat(timespec="seconds"))
    ids.append(record_id)

# Contact details on one of today's patients, so the record page has some to show.
with sqlite3.connect(cfg["db_path"]) as con:
    con.execute(
        "UPDATE records SET phone_number = ?, whatsapp_flag = 1, expected_report_time = ? WHERE id = ?",
        ("+91 98765 00003", "5 PM today", ids[2]))

info_path.write_text(json.dumps({
    "baseUrl": f"http://127.0.0.1:{port}",
    "owner": OWNER,
    "staff": STAFF,
    "today": f"{today:%d/%m/%Y}",
    "records": [
        {"id": i, "patient_name": b["patient_name"], "patient_id": b["patient_id"],
         "date": b["date"], "total_charged": b["total_charged"],
         "discount": b["discount"], "balance": b["balance"]}
        for i, b in zip(ids, bookings)
    ],
}, indent=2))
print(f"seeded {len(ids) + len(history) + 1} records and 2 users -> {info_path}")
