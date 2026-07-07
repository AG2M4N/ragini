# Ragini Diagnostic — Records & Reports System

End-to-end records and report-delivery system for a single diagnostic clinic.
Replaces a paper-and-thermal-receipt workflow with an encrypted database, a
WhatsApp report-delivery flow, and dedicated React (web) + React Native
(mobile) apps for staff and the owner.

> **Setting it up?** Follow [**SETUP.md**](SETUP.md) — the full, ordered,
> copy-pasteable walkthrough (build → server → web → agents → mobile → printer →
> Tailscale). This README covers *what* the system does and how it works;
> [INSTALLERS.md](INSTALLERS.md) covers building the Windows installers.

```
                        ┌──────────────────────────────┐
                        │       FastAPI server         │   ← The "vault"
                        │   • encrypted SQLite DB      │
                        │   • JWT auth + role gates    │
                        │   • daily backups            │
                        │   • report storage           │
                        │   • audit log (encrypted)    │
                        └──────────────┬───────────────┘
                                       │   HTTPS over LAN / Tailscale
              ┌────────────────────────┼────────────────────────────┐
              │                        │                            │
   3 × Reception agent PCs       Web app (React)              Mobile app (Expo)
   • Booking hot folder          • Owner & Staff              • Owner & Staff
   • Lab-report hot folder       • Records, Reports,          • Same screens
   • PDF→thermal renderer          Backups, Audit,              + hamburger
   • 6-image overlay branding      Users, Config                drawer for
   • Contact-details popup       • Hamburger menu owner-       owner-only
   • Offline queue + retry         only screens                tools
```

---

## Table of contents

