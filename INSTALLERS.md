# Ragini Diagnostic — Windows installers

Four separate installers, one per component. All built on Windows with
Inno Setup 6+, PyInstaller for the Python ones, and require nothing special
beyond Node.js for the JS ones.

```
ragini/
  server/build/   →  ragini-server-setup.exe    Python • bundled • Windows service
  agent/build/    →  ragini-agent-setup.exe     Python • bundled • Windows service
  web/build/      →  ragini-web-setup.exe       Node-based launcher
  mobile/build/   →  ragini-mobile-setup.exe    Node-based Expo launcher
```

## Prerequisites on the Windows build PC

| Tool | Why | Where |
|---|---|---|
| **Python 3.10+** | Build `server` and `agent` exes via PyInstaller | python.org |
| **Node.js 18+** | Web + mobile launchers run npm/npx | nodejs.org |
| **Inno Setup 6+** | All four installers | jrsoftware.org/isdl.php |
| **NSSM (optional)** | Adds Windows-service option to server + agent | nssm.cc → unzip → drop `win64\nssm.exe` into each `build\` folder |

## Building each installer

Open a Command Prompt in each `build/` folder and run `build.bat`.

```cmd
cd ragini\server\build  && build.bat   →  dist\ragini-server-setup.exe
cd ragini\agent\build   && build.bat   →  dist\ragini-agent-setup.exe
cd ragini\web\build     && build.bat   →  dist\ragini-web-setup.exe
cd ragini\mobile\build  && build.bat   →  dist\ragini-mobile-setup.exe
```

Each `.exe` is self-contained; ship them by USB / network share / whatever.

## Per-component install behaviour

### Server

- Installs the program to `C:\Program Files\Ragini Diagnostic\`
- **Data location page:** you pick where the db, backups and report storage live
  (default `C:\ProgramData\Ragini Diagnostic\data`). Keep it off Program Files
  and off cloud-synced folders. Service logs go there too.
- Bundles the six report-branding PNGs in `assets\` (the overlay is applied
  server-side now; the agent no longer carries them)
- Opens TCP/8000 in Windows Firewall (optional task)
- Installs `RaginiServer` Windows service (NSSM, optional task)
- Bootstraps the first owner account via the bundled `init-user.bat`
- Same machine hosts the API at `http://<server-ip>:8000`

### Agent (reception PC)

