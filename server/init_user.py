"""
init_user.py — One-time bootstrap to create the first owner account.

Run this before logging into the system for the first time.
After this, all user management happens through the API.

Usage:
    python init_user.py                  # interactive prompts
    python init_user.py --test           # uses config.test.json
"""

import getpass
import json
import os
import sys
from pathlib import Path

# Match server.py's config selection logic
TEST_MODE = "--test" in sys.argv
if TEST_MODE:
    os.environ["RAGINI_ENV"] = "test"

CFG_PATH = Path("config.test.json" if TEST_MODE else "config.json")
if not CFG_PATH.exists():
    print(f"Config file not found: {CFG_PATH}")
    print("Start the server once first — it creates the config on first run.")
    sys.exit(1)

cfg = json.loads(CFG_PATH.read_text())

import auth as _auth
import db as _db

# Register the Fernet so audit details written from this bootstrap script
# also get encrypted (and any legacy plaintext rows get migrated).
_db.set_fernet(_db.get_fernet(cfg["db_password"], cfg["salt_path"]))
_db.init_db(cfg["db_path"])
_auth.init_auth(cfg.get("jwt_secret", "bootstrap"), cfg["db_path"])

# Check if any users already exist
existing = _db.list_users(cfg["db_path"])
if existing:
    print(f"\nUsers already exist:")
    for u in existing:
        print(f"  {u['id']:3}  {u['username']:20} {u['role']:8} "
              f"{'active' if u['active'] else 'inactive'}")
    print()
    if input("Create another user anyway? (y/N): ").strip().lower() != "y":
        sys.exit(0)

print("\n" + "=" * 60)
print("  Ragini Diagnostic — Bootstrap user creation")
print(f"  Mode  : {'TEST' if TEST_MODE else 'PRODUCTION'}")
print(f"  Config: {CFG_PATH}")
print("=" * 60 + "\n")

# Username
while True:
    username = input("Username: ").strip()
    if len(username) < 3:
        print("  Must be at least 3 characters.")
        continue
    if _db.get_user_by_username(cfg["db_path"], username):
        print("  That username is already taken.")
        continue
    break

# Full name
full_name = input("Full name (optional): ").strip() or None

# Role
while True:
    role = input("Role [owner/staff] (default owner): ").strip().lower() or "owner"
    if role in ("owner", "staff"):
        break
    print("  Must be 'owner' or 'staff'.")

# Password (hidden input, confirm)
while True:
    password = getpass.getpass("Password (min 8 chars): ")
    if len(password) < 8:
        print("  Must be at least 8 characters.")
        continue
    confirm = getpass.getpass("Confirm password: ")
    if password != confirm:
        print("  Passwords don't match.")
        continue
    break

user_id = _db.create_user(
    cfg["db_path"], username,
    _auth.hash_password(password), role, full_name,
)
_db.log_audit(
    cfg["db_path"], "system", "bootstrap", "bootstrap",
    "create_user", entity_type="user", entity_id=str(user_id),
    details=f"bootstrap created {username} ({role})",
)

print(f"\n  ✓ User created: id={user_id}  username={username}  role={role}")
print("\nYou can now log in via POST /auth/login or the GUI/app.\n")
