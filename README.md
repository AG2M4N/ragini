<!-- ╔══════════════════════════════════════════════════════════════════════╗ -->
<!-- ║  RAGINI DIAGNOSTIC — Records & Reports System · Varanasi · internal   ║ -->
<!-- ╚══════════════════════════════════════════════════════════════════════╝ -->

<div align="center">

<img alt="Ragini Diagnostic" src="https://capsule-render.vercel.app/api?type=waving&color=0:0e0d0b,45:8a6428,100:e6a648&height=210&section=header&text=Ragini%20Diagnostic&fontColor=f3ecdb&fontSize=56&fontAlignY=40&desc=Records%20%26%20Reports%20System&descSize=20&descAlignY=63" />

**An encrypted, offline-first records + report-delivery system for a single diagnostic clinic.**
Paper slips and thermal receipts in → an encrypted vault, branded PDFs, and a one-tap
WhatsApp hand-off out — across a **web app**, a **mobile app**, and a fleet of **reception agents**.

<br/>

![Python](https://img.shields.io/badge/Python-3-e6a648?style=for-the-badge&logo=python&logoColor=0e0d0b&labelColor=0e0d0b)
![FastAPI](https://img.shields.io/badge/FastAPI-server-e6a648?style=for-the-badge&logo=fastapi&logoColor=0e0d0b&labelColor=0e0d0b)
![React](https://img.shields.io/badge/React_18-web-e6a648?style=for-the-badge&logo=react&logoColor=0e0d0b&labelColor=0e0d0b)
![Expo](https://img.shields.io/badge/Expo_51-mobile-e6a648?style=for-the-badge&logo=expo&logoColor=0e0d0b&labelColor=0e0d0b)
![TypeScript](https://img.shields.io/badge/TypeScript-shared-e6a648?style=for-the-badge&logo=typescript&logoColor=0e0d0b&labelColor=0e0d0b)

<img src="https://img.shields.io/badge/🔒_Fernet_encrypted-15140f?style=flat-square&labelColor=15140f" />
<img src="https://img.shields.io/badge/📴_offline--first-15140f?style=flat-square&labelColor=15140f" />
<img src="https://img.shields.io/badge/🧾_thermal_receipts-15140f?style=flat-square&labelColor=15140f" />
<img src="https://img.shields.io/badge/💬_WhatsApp_delivery-15140f?style=flat-square&labelColor=15140f" />
<img src="https://img.shields.io/badge/🌐_LAN_%2F_Tailscale-15140f?style=flat-square&labelColor=15140f" />
<img src="https://img.shields.io/badge/📍_Made_in_Varanasi-15140f?style=flat-square&labelColor=15140f" />

<br/>

<a href="SETUP.md"><b>⚙️&nbsp;&nbsp;Setup&nbsp;walkthrough</b></a> &nbsp;·&nbsp;
<a href="INSTALLERS.md"><b>📦&nbsp;&nbsp;Windows&nbsp;installers</b></a> &nbsp;·&nbsp;
<a href="README.details.md"><b>📖&nbsp;&nbsp;Full&nbsp;reference</b></a> &nbsp;·&nbsp;
<a href="DESIGN_HANDOFF.md"><b>🎨&nbsp;&nbsp;Design&nbsp;handoff</b></a> &nbsp;·&nbsp;
<a href="#-architecture"><b>🏛️&nbsp;&nbsp;Architecture</b></a>

</div>

---

## ✦ Why this exists

A busy diagnostic clinic ran on paper booking slips, a hand-fed thermal printer, and
WhatsApp screenshots. **Ragini** replaces that with one coherent system:

- 🧾 the moment a booking PDF lands, a **thermal receipt prints** and the patient record is captured;
- 🔐 every record lives in an **encrypted SQLite vault** behind JWT + role gates;
- 🖼️ every lab report is **auto-branded** with the clinic's logos and watermark;
- 💬 one tap **delivers the report over WhatsApp** — with an automatic dues warning;
- 📊 the owner watches **live revenue, dues aging and collection rate** from anywhere on the tailnet.

Nothing depends on the cloud. It runs on the clinic's own machines, over the LAN or a private Tailscale network.

---

## ✦ At a glance

<table>
<tr>
<td width="33%" valign="top">

### 🩺 For the patient
Hands over the booking slip → within **seconds** a thermal receipt prints and the record exists. When the lab report is ready, it arrives on WhatsApp — branded, watermarked, one message.

</td>
<td width="33%" valign="top">

### 👩‍💼 For the staff
Search by **name / patient ID / serial**. See payment + report status and contacts at a glance. Fix phone numbers, resolve *pending* and *mismatched* reports, send with one tap.

</td>
<td width="33%" valign="top">

### 👑 For the owner
Live **dashboard** — today's revenue, 30-day trend, dues aging, collection rate. Backups, audit log, user & API-key management, and a **recovery password** rescue flow.

</td>
</tr>
</table>

---

## ✦ Architecture

The **server is the vault**; everything else is a spoke that talks to it over HTTPS.

```mermaid
%%{init: {'theme':'base','themeVariables':{'background':'#0e0d0b','primaryColor':'#15140f','primaryTextColor':'#f3ecdb','primaryBorderColor':'#e6a648','lineColor':'#e6a648','secondaryColor':'#1c1a14','tertiaryColor':'#0e0d0b','fontFamily':'JetBrains Mono, monospace'}}}%%
flowchart TB
    subgraph VAULT["🔐  FastAPI server — the vault"]
        DB[("Encrypted SQLite<br/>Fernet + key derivation")]
        AUTH["JWT · bcrypt · single-session<br/>per-role gates"]
        BK["APScheduler<br/>daily backups"]
        AUD["Encrypted audit log"]
    end

    A1["🖥️ Reception agent ×N<br/>booking + report hot folders<br/>thermal render · offline queue"]
    WEB["🌐 Web app — React 18<br/>Dashboard · Records · Reports<br/>Users · Audit · Config"]
    MOB["📱 Mobile app — Expo / RN<br/>same screens + owner drawer"]
    MON["📈 Monitor<br/>health reporting"]
    WA["💬 WhatsApp<br/>report delivery"]

    A1 -- "POST records / reports<br/>(queued if offline)" --> VAULT
    WEB -- "HTTPS · LAN / Tailscale" --> VAULT
    MOB -- "HTTPS · LAN / Tailscale" --> VAULT
    VAULT -- "push bills / reports to print" --> A1
    VAULT -. "send report" .-> WA
    MON -. "poll health" .-> VAULT
```

### The booking round-trip

```mermaid
%%{init: {'theme':'base','themeVariables':{'background':'#0e0d0b','primaryColor':'#15140f','primaryTextColor':'#f3ecdb','primaryBorderColor':'#e6a648','lineColor':'#e6a648','actorBkg':'#1c1a14','actorTextColor':'#f3ecdb','actorBorder':'#e6a648','signalColor':'#e6a648','signalTextColor':'#f3ecdb','noteBkgColor':'#8a6428','noteTextColor':'#f3ecdb','fontFamily':'JetBrains Mono, monospace'}}}%%
sequenceDiagram
    participant L as LIS (existing)
    participant A as Reception agent
    participant P as Thermal printer
    participant S as Server (vault)
    participant U as Owner / Staff

    L->>A: booking PDF dropped in hot folder
    A->>A: parse text (PyMuPDF) · OCR fallback (Tesseract)
    A->>P: render + print 80 mm receipt
    A->>S: POST record  (offline queue + retry if down)
    S->>S: encrypt · store · audit-log
    Note over A,S: later — lab report lands
    L->>A: report PDF dropped in hot folder
    A->>S: upload report
    S->>S: brand with 6 clinic PNGs + watermark, match to record
    U->>S: one tap → WhatsApp (dues warning if owed)
```

---

## ✦ The five moving parts

| Component | Stack | What it does |
|---|---|---|
| 🔐 **`server/`** | FastAPI · Uvicorn · SQLite · `cryptography` · APScheduler · `python-jose` · `passlib`/bcrypt | The vault. **49 endpoints**, encrypted DB + audit log, JWT auth with single-session & per-role gates, daily backups with tier rotation, report branding overlay, and a desktop control window (`server_gui.py`). |
| 🖥️ **`agent/`** | Python · `watchdog` · PyMuPDF · `pytesseract` · `reportlab` · Tkinter | Runs on each reception PC. Watches the **booking** & **report** hot folders, parses slips (text + OCR), renders & prints the thermal receipt, pops a contact-details modal, and keeps a **45-day local cache + offline queue** with retry/back-off. Listens on `:9180` for server-pushed prints. |
| 🌐 **`web/`** | React 18 · Vite 5 · TypeScript 5 · Tailwind 3 · TanStack Query 5 · React Router 6 | Full staff + owner console. 11 screens: Dashboard, Records, RecordDetail, Reports, Backups, Audit, Users, Agents, AgentKeys, Config, Login. |
| 📱 **`mobile/`** | Expo ~51 · React Native 0.74 · React Navigation 6 · expo-secure-store / sharing / file-system | The same records, reports and dashboard in your pocket, with a hamburger drawer exposing owner-only tools. |
| 📈 **`monitor/`** | Python | Lightweight health poller / status reporter for the fleet. |
| 🧩 **`shared/`** | TypeScript workspace | The typed contract between web & mobile: `api/` (client + every endpoint), `types/` (interfaces mirroring the DB schema), `utils/` (`rupees()`, `relativeTime()`, `isoDate()`, …). |

---

## ✦ Feature matrix

| | Staff | Owner |
|---|:---:|:---:|
| Search records · edit phone / consent | ✅ | ✅ |
| Resolve *pending* / *mismatch* reports | ✅ | ✅ |
| Send report over WhatsApp (with dues warning) | ✅ | ✅ |
| Print / share bills & reports from the app | ✅ | ✅ |
| Live revenue · dues aging · collection-rate dashboard | — | ✅ |
| Backup now · restore from any snapshot | — | ✅ |
| Create / deactivate users · reset passwords | — | ✅ |
| Generate / revoke per-PC API keys | — | ✅ |
| Read the full encrypted audit log | — | ✅ |
| Set the account-recovery password | — | ✅ |

---

## ✦ Quick start (development)

> Full, ordered, copy-pasteable production walkthrough lives in **[SETUP.md](SETUP.md)**.
> Every screen, endpoint, config knob and troubleshooting note is in **[README.details.md](README.details.md)**.
> This is the fast dev loop.

```bash
# 1 — JS workspaces (web + mobile + shared)
npm install

# 2 — Python venv for the server + agent
python -m venv .venv && source .venv/bin/activate
pip install -r server/requirements.txt -r agent/requirements.txt

# 3 — booking OCR needs the Tesseract *binary* (not just the wrapper)
#     macOS: brew install tesseract · Linux: apt install tesseract-ocr
```

Then, in separate terminals:

```bash
# Terminal 1 — server (dev config)
python server/server.py           # → seeds a dev owner: owner / testpass123

# Terminal 2 — web
npm run dev:web                   # → http://localhost:5173

# Terminal 3 — mobile (optional)
npm run start:mobile              # → Expo

# Terminal 4 — agent (optional, for the end-to-end demo)
python agent/main.py
```

---

## ✦ Security

> 🔒 **Everything sensitive is encrypted at rest and gated at every hop.**

- **Fernet** record encryption with a derived key — the DB file is useless on its own.
- **JWT + bcrypt** auth, **one active session per account**, and **per-role** endpoint dependencies.
- **Encrypted audit log** — every action by every user *and* agent is recorded.
- **Per-PC API keys** you can mint and revoke; a **recovery password** for self-service login rescue.
- Transport is **HTTPS over the LAN or a private Tailscale tailnet** — nothing is exposed to the public internet.

See the deep dive and the "what you must keep safe" checklist in **[README.details.md](README.details.md)**.

---

## ✦ Roadmap / intentionally on hold

These were designed and deliberately deferred — the seams are already in place:

- ☁️ **Cloudflare R2 + Worker** patient-facing report links (`<patient_id>.pdf`, 30-day expiry) with a **QR code** on the thermal receipt. The `report_url` slot is pre-allocated.
- 💬 **WhatsApp Business API** — only the stub is wired; all pre-conditions (`report_ready`, `phone_number`, dues confirmation) are already enforced.
- 🗄️ **Yearly archive rollover** to keep the live DB small across multi-year deployments.
- 🐘 **PostgreSQL** dialect swap, isolated to `db.py`, if concurrent load ever outgrows SQLite.
- 💾 **Off-site backup rotation** (weekly + monthly tiers to USB / cloud).

---

<div align="center">

<img src="https://img.shields.io/badge/Internal_project-Ragini_Diagnostic_·_Varanasi-e6a648?style=flat-square&labelColor=0e0d0b" />

<sub>Not for external distribution. · Built warm, dark, and offline-first — <b>paper and ink, not tech-blue.</b></sub>

</div>
