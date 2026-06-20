# Ragini Diagnostic — Complete Setup Guide

Step-by-step, in order, to take this from source to a working clinic. Read
[README.md](README.md) for *what* the system does and [INSTALLERS.md](INSTALLERS.md)
for installer-building detail; this file is the *do-this-then-that* checklist.

There are **four components**, usually across these machines:

| Component | Where it runs | Talks to |
|---|---|---|
| **Server** (FastAPI + encrypted DB) | one always-on "server PC" | everything |
| **Web app** (React) | the **same** server PC | the server (localhost) |
| **Agent** (booking → thermal print, report branding) | each **reception PC** (×1–3) | the server over LAN |
| **Mobile app** (Expo / React Native) | owner's / staff phones | the server over LAN / Tailscale |

> Throughout, replace `192.168.0.150` with your server PC's actual LAN IP, and
> `Dr. Punit` with the real Windows username.

---

## 0. Prerequisites

**On the machine you build the installers on (any Windows PC):**

| Tool | For | Get it |
|---|---|---|
| Python 3.10+ | server + agent exes (PyInstaller) and the control-window exes | python.org — tick "Add to PATH" |
| Node.js 18+ | web + mobile launchers | nodejs.org |
| Inno Setup 6+ | all four installers | jrsoftware.org/isdl.php |
| PyInstaller | bundling | `pip install pyinstaller` |
| NSSM (optional) | run server/agent as a Windows service | nssm.cc → drop `win64\nssm.exe` into each `build\` folder |

**On each reception PC (for the agent), additionally:**

| Tool | For |
|---|---|
| **Tesseract OCR** | reads the charges column off the booking slip |
| **SumatraPDF** | sends the thermal receipt to the printer |
| **POS80 printer + driver** | the 80 mm thermal printer |

---

## 1. Build the four installers (one-time, on the build PC)

Extract the **whole** `ragini\` folder (must contain `package.json`, `shared\`,
`web\`, `mobile\`, `server\`, `agent\` at the top level). Then, in a Command
Prompt:

```cmd
cd ragini\server\build  && build.bat   REM → dist\ragini-server-setup.exe
cd ragini\agent\build   && build.bat   REM → dist\ragini-agent-setup.exe
cd ragini\web\build     && build.bat   REM → dist\ragini-web-setup.exe
cd ragini\mobile\build  && build.bat   REM → dist\ragini-mobile-setup.exe
```

Each produces a self-contained `.exe` in its `build\dist\` folder. Copy them to
the target machines by USB / network share.

> The web/mobile builds also try to build a small **control-window** exe
> (needs Python + PyInstaller). If those aren't present they're skipped and the
> installer falls back to a console launcher — everything still works.

---

## 2. Server PC

### 2a. Install

Run **`ragini-server-setup.exe`**. It installs the program to
`C:\Program Files\Ragini Diagnostic\`, then shows a **Data location** page where
you choose where the database, reports and backups are stored (default
`C:\ProgramData\Ragini Diagnostic\data`). **Keep this OFF Program Files and off
any cloud-synced folder (OneDrive/Nextcloud/Google Drive)** — writing the live
database into Program Files or a sync folder is what froze the server for ~6h on
2026-06-19. The installer also offers: open TCP/8000 in the firewall, and install
the `RaginiServer` Windows service (needs NSSM bundled). The data location is
saved to `data_dir.txt`; the server reads it on first run and writes the matching
paths into `config.json`.

### 2b. Set the database password

Edit `C:\Program Files\Ragini Diagnostic\config.json`:

```jsonc
{
  "db_password": "CHOOSE-A-STRONG-PASSWORD",   // ← this encrypts every record
  ...
}
```

> ⚠️ **Write this password down somewhere safe.** It (plus `data\ragini.salt`)
> is the only thing that can decrypt the records. Lose it = lose the data.

### 2c. Create the first owner account

```cmd
cd "C:\Program Files\Ragini Diagnostic"
init-user.bat
```

Pick a username, role **owner**, and a password (min 8 chars). This is your
login for the web/mobile apps.

### 2d. Give the server a fixed LAN IP (important)

So the agents and phones always find it, reserve its IP on the **router**:
router admin → DHCP / Address Reservation → bind the server PC's MAC to a fixed
IP (e.g. `192.168.0.150`). Otherwise the IP can change and clients break.

### 2e. Start it

- **As a service** (recommended): `sc start RaginiServer`
- **As a window**: Start Menu → **Ragini Server** — a control window with live
  logs and a **Stop & Exit** button that shuts down safely (backups flushed, no
  data loss). A "(console)" shortcut also exists.

### 2f. Verify

On the server PC, open `http://192.168.0.150:8000/healthz` → should show
`{"status":"ok"}`.

