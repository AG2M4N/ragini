#!/usr/bin/env bash
# Starts a disposable Ragini server with made-up data, for testing the native
# apps' API code. It runs a COPY of ../../server out of a temporary folder with
# its own fresh database, so the real server folder and its data are untouched.
#
#   native/testserver/start.sh [port]      (default 8765; Ctrl+C to stop)
#
# It writes what it created (base URL, test logins, record ids) to the file
# named by $RAGINI_TESTSERVER_INFO, default native/testserver/testserver.json.
# The Swift and Kotlin tests read that file.
#
# Needs the server's Python packages: pip install -r server/requirements.txt
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/../.." && pwd)"
port="${1:-8765}"
info="${RAGINI_TESTSERVER_INFO:-$here/testserver.json}"
python="${PYTHON:-python3}"

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cp "$repo"/server/*.py "$work"/
cp -R "$repo/server/assets" "$work/assets"

"$python" "$here/seed.py" "$work" "$port" "$info"

cd "$work"
RAGINI_ENV=test "$python" -m uvicorn server:app --host 127.0.0.1 --port "$port" --log-level info --no-use-colors
