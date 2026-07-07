"""
decrypt_records.py — standalone reader for an encrypted Ragini database.

Needs all THREE of: ragini.db, ragini.salt, and the db_password (the
`db_password` field from the server's config.json). The salt + db alone are
NOT enough — the password is required to derive the decryption key.

Depends only on `cryptography` (already in the server's build venv; otherwise
`pip install cryptography`). It NEVER writes back to the DB — read-only.

Examples:
    python decrypt_records.py                       # prints every record as JSON
    python decrypt_records.py --out records.json    # dump all records to a file
    python decrypt_records.py --history             # include old versions too
    python decrypt_records.py --db C:\\path\\ragini.db --salt C:\\path\\ragini.salt
"""

from __future__ import annotations

import argparse
import base64
import getpass
import json
import sqlite3
import sys
from pathlib import Path

from cryptography.fernet import Fernet, InvalidToken
from cryptography.hazmat.primitives.hashes import SHA256
from cryptography.hazmat.primitives.kdf.pbkdf2 import PBKDF2HMAC


def make_fernet(password: str, salt: bytes) -> Fernet:
    # Must match server/db.py derive_key exactly.
    kdf = PBKDF2HMAC(algorithm=SHA256(), length=32, salt=salt, iterations=480_000)
    return Fernet(base64.urlsafe_b64encode(kdf.derive(password.encode())))


def _decrypt_blob(fernet: Fernet, blob) -> dict:
    if isinstance(blob, str):
        blob = blob.encode()
    return json.loads(fernet.decrypt(blob))


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Decrypt a Ragini database.")
    ap.add_argument("--db", default="ragini.db")
    ap.add_argument("--salt", default="ragini.salt")
    ap.add_argument("--password", default=None,
                    help="db_password (omit to be prompted securely)")
    ap.add_argument("--out", default=None, help="write decrypted records to this JSON file")
    ap.add_argument("--history", action="store_true",
                    help="also decrypt record_history (previous versions)")
    args = ap.parse_args(argv)

    if not Path(args.db).exists():
        print(f"DB not found: {args.db}", file=sys.stderr); return 1
    if not Path(args.salt).exists():
        print(f"Salt not found: {args.salt}", file=sys.stderr); return 1

    salt = Path(args.salt).read_bytes()
    password = args.password or getpass.getpass("db_password: ")
    fernet = make_fernet(password, salt)

    con = sqlite3.connect(args.db)
    con.row_factory = sqlite3.Row

    # Verify the password on the first row before doing the whole table.
    first = con.execute("SELECT blob FROM records LIMIT 1").fetchone()
    if first is not None:
        try:
            _decrypt_blob(fernet, first["blob"])
        except InvalidToken:
            print("Wrong db_password (or wrong salt) — could not decrypt.",
                  file=sys.stderr)
            return 2

    records = [_decrypt_blob(fernet, r["blob"])
               for r in con.execute("SELECT blob FROM records ORDER BY id")]

    result: dict = {"records": records}
    if args.history:
        result["history"] = [_decrypt_blob(fernet, r["blob"])
                             for r in con.execute("SELECT blob FROM record_history ORDER BY id")]
    con.close()

    if args.out:
        Path(args.out).write_text(json.dumps(result, ensure_ascii=False, indent=2))
        print(f"Wrote {len(records)} record(s)"
              + (f" + {len(result['history'])} history rows" if args.history else "")
              + f" to {args.out}")
    else:
        for rec in records:
            print(json.dumps(rec, ensure_ascii=False))
        print(f"\n# {len(records)} record(s) decrypted.", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