- Installs the program to `C:\Program Files\Ragini Agent\`
- Pre-creates the hot folders (`C:\Ragini\Booking`, `C:\Ragini\Reports`)
- **Data location page:** you pick where this PC's working data lives — local
  DB, queues, print spool (default `C:\Ragini\data`; keep it local). The hot
  folders are separate and unaffected.
- **Startup choice (pick one):**
  - **Start at sign-in** (default, recommended) — runs in the reception user's
    session so the "Print this bill?" Yes/No dialog can appear on screen.
  - **Windows service** (advanced) — headless background process. A service runs
    in Windows **Session 0**, which is isolated from the desktop, so it **cannot
    show the print prompt**. Only use this for an unattended ingest-only PC.
  - Don't enable both: two agents would fight over the same hot folders.

Each reception PC needs:
- An **agent API key** from the server's web UI (Owner → Agent Keys → New)
  paste it into `C:\Program Files\Ragini Agent\config.json` → `api_key`
- The server URL in the same file → `server_url`
- Replacement PNGs in `assets\` if you want different branding

> **Remote printing from the apps:** the PC wired to the POS80 also runs a small
> print listener on **TCP/9180** so the server can push "Print" jobs from the web/
> mobile apps to it. Open that port in its firewall and set matching
> `print_listener_token` (agent) / `print_agent_token` (server) — full steps in
> [SETUP.md §4i](SETUP.md). Bills only; reports never go to the thermal printer.

### Web

- Installs to `C:\Program Files\Ragini Web\`
- Copies the React source (workspace `shared/` + `web/`) **without**
  `node_modules\`
- Start Menu shortcut "Start Ragini Web" runs `start-web.bat` which:
  - On first run: `npm install` (needs internet)
  - On every run: `npx vite --host`
- Vite proxies `/api/*` to `127.0.0.1:8000`, so install this on the
  same machine that runs the server
- Reachable from any device on the clinic Wi-Fi at
  `http://<server-ip>:3000/`

### Mobile

- Installs to `C:\Program Files\Ragini Mobile\`
- Same idea — copies React Native (Expo) source and runs
  `npx expo start --lan`
- Opens TCP/8081 in Windows Firewall for Metro (optional task)
- The QR code printed in the console points Expo Go at this PC; the JS
  app itself talks to whatever `mobile/app.json` →
  `expo.extra.apiBaseUrl` says. Set that to your server's URL once.

## Common operations after install

| Action | Command |
|---|---|
| Start the server service | `sc start RaginiServer` |
| Stop the server service | `sc stop RaginiServer` |
| Start the agent service | `sc start RaginiAgent` |
| View server logs | `Get-Content -Wait "<data folder>\service-stdout.log"` (data folder from setup, e.g. `C:\ProgramData\Ragini Diagnostic\data`) |
| View agent logs | `Get-Content -Wait "<data folder>\service-stdout.log"` (e.g. `C:\Ragini\data`) |
| Backup now (web UI) | log in as owner → Backups → Backup now |
| Create another user (web UI) | Users → + New user |
| Generate an agent key (web UI) | Agent Keys → + New |
| Replace overlay images | drop PNGs in `C:\Program Files\Ragini Diagnostic\assets\` → restart server |
| Set a desk report printer | set `report_printer_name` in that PC's agent `config.json` + add it to `report_print_agents` on the server |

## Stopping each component safely (the control windows)

Each installer creates a **control-window** launcher so you can start and —
importantly — **stop** a component cleanly, instead of yanking a console shut.

### Server — "Ragini Server"

The Start-menu / desktop **Ragini Server** shortcut opens a small window with
live logs and a **Stop & Exit** button (it runs `ragini-server.exe --gui`).
Clicking Stop (or the window's X) triggers uvicorn's **graceful shutdown**: the
backup scheduler and pending-report retry scheduler are stopped and any in-flight
request finishes before the process exits. Combined with SQLite's per-commit
durability, that means **no data is lost or left half-written**.

- A "Ragini Server (console)" shortcut is still there if you prefer raw console.
- Running as a **Windows service**? Use `sc stop RaginiServer` — NSSM sends a
  clean shutdown signal, same graceful path.

### Web / Mobile — "Ragini Web" / "Ragini Mobile"

These shortcuts open a control window that runs the dev server and has a
**Stop & Exit** button which terminates the **whole Node process tree** (no
orphaned `node.exe`). These are stateless front-ends with no database, so there
is nothing to lose — the button is about a tidy shutdown.

> The Web/Mobile control window is a tiny self-contained exe built best-effort
> by `build.bat` (needs Python + PyInstaller on the build PC). If those aren't
> present at build time, the installer simply falls back to the
> `start-web.bat` / `start-mobile.bat` console shortcut — everything still works.

## Update / upgrade

Build the new `.exe`, run it on the target PC. The installer's `AppId`
stays stable across versions, so the upgrade replaces files in-place and
preserves:

- Server: `config.json`, `data\ragini.db`, `data\ragini.salt`, the `assets\` overlays
- Agent: `config.json`, `data\local.db`, `data\local_queue\`
- Web: nothing meaningful (source code is replaced)
- Mobile: same

Be careful never to change `AppId` in the `.iss` files between versions —
that would make Windows treat it as a fresh, parallel install.

## Remote access via Tailscale (optional)

By default everything talks over the clinic LAN. To reach the system from
outside the clinic — or to stop worrying about the server's LAN IP changing —
put the server and your devices on a [Tailscale](https://tailscale.com) tailnet
(a private WireGuard mesh; nothing is exposed to the public internet).

1. Install Tailscale on the **server PC** and sign in. Enable **MagicDNS** in
   the admin console so the server gets a stable name like
   `ragini-server.tailxxxx.ts.net`.
2. Run `server\build\tailscale-setup.bat` **as Administrator** once. It sets the
   Tailscale service to auto-start and runs `tailscale up --unattended`, so the
   server rejoins the tailnet on every boot with nobody logged in. In the admin
   console, also choose **Disable key expiry** for the server.
3. Install Tailscale on each device that needs access (reception PCs, the
   owner's phone/laptop) and sign into the same account. On phones, enable
   **Always-on VPN** so it's connected without manual toggling.
4. Point the components at the server's MagicDNS name:
   - Agent `config.json` → `server_url` = `http://ragini-server.tailxxxx.ts.net:8000`
   - Mobile `apiBaseUrl` (or the EAS build profile, below) = same name, port 8000
   - Web: browse to `http://ragini-server.tailxxxx.ts.net:3000`

The server already binds `0.0.0.0`, so it listens on the Tailscale interface
automatically — no code change. `cors_origins` doesn't need editing for the
normal setup (web goes through the Vite `/api` proxy; mobile is native and not
subject to CORS).

> Never use Tailscale **Funnel** with this system — that exposes a service to
> the public internet. Keep it tailnet-private for patient data.

Tailscale routes over the **direct LAN connection** when a device is on-site and
over the internet when remote, so one stable name works in both places.

## Building the mobile APK (LAN vs Tailscale)

For day-to-day testing the mobile app runs in **Expo Go** via
`mobile\build\start-mobile.bat`. When you want a real installable **APK**, the
project is set up to build two flavours that differ only by which server they
talk to — selected at **build time**, not by hand-editing config:

| Flavour | Build command | App name | Server |
|---|---|---|---|
| LAN | `eas build -p android --profile lan` | Ragini Diagnostic (LAN) | fixed LAN IP |
| Tailscale | `eas build -p android --profile tailscale` | Ragini Diagnostic (Tailscale) | MagicDNS name |

The two flavours get different Android package ids, so both can be installed on
one phone side by side.

**Set the URLs first** in `mobile\eas.json` (one place, per profile):

```jsonc
"lan":       { "env": { "RAGINI_API_BASE_URL": "http://<fixed-lan-ip>:8000" } }
"tailscale": { "env": { "RAGINI_API_BASE_URL": "http://<magicdns-name>:8000" } }
```

Then:

```cmd
npm i -g eas-cli
cd mobile
eas login
eas init                                     REM links an Expo project (one time)
eas build -p android --profile lan           REM → LAN APK download link
eas build -p android --profile tailscale     REM → Tailscale APK download link
```

Add `--local` to build on your own machine instead of Expo's cloud (needs the
Android SDK + JDK installed). The Expo Go dev flow is unchanged —
`start-mobile.bat` still auto-follows the dev PC's IP.

How it works: `mobile\app.config.js` reads the `RAGINI_VARIANT` /
`RAGINI_API_BASE_URL` env vars set by the EAS profile and bakes the right
`apiBaseUrl` into that build. `app.json` holds only the static, shared config.