---

## 3. Web app (same server PC)

### 3a. Install

Run **`ragini-web-setup.exe`** on the **server PC** (it proxies `/api` to
`127.0.0.1:8000`, so it must be co-located with the server). Needs Node.js.

### 3b. Start

Start Menu → **Ragini Web**. First launch runs `npm install` (needs internet,
one time), then serves on port **3000**. The control window has a **Stop & Exit**
button.

### 3c. Use it

From any device on the clinic Wi-Fi: `http://192.168.0.150:3000` → log in with
the owner account from step 2c.

---

## 4. Reception agent PCs (×1–3)

Repeat for each reception machine.

### 4a. Install the prerequisites first

1. **Tesseract OCR** — download the 64-bit installer from
   [UB-Mannheim](https://github.com/UB-Mannheim/tesseract/wiki), install it
   (default `C:\Program Files\Tesseract-OCR\`). Verify in a **new** terminal:
   ```cmd
   tesseract --version
   ```
2. **SumatraPDF** — install from
   [sumatrapdfreader.org](https://www.sumatrapdfreader.org/download-free-pdf-viewer)
   (or grab the **portable** single exe). Note its path, e.g.
   `C:\Users\Dr. Punit\AppData\Local\SumatraPDF\SumatraPDF.exe`.
3. **POS80 thermal printer** — install its Windows driver so it appears in
   *Devices and Printers* with an exact name. Confirm the name:
   ```cmd
   wmic printer get name
   ```
   In the driver's **Printing Preferences**, set the paper/media to
   **Receipt / continuous** (not a fixed page length) and enable
   **cut after print** — this avoids huge top/bottom whitespace.

### 4b. Install the agent

Run **`ragini-agent-setup.exe`** → installs the program to
`C:\Program Files\Ragini Agent\`, pre-creates the hot folders
(`C:\Ragini\Booking`, `C:\Ragini\Reports`), and shows a **Data location** page
for this PC's working data — local queue, print spool, local DB (default
`C:\Ragini\data`; keep it local, not cloud-synced). The hot folders are
unaffected by the data-location choice.

On the **Startup** step, leave **"Start at sign-in"** ticked. The agent shows a
Yes/No "Print this bill?" dialog on the reception desktop, and that only works
when it runs in the signed-in user's session. The **Windows service** option is
headless — it runs in Session 0 (isolated from the desktop) and **cannot show
the print prompt**, so only use it for an unattended ingest-only PC. Never
enable both, or two agents will fight over the same hot folders.

### 4c. Generate an agent API key

In the **web UI** as owner → **Agent Keys → + New**, give it an id (e.g.
`agent-pc-1`). The key is shown **once** — copy it.

### 4d. Configure the agent

Edit `C:\Program Files\Ragini Agent\config.json`:

```jsonc
{
  "agent_id":           "agent-pc-1",
  "api_key":            "<paste-the-key-from-4c>",
  "server_url":         "http://192.168.0.150:8000",

  "booking_hot_folder": "C:/Ragini/Booking",      // where the LIS exports booking slips
  "report_hot_folder":  "C:/Ragini/Reports",      // where the lab exports reports
  "print_queue":        "./data/print_queue",
  "local_queue":        "./data/local_queue",
  "local_db":           "./data/local.db",

  "printer_name":       "POS80",                  // exact name from `wmic printer get name`
  "printer_simulate":   false,
  "sumatra_path":       "C:\\Users\\Dr. Punit\\AppData\\Local\\SumatraPDF\\SumatraPDF.exe",

  "failed_retry_seconds": 30,                     // auto-retry failed slips every 30s

  // Remote-print listener — turn ON only for the PC wired to the POS80 (see §4i).
  "print_listener_enabled": true,
  "print_listener_port":    9180,
  "print_listener_token":   "choose-a-shared-secret",

  "overlay": { ... }                              // report-branding PNGs (see §4f)
}
```

> With the recommended **Start at sign-in** startup, a per-user
> `...\AppData\Local\SumatraPDF\SumatraPDF.exe` path resolves fine. Only if you
> run the headless **service** (LocalSystem) is that per-user path invisible —
> then copy `SumatraPDF.exe` into the agent folder and set
> `"sumatra_path": "SumatraPDF.exe"`.

### 4e. Point the LIS + lab software at the hot folders

- Configure your **booking/LIS software** to export each A4 booking slip to
  `C:\Ragini\Booking\`.
- Configure your **lab report software** to export reports to `C:\Ragini\Reports\`,
  named `<patient_id>_<Name>_<age>Y_<Gender>.pdf` (exactly three underscores).

### 4f. Add clinic branding (server-side report overlay)

Report branding is applied on the **server**, which keeps two copies of every
report: a **raw** one (printed on your pre-printed letterhead, §4j) and a
**branded** one (viewed / shared / sent on WhatsApp).

Drop the six PNGs into the **server's** `assets\` folder — on an installed
server that's `C:\Program Files\Ragini Diagnostic\assets\` (or `server/assets/`
from source): `top_left.png`, `top_right.png`, `bottom_right.png`, `center.png`,
`bottom_left.png`, `right_margin.png`. Missing ones are skipped with a warning.

Positions/sizes live in `_DEFAULT_RECTS` at the top of the server's
`overlay_script.py`; point the images elsewhere with `overlay_assets_dir` in the
server config. **The agent no longer needs any overlay assets** — it forwards the
report untouched.

### 4g. Tune the thermal receipt to your printer

The thermal layout knobs live at the top of
`C:\Program Files\Ragini Agent\thermal_render.py`:

```python
ROLL_MM       = 80     # paper width label (used in the filename)
PRINT_MM      = 72     # printable width — lower if the receipt is too wide
LEFT_SHIFT_MM = 4      # nudge everything left if the right edge clips
MT            = 5.0*mm # top margin     (whitespace knobs)
MB            = 2.0*mm # bottom margin
TAIL_MM       = 4.0    # blank feed below the last line for the cutter
```

Test a single slip without the full pipeline:
```cmd
cd "C:\Program Files\Ragini Agent"
python thermal_formatter.py "C:\path\to\a-booking-slip.pdf"
REM writes <name>_thermal_80mm.pdf next to it — open/print to check the fit
```
Adjust `PRINT_MM` / `LEFT_SHIFT_MM` until the right edge prints fully, then
adjust `MT` / `TAIL_MM` for top/bottom whitespace. Restart the agent after edits.

### 4h. Start the agent

`sc start RaginiAgent`, or run it from its install folder. On a new booking it
pops a **contact-details window** (phone / WhatsApp / expected time) over
whatever's on screen — fill it in or skip. Failed slips land in
`...\Booking\failed\` and are **retried automatically every 30 s** until they
succeed (e.g. once Tesseract is fixed).

### 4i. Let staff print a bill from the apps (the print agent)

The POS80 is wired to **one** reception PC. To let staff tap **Print** on a bill
from the web/mobile apps and have it come out on that printer:

1. **On the printer PC's agent** (the one configured in §4d): make sure
   `print_listener_enabled` is `true`, pick a `print_listener_token`, and **open
   the port in Windows Firewall** (run as admin):
   ```cmd
   netsh advfirewall firewall add rule name="Ragini Print" dir=in action=allow protocol=TCP localport=9180
   ```
   On other reception PCs (no printer) set `"print_listener_enabled": false`.
   *(Over Tailscale you can skip the firewall rule — tailnet traffic is allowed.)*

2. **On the server** (`config.json` or the web **Config** page, owner only):
   ```jsonc
   "print_agent_url":   "http://<printer-pc-ip>:9180",   // LAN IP or Tailscale name
   "print_agent_token": "<same value as print_listener_token>"
   ```
   Restart the server (or just save on the Config page — these apply live).

3. **Test:** open any record in the web app → **Booking bill** card → **Print on
   thermal printer**. It should print on the POS80 within a second or two.
   *View / Share / Download* on the same card produce the bill PDF without
   printing. The thermal button is bills-only — reports print on a desk printer
   (un-branded) via §4j.

### 4j. Let staff print a report (un-branded, on a desk printer)

Reports print **without** the branding overlay so they land on your pre-printed
letterhead. Each reception PC can drive its own document/A4 printer; staff pick
which one from a dropdown in the apps (the choice is remembered).

1. **On each agent PC that has a report printer**, set its exact Windows printer
   name in `config.json`:
   ```jsonc
   "report_printer_name": "HP LaserJet 1020"
   ```
   Leave it blank on PCs without a report printer. Report jobs arrive on the same
   print listener as bills (§4i — port `9180` + `print_listener_token`), at
   `/print-report`, so the same firewall rule applies on each such PC.

2. **On the server** (`config.json` or the web **Config** page), list the agents:
   ```jsonc
   "report_print_agents": [
     { "label": "Front desk", "url": "http://192.168.0.151:9180", "token": "<print_listener_token>" },
     { "label": "Back desk",  "url": "http://192.168.0.152:9180", "token": "<print_listener_token>" }
   ]
   ```
   `label` is what staff see in the dropdown; each `token` must match that PC's
   `print_listener_token`. Restart the server (or save on the Config page).

3. **Test:** open a record with a ready report → **Report** card → pick a printer
   → **Print report**. The un-branded PDF prints on that desk's printer.
   *View / Share / Download* on the same card give the **branded** copy.

---

## 5. Mobile app

Two paths — pick one.

### Path A — quick (Expo Go, for testing / light use)

1. On the **server PC**, run **`ragini-mobile-setup.exe`** and launch
   **Ragini Mobile** (starts the Expo dev server). Needs Node.js.
2. On the phone, install **Expo Go**, ensure same Wi-Fi, scan the QR.
3. Set the server URL in `app.json → expo.extra.apiBaseUrl` to
   `http://192.168.0.150:8000` (or use the Tailscale name, §6). Restart Expo
   with `npx expo start -c --lan` after changing it.

### Path B — real APK (recommended for production)

The project builds two flavours that differ only by which server they hit,
selected at build time. Set the URLs once in `mobile\eas.json`:

```jsonc
"lan":       { "env": { "RAGINI_API_BASE_URL": "http://192.168.0.150:8000" } }
"tailscale": { "env": { "RAGINI_API_BASE_URL": "http://ragini-server.tailxxxx.ts.net:8000" } }
```

Then:
```cmd
npm i -g eas-cli
cd mobile
eas login
eas init
eas build -p android --profile lan         REM → "Ragini Diagnostic (LAN)" APK
eas build -p android --profile tailscale    REM → "Ragini Diagnostic (Tailscale)" APK
```
Each gives a download link; install the APK on the phone(s). The two flavours
have different package ids so they can coexist. Add `--local` to build on your
own machine (needs Android SDK + JDK).

---

## 6. Remote access via Tailscale (optional)

So the owner can use the app from home, and so the server IP never matters:

1. Install **Tailscale** on the server PC, sign in, enable **MagicDNS** in the
   admin console → server becomes `ragini-server.tailxxxx.ts.net`.
2. On the server PC, run `server\build\tailscale-setup.bat` **as Administrator**
   once — it makes Tailscale auto-start unattended on every boot. In the admin
   console, also **Disable key expiry** for the server.
3. Install Tailscale on each phone/PC that needs remote access, sign into the
   same account; on phones enable **Always-on VPN**.
4. Point clients at the MagicDNS name:
   - Agent `config.json → server_url` = `http://ragini-server.tailxxxx.ts.net:8000`
   - Mobile = the Tailscale EAS build (§5 Path B), or set `apiBaseUrl`
   - Web = browse to `http://ragini-server.tailxxxx.ts.net:3000`

> Keep it **tailnet-private** — never use Tailscale Funnel for patient data.

---

## 7. First-run checklist

- [ ] `http://<server-ip>:8000/healthz` returns `ok`
- [ ] Web app loads at `http://<server-ip>:3000` and you can log in as owner
- [ ] An agent key is generated and pasted into each reception PC's `config.json`
- [ ] `tesseract --version` works on each reception PC
- [ ] A test booking slip dropped in `C:\Ragini\Booking\` → thermal prints on POS80
      and the record appears on the web dashboard within ~30 s
- [ ] **Print** on a record's *Booking bill* card (web/mobile) prints on the POS80
      (requires §4i: `print_agent_url` + matching tokens + firewall port 9180)
- [ ] The contact-details popup appears on a new booking
- [ ] A test report dropped in `C:\Ragini\Reports\` → appears branded and matched
      (or in Pending/Mismatch) in the Reports page
- [ ] Backups folder gets a snapshot (Backups page → "Backup now")
- [ ] Logging in on a second device shows the **"already signed in elsewhere"**
      popup and signs the first device out when confirmed

---

## 8. Day-to-day operations

| Action | How |
|---|---|
| Start/stop server | `sc start/stop RaginiServer`, or the **Ragini Server** window's Stop & Exit |
| Start/stop an agent | `sc start/stop RaginiAgent` |
| View server logs | `Get-Content -Wait "C:\Program Files\Ragini Diagnostic\data\service-stdout.log"` |
| Backup now | Web UI (owner) → Backups → Backup now |
| Add a user | Web UI → Users → + New user |
| New agent key | Web UI → Agent Keys → + New → paste into that PC's config → restart agent |
| Replace branding | drop PNGs in `Ragini Agent\assets\` → next report uses them |
| Reprocess failed slips | install Tesseract / fix the issue → they auto-retry from `Booking\failed\` |
| Forgot password | Login → Forgot password (needs a recovery password set under Config) |

---

## 9. Upgrading

Rebuild the relevant `.exe`, run it on the target PC. Installers keep a stable
`AppId`, so upgrades replace files in place and preserve `config.json`, the
database, salt, local queues, and the `assets\` overlays. Never change `AppId`
in the `.iss` files between versions.

After a **server** upgrade that includes the single-session feature, everyone
re-logs in **once** (old tokens are invalidated) — that's expected.