1. [What it does](#what-it-does)
2. [Repository layout](#repository-layout)
3. [Quick start (development)](#quick-start-development)
4. [Production deployment](#production-deployment)
5. [Features in detail](#features-in-detail)
6. [Configuration](#configuration)
7. [Operations](#operations)
8. [Architecture deep-dive](#architecture-deep-dive)
9. [Security](#security)
10. [Troubleshooting](#troubleshooting)
11. [Roadmap / on-hold](#roadmap--on-hold)

---

## What it does

### For the patient
- Arrives at reception, hands over the booking slip
- Reception runs it through the existing LIS, which spits out a PDF
- Within seconds: a thermal receipt prints (80 mm by default, width configurable), and the patient's record is in the system
- When the lab generates the report later, it's auto-branded with the clinic's logos and watermark
- A single tap from owner/staff sends the report to the patient on WhatsApp (with a dues warning if applicable)

### For the staff
- Search any patient by name / patient ID / serial number
- See payment status, report status, contact details at a glance
- Edit phone numbers and WhatsApp consent flags on any record
- Resolve "pending" reports (no matching record yet) and "mismatch" reports (filename ≠ record) manually

### For the owner
- Live dashboard: today's revenue + 30-day trend, dues aging, collection rate, average bill, reports pending
- Backup the encrypted DB at any moment + restore from any snapshot
- Create / deactivate user accounts; promote staff to owner; reset passwords
- Generate one API key per reception PC, revoke compromised keys
- Read the full audit log (every action by every user and agent)
- Set up a **recovery password** so users can reset their own login if they forget

---

## Repository layout

```
ragini/
  README.md              ← this file (what it does / how it works)
  SETUP.md               ← full step-by-step setup walkthrough
  INSTALLERS.md          ← Windows-installer building & deployment
  DESIGN_HANDOFF.md      ← Visual handoff doc (for Claude Design / a designer)
  package.json           ← npm workspaces root (web + mobile + shared)

  server/                ← FastAPI backend (the vault)
    server.py            ← All HTTP endpoints + lifespan
    server_gui.py        ← Desktop control window (ragini-server.exe --gui)
    thermal_render.py    ← Renders the bill PDF for the apps' Print/Share (copy of the agent's)
    db.py                ← Encrypted SQLite layer + all queries
    auth.py              ← JWT + bcrypt + single-session + per-role deps
    backup.py            ← APScheduler daily backups + tier rotation
    init_user.py         ← CLI bootstrap for the first owner
    config.json          ← Production config
    config.test.json     ← Dev-mode config
    requirements.txt
    build/               ← PyInstaller spec, Inno Setup, tailscale-setup.bat

  agent/                 ← Reception PC agent (per machine)
    main.py              ← Entry: starts queue, watchers, Tk popup loop
    booking_watcher.py   ← Watches booking hot folder + failed/ auto-retry
    report_watcher.py    ← Watches report hot folder
    print_watcher.py     ← Watches print_queue/ → SumatraPDF → thermal printer
    print_server.py      ← :9180 listener — server pushes "Print" bills + reports here
    contact_popup.py     ← Tkinter modal on new booking (always-on-top)
    thermal_formatter.py ← A4 LIS slip → parsed data (PyMuPDF + OCR)
    thermal_render.py    ← Parsed data → thermal PDF (ROLL_MM/PRINT_MM knobs); shared with server
    fileutil.py          ← Collision-safe filename helper (preserves names)
    local_db.py          ← 45-day local SQLite cache + queue
    local_queue.py       ← Outbound POST queue with retry + back-off
    assets/              ← Drop the six clinic-branding PNGs here
    config.json          ← Production config
    requirements.txt
    build/               ← PyInstaller spec + Inno Setup installer

  shared/                ← Cross-platform TS package (workspace)
    src/api/             ← API client + every endpoint, typed
    src/types/           ← TypeScript interfaces matching DB schema
    src/utils/           ← rupees(), relativeTime(), isoDate(), …

  web/                   ← React + Vite + Tailwind app
    src/                 ← Pages, components, auth, hooks
    vite.config.ts       ← /api proxy + allowedHosts (Tailscale)
    build/               ← Inno Setup launcher + control-window exe

  mobile/                ← React Native + Expo app
    app.json             ← static Expo config
    app.config.js        ← dynamic config: picks apiBaseUrl per build
    eas.json             ← LAN vs Tailscale APK build profiles
    src/                 ← Screens, components, navigation
    build/               ← Inno Setup launcher + control-window exe
```

---

## Quick start (development)

You'll want three terminal windows. Everything runs on macOS / Linux / Windows.

### One-time

```bash
# Workspace JS deps (web + mobile + shared)
cd ragini && npm install

# Python venv for the server + agent
python -m venv .venv
.venv/bin/pip install -r ragini/server/requirements.txt
.venv/bin/pip install -r ragini/agent/requirements.txt

# The agent's booking OCR needs the Tesseract binary (not just the pip wrapper):
#   macOS:    brew install tesseract
#   Windows:  installer from https://github.com/UB-Mannheim/tesseract/wiki
#   Linux:    apt install tesseract-ocr
```

### Terminal 1 — Server

```bash
cd ragini/server
python server.py --test
```

First time it'll create `config.test.json` and bootstrap a `data/` folder. The bundled JWT secret is auto-generated on first boot and persisted.

Make the first owner account in a second shell:
```bash
cd ragini/server
python init_user.py --test
# admin / Owner / owner / testpass123 / testpass123
```

### Terminal 2 — Web

```bash
cd ragini/web
npm run dev
```

Opens at `http://localhost:3000`. Vite proxies `/api/*` to `127.0.0.1:8000`.

### Terminal 3 — Mobile (optional)

```bash
cd ragini/mobile
npm run start
```

Scan the QR with Expo Go on a phone on the same Wi-Fi. Before that, edit `mobile/app.json` → `expo.extra.apiBaseUrl` to your dev machine's LAN IP (`http://192.168.x.x:8000`).

### Terminal 4 — Agent (optional, for the end-to-end demo)

```bash
cd ragini/agent
python main.py --test --headless
```

`--headless` skips the Tkinter contact-details popup so you can drop PDFs into `agent/data/booking_hot_folder/` and watch the agent process them without interaction.

---

## Production deployment

Single owner + 1–3 reception PCs, all Windows. **Follow [SETUP.md](SETUP.md) for
the full ordered walkthrough** (it covers Tesseract, SumatraPDF, the POS80
printer, thermal tuning, Tailscale, and the first-run checklist).
[INSTALLERS.md](INSTALLERS.md) covers building the installers. The short version:

1. **Build four installers on any Windows machine** (one-time, by the deployer):
   ```cmd
   cd ragini\server\build  && build.bat   →  ragini-server-setup.exe
   cd ragini\agent\build   && build.bat   →  ragini-agent-setup.exe
   cd ragini\web\build     && build.bat   →  ragini-web-setup.exe
   cd ragini\mobile\build  && build.bat   →  ragini-mobile-setup.exe
   ```
2. **Server PC**: run `ragini-server-setup.exe`. Lets you install as a Windows service + opens TCP/8000 in the firewall.
3. **Server PC** (same machine): run `ragini-web-setup.exe`. Adds a Start Menu shortcut "Start Ragini Web" → runs the dev server on port 3000.
4. **Reception PCs (×3)**: run `ragini-agent-setup.exe`. Install as Windows service for auto-start. Generate an API key per machine from the web UI (Owner → Agent Keys → New) and paste it into `C:\Program Files\Ragini Agent\config.json`.
5. **Owner's phone**: install Expo Go. Run `ragini-mobile-setup.exe` on the server PC to host the Metro bundler. Scan QR.

Everyone on the clinic Wi-Fi:
- Web UI:  `http://<server-ip>:3000`
- Mobile:  Expo Go reads from `<server-ip>:8081`

Remote access for owner: set up **Tailscale** on the server PC and the owner's phone. Same app, same URL — works from anywhere.

---

## Features in detail

### The two hot folders

Every reception PC has **two completely separate** hot folders:

| Folder | Default path on Windows | Watched by | What lands here |
|---|---|---|---|
| **Booking** | `C:\Ragini\Booking\` | `booking_watcher.py` | A4 booking-slip PDFs from the LIS at check-in time |
| **Report**  | `C:\Ragini\Reports\` | `report_watcher.py`  | Lab-report PDFs once tests are done |

The defaults are top-level paths on `C:\` (not buried inside Program Files) so the LIS
and lab software can be configured to write to them directly. Override either path in
`config.json` if your software demands a specific location (network drive, UNC share, etc.).

Each watcher only looks at its own folder. Mixing them up wouldn't cause a silent
failure either — the file's contents and name pattern decide which workflow runs:

- **Booking slip**: anything containing a parseable `Patient Id` field
- **Report**: filename must be exactly `<patient_id>_<Name>_<age>Y_<Gender>.pdf`
  (three underscores between the four parts)

### Booking ingest

1. LIS exports an A4 booking-slip PDF to the agent's `booking_hot_folder/`
2. Agent waits for the file to be fully written, then:
   - Parses the slip with `thermal_formatter.py` (PyMuPDF + pytesseract OCR fallback for the charges column). Handles **multi-page** slips — the patient header repeats on each page, tests are concatenated, and the totals are read from the last page
   - Local DB check on `patient_id + date`: **new** record or **update**?
   - If new: renders the thermal receipt to `print_queue/`, shows the contact-details Tkinter popup
   - If update: skip the thermal render, just POST the new financial state
   - POSTs to server `/ingest/booking` with a `processed_at` ISO timestamp + the parsed data
3. Server upserts on `patient_id + date`, version-archives any prior row to `record_history`, and broadcasts the new state through the audit log
4. Web + mobile dashboards refresh within 30 s (auto-refetch)

**Failure handling.** Anything that can't be processed (OCR not installed, file
never finished writing, missing patient id, render error) is quarantined to
`booking_hot_folder/failed/` with a `.reason.txt`. A background worker
**re-feeds `failed/` through the pipeline every `failed_retry_seconds` (default
30)** until each succeeds — so a transient problem (e.g. Tesseract installed
later) self-heals with no manual step.

**Filenames are preserved.** The thermal render, the processed source, and the
printed archive all keep the **original booking filename** (no `_thermal` suffix
or timestamp prefix). If a name already exists in the destination, `_2`, `_3`, …
is appended rather than overwriting.

### Report ingest

1. Lab exports `<patient_id>_<Name>_<age>Y_<Gender>.pdf` to `report_hot_folder/`
2. Agent:
   - Validates the 4-part filename (exactly 3 underscores)
   - POSTs the **raw** PDF + metadata to `/ingest/report` (multipart)
3. Server matcher:
   - **MATCH** (patient_id + name + age + gender all align) → keeps the raw as `report_storage/<record_id>_raw.pdf`, stamps the 6-image branding overlay into `report_storage/<record_id>.pdf` (branded = view/share/send, raw = print), flips `report_ready = 1`, audit-logs
   - **PENDING** (patient_id not in DB yet) → moves PDF to `pending_reports/`, adds to retry queue (re-tries every 5 min for 24 h)
   - **MISMATCH** (patient_id matches but identity fields don't) → moves to `mismatch_reports/`, flags for manual review
4. Pending reports list and mismatch list are visible in the Reports page; staff can manually assign or discard either one

### Thermal receipt — width, fit & printing

The receipt layout is driven by constants at the top of
`agent/thermal_render.py` (the reportlab render half, shared with the server —
see [Print & share from the apps](#print--share-bills-and-reports-from-the-apps))
so it can be matched to any thermal printer without code changes:

| Constant | Default | Meaning |
|---|---|---|
| `ROLL_MM` | `80` | Paper width label (used in the standalone output filename) |
| `PRINT_MM` | `72` | **Printable** width — the receipt is sized to this so the right edge never clips. Lower it (70, 68…) if the right still clips |
| `LEFT_SHIFT_MM` | `4` | Nudge the whole receipt left (trims left margin, pads right) if the printer prints too far right |
| `MT` / `MB` | `5mm` / `2mm` | Top / bottom margins |
| `TAIL_MM` | `4` | Blank feed below the last line for the cutter |

Test a single slip standalone (writes `<name>_thermal_80mm.pdf` next to it):
```bash
python thermal_formatter.py path/to/booking-slip.pdf
```

Printing: `print_watcher.py` sends each render via
`SumatraPDF.exe -print-to <printer_name> -print-settings "fit" -silent <file>`.
Set `printer_name` (exact Windows name) and `sumatra_path` in `config.json`. Top/
bottom whitespace is mostly driven by the **printer driver** — set its media to
*Receipt / continuous* with cut-after-print (see [SETUP.md §4](SETUP.md)).

### Print & share bills and reports from the apps

Every record's detail page (web **and** mobile) can re-print and share both
documents, without going back to the reception PC:

| Document | Print | Share / View / Download |
|---|---|---|
| **Booking bill** (thermal receipt) | **Print on thermal printer** → prints on the clinic's POS80 (see routing below) | Server renders the 80 mm receipt PDF on demand → open / share-sheet / download |
| **Lab report** (A4 PDF) | **Print** → opens the PDF and triggers the print dialog (any normal printer) | The stored report PDF → open / share-sheet / download |

The thermal-printer button is **bill-only** — reports never go to the receipt
printer.

**How the thermal print is routed.** The POS80 is wired to exactly one reception
PC, but the apps talk to the central server. So:

```
app  ──POST /records/{id}/print──►  server
                                     │ renders the 80 mm bill PDF (thermal_render)
                                     │ POST PDF ──► printer-agent listener (:9180)
                                     ▼                       │ drops PDF into print_queue/
                              X-Print-Token auth             ▼
                                                      print_watcher → SumatraPDF → POS80
```

No printer logic is duplicated — the listener just hands the PDF to the same
`print_queue/` the automatic booking flow uses. Set **`print_agent_url`** on the
server to the printer PC (`http://<printer-pc-ip>:9180`) and a matching
**`print_agent_token`** / **`print_listener_token`** on both sides. Rendering is
done by `thermal_render.py`, a byte-identical copy shared by the agent and the
server, so a manual reprint looks exactly like the original slip.

Relevant modules: `server/thermal_render.py` (render), `agent/print_server.py`
(the `:9180` listener), `agent/print_watcher.py` (existing POS80 printing).

### Send via WhatsApp

1. Web/mobile shows a 44 px saffron **Send via WhatsApp** button on every record where `report_ready = 1 && report_sent = 0 && phone_number != null`
2. If the record has dues, a confirmation modal appears showing the balance and the patient's phone
3. Tapping confirm → `POST /records/{id}/send-report` with `confirm_with_dues=true`
4. Server marks `report_sent = 1`, records `report_sent_at` + `report_sent_by`, audit-logs (including `forced=true` if dues were bypassed)
5. The actual WhatsApp Business API call is currently stubbed (logs to stdout). Plug in your Meta Cloud API / Twilio call at the marked spot in `server.py`

### Contact details popup

When a *new* booking lands, the agent's Tkinter window pops up over everything else on the reception PC. Three fields:
- Phone number (E.164, e.g. `+91 9876543210`)
- WhatsApp consent (checkbox, default ON)
- Expected report time (free text, e.g. "5 PM today")

Skipping is allowed — the record still gets created; staff or owner can add the contact later from the app's record detail screen.

Updates skip the popup entirely (we already have the patient on file).

### Encrypted storage

- DB at rest: **Fernet** (AES-128-CBC + HMAC-SHA-256), key derived from `db_password` + `ragini.salt` via PBKDF2HMAC-SHA-256 with 480,000 iterations
- Per-record encryption: the full parsed JSON blob is encrypted; only the index fields (`patient_id`, `patient_name`, `date`, `serial_no`, `total_charged`, `balance`, plus the contact/report flags) are plaintext for fast querying
- Per-audit encryption: the free-text `details` column is encrypted with the same Fernet (so phone numbers in audit logs aren't readable from the raw SQLite file)
- API keys: stored as SHA-256 hashes (one-way)
- User passwords: bcrypt
- JWT signing: HS256 with an auto-generated 64-byte secret persisted in `config.json`

### Roles

| Role | Sees |
|---|---|
| **owner** | All pages, all endpoints, all owner-only screens (Users, Agent Keys, Audit, Backups, Config) |
| **staff** | Dashboard, Records, Reports queue — no admin endpoints (403 if attempted) |

The mobile app hides owner-only sections from staff entirely. Web shows a "Restricted" placeholder card.

### Single active session (one login per account)

Each account can be signed in on **one device at a time**. Every access token
embeds a per-user `session_id`; the server checks it on every request, so
sessions are revoked **immediately**, not after the token expires.

- Logging in where the account is **already signed in** returns `409` and the
  app shows a popup: *"Already signed in elsewhere — continue here?"*
- Confirming sends `force: true`; the server rotates the `session_id` and revokes
  the other device's refresh tokens. That device is signed out on its next
  request (within its ~30 s poll) and cannot refresh back in.

This prevents multiple simultaneous logins from one account. (After a server
upgrade that introduces this, everyone re-logs in once — old tokens are
invalidated.)

### Dashboard metrics (owner)

The owner dashboard computes everything server-side in `/stats`:

- **Today's revenue** + a **30-day revenue sparkline** (real daily series)
- **Outstanding dues** with a **by-age breakdown** (0–7d / 8–30d / 30+d) and a
  stacked bar
- **Collection rate** (received ÷ charged) and **average bill value**
- Report pipeline counts (ready / pending / mismatch / sent today)

Both web and mobile render the same figures; the mobile sparkline is drawn with
plain Views (no native chart dependency).

### UI niceties

- **Records date filter** is a native calendar picker that **defaults to today**
  (web + mobile). Clear it to see all dates.
- **Password fields** have a show/hide **eye toggle** on login, password change,
  recovery, and create-user (web + mobile).

### Recovery password (rescue)

A separate global "rescue" password set by any owner. Lives as a bcrypt hash in `system_settings`. Anyone who forgets their **login** password can hit `POST /auth/recover` with `{username, recovery_password, new_password}` and reset. Heavily audit-logged. If the recovery password is also lost, the CLI `init_user.py` is the backstop (create a fresh owner).

This recovers **login passwords only**. The `db_password` that encrypts records is a separate concern in `config.json` — losing that loses the records.

### Backups

- Daily automatic backup at the configured time (default 02:00)
- Each backup is a paired copy of `ragini.db` + `ragini.salt` (both required for decryption)
- Backups stored in `backup_folder/`, retention controlled by `backup_keep`
- Restore from any snapshot via the Backups UI; the server takes a "pre-restore safety snapshot" of the current DB before overwriting

### Audit log

Every action by every user and agent is appended:
- `login` / `login_failed` / `logout`
- `ingest_inserted` / `ingest_updated` / `ingest_stale`
- `contact_added` / `contact_updated`
- `report_pending` / `report_mismatch` / `report_matched` / `report_assigned_manual` / `report_discarded`
- `report_sent` (with `forced=true` if dues were bypassed)
- `create_user` / `update_user`
- `create_agent_key` / `revoke_agent_key`
- `change_password` / `set_recovery_password` / `password_recovered` / `recovery_failed`

`actor_type` is `user`, `agent`, or `system`; `details` is encrypted; `actor_id` + `actor_name` + `action` + `entity_type/id` + `ip_address` are plaintext (filterable).

---

## Configuration

### Server (`ragini/server/config.json`)

```jsonc
{
  "db_password":      "changeme123",
  "db_path":          "./data/ragini.db",
  "salt_path":        "./data/ragini.salt",
  "backup_folder":    "./data/backups",
  "report_storage":   "./data/report_storage",
  "pending_reports":  "./data/pending_reports",
  "mismatch_reports": "./data/mismatch_reports",
  "backup_time":      "02:00",
  "backup_keep":      30,
  "server_host":      "0.0.0.0",
  "server_port":      8000,
  "cors_origins":     ["http://localhost:3000"],
  "jwt_secret":       "",         // auto-generated on first boot

  // Thermal printer routing for the apps' "Print" button (bills only).
  "print_agent_url":   "http://192.168.0.151:9180",  // the printer PC's listener; blank = button disabled
  "print_agent_token": "choose-a-shared-secret"      // must equal the agent's print_listener_token
}
```

Edit + restart the server to apply. The web UI also exposes a read/write Config page (owner only) for the safe-to-change keys — including `print_agent_url` / `print_agent_token`, so you can point the thermal printer at a new reception PC without editing files.

### Agent (`ragini/agent/config.json`)

```jsonc
{
  "agent_id":            "agent-pc-1",
  "api_key":             "<paste-key-from-web-Owner→AgentKeys>",
  "server_url":          "http://192.168.0.150:8000",   // or Tailscale MagicDNS name

  "booking_hot_folder":  "C:/Ragini/Booking",           // LIS exports booking slips here
  "report_hot_folder":   "C:/Ragini/Reports",           // lab exports reports here
  "print_queue":         "./data/print_queue",
  "local_queue":         "./data/local_queue",
  "local_db":            "./data/local.db",
  "local_db_days":       45,

  "printer_name":        "POS80",                        // exact Windows printer name
  "printer_simulate":    false,                          // true = just archive, don't print
  "sumatra_path":        "C:\\Users\\Dr. Punit\\AppData\\Local\\SumatraPDF\\SumatraPDF.exe",

  "queue_poll_seconds":  5,
  "backoff_initial_s":   30,
  "backoff_max_s":       300,
  "failed_retry_seconds": 30,                            // retry failed slips every 30s (0 = off)

  // Remote-print listener — only the PC wired to the POS80 needs this on.
  // The server POSTs bills here when staff tap "Print" in the apps.
  "print_listener_enabled": true,
  "print_listener_host":    "0.0.0.0",
  "print_listener_port":    9180,                        // open this port in the PC's firewall
  "print_listener_token":   "choose-a-shared-secret",   // must equal the server's print_agent_token

  // Report (document/A4) printer on THIS PC, for un-branded report prints.
  // Leave blank if this PC has no report printer.
  "report_printer_name":    "HP LaserJet 1020",
  "report_print_queue":     "./data/report_print_queue"
}
```

> Report **branding** now happens on the server, not the agent — the six overlay
> PNGs + their `rects` live in `server/assets/` and the server config. The agent
> just forwards the raw report.

### Mobile

For Expo Go / dev, set the server URL in `mobile/app.json` → `expo.extra`:

```jsonc
"extra": {
  "apiBaseUrl":      "http://192.168.0.150:8000",   // server IP or Tailscale name
  "followMetroHost": false                           // true = auto-follow the dev PC's IP
}
```

For **real APK builds**, the URL is chosen at build time by `mobile/app.config.js`
from the EAS profile env (`mobile/eas.json`) — `--profile lan` vs
`--profile tailscale`. See [SETUP.md §5](SETUP.md) and
[INSTALLERS.md](INSTALLERS.md).

### Web

No config file — `web/vite.config.ts` proxies `/api/*` to `127.0.0.1:8000`, so
the Vite dev server must run on the same machine as the FastAPI server. It also
allows `*.ts.net` hosts so the UI works over a Tailscale MagicDNS name.

---

## Operations

### Control windows (safe start/stop)

Each installer adds a desktop/Start-menu launcher that opens a small **control
window** with live logs and a **Stop & Exit** button:

- **Ragini Server** — Stop & Exit triggers a graceful shutdown (backup +
  retry schedulers stopped, in-flight requests finished) so nothing is left
  half-written. A "(console)" shortcut and the Windows service are alternatives.
- **Ragini Web / Ragini Mobile** — Stop & Exit cleanly kills the whole Node
  process tree (no orphaned `node.exe`). These are stateless, so there's no data
  to lose.

### Server (Windows service)

```cmd
sc start RaginiServer            REM start
sc stop  RaginiServer             REM stop
sc query RaginiServer             REM status

REM tail logs (PowerShell)
Get-Content -Wait "C:\Program Files\Ragini Diagnostic\data\service-stdout.log"
```

### Agent (Windows service, per reception PC)

```cmd
sc start RaginiAgent
sc stop  RaginiAgent

Get-Content -Wait "C:\Program Files\Ragini Agent\data\service-stdout.log"
```

### Replace clinic branding

Drop new PNGs into the **server's** `C:\Program Files\Ragini Diagnostic\assets\` (filenames as listed in `assets\README.md`). New reports pick them up immediately — no restart needed.

To change *positions* / sizes, edit `_DEFAULT_RECTS` in the server's `overlay_script.py` (or add an `overlay.rects` block to the server config) and restart the server.

### Backup / restore

In the web UI as owner → **Backups**:
- "Backup now" runs `backup.do_backup()` synchronously
- Each row has a "Restore" button. Confirmation modal first; current DB is safety-snapshotted before overwrite

Manually from the server PC if the UI is unreachable:
```cmd
cd "C:\Program Files\Ragini Diagnostic"
.\ragini-server.exe                  REM start the server, login via web, do it from there
```

### Generate / revoke an agent key

Owner UI → **Agent Keys** → "+ New". Plaintext key is shown **once** with a Copy button. Paste it into the target reception PC's `config.json → api_key`, restart the agent service.

To revoke a stolen / decommissioned key: same page, click **Revoke** on the row. That `agent_id` can no longer POST.

### Manage users

Owner UI → **Users** → "+ New user" → choose role.
- Reset someone's password from the same edit dialog
- Deactivate via the "Active" toggle (we never delete users — audit trail)
- Anyone can change their own password from Account → "Change password"

### Forgot password

If the recovery password is set up (Config → Recovery password card), any user on the Login screen sees a **Forgot password?** link. Walks them through:
- Username
- Recovery password (which the owner gives them, or unlocks from a safe)
- New password + confirm

Server resets the password, kills all that user's existing tokens.

If even the recovery password is lost, run:
```cmd
"C:\Program Files\Ragini Diagnostic\ragini-server.exe" --run-init-user
```
to make a brand-new owner account.

---

## Architecture deep-dive

### Data flow on a normal booking

```
Reception runs LIS to print the slip (A4 PDF)
   │
   ▼
LIS exports the PDF to "C:\Hot Folder Booking\"        (set the path in the LIS)
   │
   ▼   (agent's booking_watcher polls this folder)
agent_pc_1
   │
   ├── wait for PDF size to stabilise (avoids reading a half-written file)
   ├── thermal_formatter.parse_slip(pdf)
   │     │
   │     └── PyMuPDF text extraction + pytesseract OCR fallback for charges column
   │
   ├── local_db check: existing (patient_id, date)?
   │     ├── NEW    → render thermal_formatter.render_thermal() → print_queue/
   │     │           print_watcher.py picks it up and pipes to the
   │     │           configured thermal printer (lp / SumatraPDF)
   │     │           Tkinter popup shows for contact details
   │     │
   │     └── UPDATE → skip thermal render (already printed)
   │
   ├── local_queue.enqueue(/ingest/booking, payload, processed_at)
   │
   └── background sender drains queue → POST to server
                                            │
                                            ▼
                                 server: db.upsert_record() with
                                 processed_at conflict resolution.
                                 Newer state wins; older versions
                                 land in record_history.
```

### Data flow on a lab report

```
Lab exports reports to "C:\Hot Folder Reports\"   (per reception PC)
filename:  2606030014_SURENDAR SINGH_86Y_Male.pdf
   │
   ▼  (agent's report_watcher)
   ├── parse filename → patient_id, name, age, gender
   ├── stage the RAW PDF in /data/report_staging/
   ├── enqueue multipart POST to /ingest/report
   │
   └── (server side, on receipt)
       ├── find_record_by_patient_id(patient_id)
       │     ├── MATCH (name/age/gender all check out)
       │     │     → keep raw at report_storage/<record_id>_raw.pdf
       │     │     → overlay_script.apply_overlay() — 6 PNG branding
       │     │     → branded at report_storage/<record_id>.pdf
       │     │     → records.report_ready = 1  (raw=print, branded=view/share/send)
       │     │     → audit-log report_matched
       │     │
       │     ├── PENDING (patient_id not in DB)
       │     │     → move to pending_reports/<patient_id>_<name>.pdf
       │     │     → row in pending_reports table
       │     │     → background scheduler retries every 5 min for 24 h
       │     │
       │     └── MISMATCH (patient_id in DB but identity fields don't match)
       │           → move to mismatch_reports/<patient_id>_<name>.pdf
       │           → flagged in the Reports queue UI for staff
```

### Mobile / web auth flow

```
Login screen
   │
   ▼
POST /auth/login {username, password, force?}
   ├── 409 "active_session" → popup "already signed in elsewhere?"
   │        → user confirms → retry with force:true
   │            → server rotates session_id, revokes the other device
   ▼
LoginResponse: { access_token (1 h, carries sid), refresh_token (30 d), user }
   │
   ▼
Web: stores in localStorage (auto-refresh on 401)
Mobile: stores in expo-secure-store (iOS Keychain / Android Keystore)
   │
   ▼
Every request: Authorization: Bearer <access_token>
   server checks token.sid == user.session_id  (else 401 session_superseded)
   │
   ▼ (on 401)
POST /auth/refresh {refresh_token}
   ├── 200 → new access_token (current sid), replay the original request
   └── 401 → auth store cleared, user kicked to Login
```

A login from a second device rotates `session_id`, so the first device's token
fails the `sid` check on its next request and it's signed out automatically.

### Conflict resolution on multi-agent ingest

Each agent's POST carries:
- `processed_at`: ISO timestamp at which the agent processed the PDF
- `agent_id`: identifies which reception PC

Server's `upsert_record()`:
1. Find existing row by `(patient_id, date)`
2. If none → INSERT
3. If exists → compare `processed_at` timestamps:
   - **incoming newer** → archive current row to `record_history`, UPDATE the live row
   - **incoming older** → archive the *incoming* (it's a late delivery from a delayed agent queue)
   - either way returns `("inserted" | "updated" | "stale", record_id)` so the audit log is exact

This keeps the database deterministic even if all three agents POST out-of-order due to network blips and queue drains.

---

## Security

| Layer | Mechanism |
|---|---|
| Records at rest | Fernet (AES-128-CBC + HMAC-SHA-256), key derived from `db_password` + 16-byte random salt via PBKDF2HMAC-SHA-256 (480k iterations) |
| Audit details at rest | Same Fernet — `details` column encrypted, indexable fields plaintext |
| Login passwords | bcrypt with default cost |
| API keys (agents) | SHA-256 hashed at rest; plaintext shown to owner exactly once at creation |
| Recovery password | bcrypt, in `system_settings.recovery_password_hash` |
| JWT signing | HS256 with a 64-byte secret auto-generated on first boot |
| Access tokens | 1-hour TTL, JWT (sub, username, role, **sid**, exp) |
| Refresh tokens | 30-day TTL, stored hashed in `refresh_tokens` table, revocable individually or per-user |
| Single session | One active login per account; access tokens carry a `session_id` checked every request, so a new login revokes the old device immediately |
| Role enforcement | FastAPI `Depends(_auth.require_owner)` / `require_staff_or_up` on every endpoint |
| Audit trail | Every actor + action recorded; admin actions, ingest events, report flow, send events all logged |
| Mobile token storage | Expo SecureStore (iOS Keychain, Android EncryptedSharedPreferences) |
| Network | Designed for clinic LAN + Tailscale; no public internet exposure required |

### What you must keep safe

- `db_password` (in `config.json`) — losing it = data unrecoverable
- `ragini.salt` (in `data/`) — losing it = same; backups always include this paired with `ragini.db`
- The **recovery password** — if both this and your owner login are forgotten, fall back to `init_user.py`

---

## Troubleshooting

### Server logs

Either run `ragini-server.exe` in a terminal (foreground) and watch stdout, or follow the service log:

```
C:\Program Files\Ragini Diagnostic\data\service-stdout.log
```

### Agent logs

```
C:\Program Files\Ragini Agent\data\service-stdout.log
```

Look for `Queue #N failed: ...` for retry messages, `Report mismatch for ...` for filename mismatches, `Ingest stale ...` for out-of-order delivery.

### Common issues

| Symptom | Cause | Fix |
|---|---|---|
| `{"detail":"Not Found"}` at server root | Hitting the bare URL | Normal — use `/docs` or the web UI |
| Login fails after testing the recovery flow | Password got changed | Use the password from your last recovery, or wipe `data/` and bootstrap fresh |
| Agent service won't start | Missing / wrong `api_key` | Check `C:\Program Files\Ragini Agent\config.json` and confirm the key is valid on the server's **Agent Keys** page |
| Booking slips pile up in `Booking\failed\` with "tesseract is not installed" | Tesseract OCR not installed / not on PATH | Install it (see SETUP.md §4a); the failed slips then auto-retry every 30 s. If the agent is a service, reboot so it inherits PATH |
| `marking failed: missing patient_id or date` | The slip's text layer is broken (corrupt/shifted embedded font) — common with "Bill" exports | Export the booking slip as a **normal text PDF** instead (e.g. re-print through *Microsoft Print to PDF*, or pick a different export template). The parser reads the PDF text directly, so a clean text layer fixes it |
| Right edge of the thermal receipt is cut off | Printer's printable area < page width | Lower `PRINT_MM` (and/or raise `LEFT_SHIFT_MM`) in `thermal_render.py`, reprint to check |
| App "Print" → *"No thermal printer is configured"* | `print_agent_url` unset on the server | Set it to `http://<printer-pc-ip>:9180` in server config / the Config page |
| App "Print" → *"Could not reach the printer agent"* | Printer PC off, wrong IP, or port 9180 blocked | Confirm the agent is running, the IP is right, and open inbound TCP 9180 in that PC's firewall (`netsh advfirewall firewall add rule name="Ragini Print" dir=in action=allow protocol=TCP localport=9180`) |
| App "Print" → *"token mismatch"* | `print_agent_token` ≠ `print_listener_token` | Make the two secrets identical and restart both |
| App "Print" succeeds but nothing prints | Reached the listener, but the POS80 itself is the problem | The bill is now in the agent's `print_queue/` — check `print_watcher` logs / `printer_name` / SumatraPDF, same as an auto-printed slip |
| Lots of top/bottom whitespace on the printout | Printer driver's paper length is fixed/long | Set the driver media to *Receipt / continuous* + cut-after-print; trim `TAIL_MM`/`MT`/`MB` |
| `SumatraPDF.exe not recognized` | Not on PATH | Set `sumatra_path` to the full path in `config.json` (or drop the portable exe in the agent folder) |
| Everyone logged out after a server upgrade | Single-session rollout invalidates old tokens | Expected, one-time — just sign in again |
| Agent freezes after a few bookings — the contact popup stops appearing and the watcher stalls until you **press Enter in the console** | Windows console **QuickEdit Mode**: a click in the window enters select mode and blocks the next stdout write, which stalls every thread via the logging lock | Fixed in the agent (it now disables QuickEdit on startup) — **rebuild/reinstall the agent**. As a stopgap on the running console: right-click its title bar → Properties → uncheck *QuickEdit Mode* |
| "Already signed in elsewhere" popup on login | Account has a live session on another device | Confirm **Continue here** to sign that device out |
| Reports stuck in Pending | Booking record never reached server (e.g. server was down) | Bring the server back up; the retry scheduler will match within 5 min |
| Reports stuck in Mismatch | Filename name/age/gender doesn't match what's in the DB | Open the Reports → Mismatch tab; click **Assign…** and search for the right record |
| `Invalid hook call` in mobile | Multiple React copies (workspace hoisting drift) | `rm -rf ragini/node_modules/expo/node_modules/react ragini/node_modules/react ragini/mobile/node_modules/scheduler` then `npm install` and restart Metro |
| Metro hangs on "Waiting for Watchman watch-project" | Project lives in a Nextcloud / Dropbox / iCloud-synced folder | Move the project to a non-synced path, or strip Watchman from PATH before launching (`PATH=<...without homebrew bin...> npx expo start`) |
| Server build (PyInstaller) succeeds but `.exe` immediately exits | `data/` dir missing → can't write salt file | Already fixed: `db._load_or_create_salt` and `db.init_db` now `mkdir(parents=True)` first |
| Server bundled `.exe` errors "Could not import module 'server'" | uvicorn reload + PyInstaller incompatible | Already fixed: reload is force-disabled when `sys.frozen`, app passed by object reference |

---

## Roadmap / on-hold

The following were designed but explicitly deferred:

- **Cloudflare R2 + Worker** for patient-facing report links (`<patient_id>.pdf` at a stable URL with a 30-day expiry served by a Worker). QR code on the thermal receipt would link to it. The records' `report_url` slot was pre-allocated for this. Implementing it is straightforward once you want the patient-facing flow.
- **WhatsApp Business API**: only the stub is wired. Replace the `WHATSAPP STUB →` log line in `server.py` `send_report()` with your Meta Cloud API call. All pre-conditions (`report_ready`, `phone_number`, dues confirmation) are already enforced.
- **Yearly archive rollover**: at year-end, copy `ragini.db` to `ragini_2026.db` (read-only) and start fresh. Keeps the live DB small and fast over multi-year deployments.
- **PostgreSQL migration**: if concurrent agent load grows past what SQLite can handle (rare at < 100 patients/day), the `db.py` layer is structured so a Postgres dialect swap is local to that file.
- **Off-site backup rotation**: weekly + monthly tiered backups copied to a USB or cloud bucket. Currently `backup.py` only keeps the last `backup_keep` daily snapshots.

---

## License / contact

Internal project for Ragini Diagnostic, Varanasi. Not for external distribution.
