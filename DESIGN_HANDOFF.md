# Ragini Diagnostic — Design Handoff

A complete UI snapshot for redesign in Claude Design (or any tool). Paste any
section into a new design conversation; each one is self-contained.

---

## 1. Product overview

**What it is**
An internal records + reports system for a single diagnostic clinic (Ragini
Diagnostic, Varanasi). Replaces a paper-and-thermal-receipt workflow.

**Who uses it**
- **Owner** — runs the lab. Wants live revenue, dues, report status,
  full admin control.
- **Staff / lab technicians** — front-desk and lab people. Process bookings,
  add contact details, send reports to patients via WhatsApp.

**Where it runs**
- **Web app** (React) — staff laptops + the owner's desktop. Browser only,
  served on the clinic LAN.
- **Mobile app** (React Native / Expo) — owner's phone + staff phones.
  Connects over Tailscale, so works from anywhere.

**Scale**
- ~3,000 patients/month
- ~100 patients/day during busy hours
- 1 server PC + 3 reception PCs running silent agents that pick up booking
  PDFs and lab report PDFs from hot folders

**Tone**
Professional medical software. Calm, dense-but-clear, dark-theme by default.
No marketing flourish, no playful copy. Indian rupee throughout. dd/mm/yyyy
dates. Hindi-readable patient names (often have honorifics like "Mr.", "Mst.").

---

## 2. Current visual system (rough — replace freely)

### Colour palette (dark theme)
| Token | Hex | Use |
|---|---|---|
| `bg` | `#0b1020` | Page background |
| `card` | `#141a30` | Card surface |
| `cardalt` | `#1c2340` | Inputs, table headers, raised surfaces |
| `border` | `rgba(255,255,255,0.06)` | Hairline dividers |
| `text` | `#ffffff` | Primary text |
| `dim` | `#94a3b8` | Secondary text, labels |
| `accent` | `#3b82f6` | Primary actions, links, active nav |
| `success` | `#10b981` | Paid, report ready, positive |
| `danger` | `#ef4444` | Dues, errors, destructive |
| `warning` | `#f59e0b` | Discount, attention needed |
| `info` | `#3b82f6` | Sent, WhatsApp, neutral-positive |

### Type
- System sans-serif (currently Inter on web). 24/18/14/12 px scale.
- Monospace for IDs (patient_id, agent_id, IPs). Currently Menlo / system mono.
- Numbers should use tabular-nums.

### Spacing
4 / 8 / 12 / 16 / 24 / 32. Generous on cards, tight inside tables.

### Existing components
- **Card** — rounded 10–14px corners, `card` bg, 16–20px padding
- **Badge** — small pill in 5 tones (neutral / success / danger / warning / info)
- **Button** — primary (accent fill), ghost (cardalt fill)
- **Input / Select / Switch** — dark, 1px border, focus ring in `accent`
- **Modal** — backdrop 60% black, centered card, tap outside to close
- **Table** — dense, `cardalt` header, hairline row separators, row hover

### What the team feels is weak (designer can ignore or address)
- Everything is the same flat dark — needs hierarchy for "look here first"
- Status badges feel cramped when multiple stack
- Filter bars take up too much vertical space on records / reports
- Mobile dashboard stat tiles look like a grid wall, not an at-a-glance summary
- No personality / no clinic identity (no logo, no warm accent)

---

## 3. Information architecture

### Web app (browser, clinic LAN)
```
/login                Public login
/                     Dashboard (auth required)
/records              All records list
/records/:id          Record detail
/reports              Pending + Mismatch report queue
/users                User management            (owner)
/agent-keys           Reception PC keys          (owner)
/audit                Audit log                  (owner)
/backups              Backup + restore           (owner)
/config               Server config + recovery   (owner)
```

A left sidebar with the user's name + role on top, primary nav (Dashboard,
Records, Reports), an "Owner" subsection (5 items above), Sign out at the
bottom.

### Mobile app (phone, via Tailscale)
```
Bottom tabs
  Home        Dashboard
  Records     List + tap to detail
  Reports     Pending / Mismatch tabs
  Account     Profile, backup, password, sign out

Modal-pushed from Records / Dashboard
  RecordDetail
```

Owner-only admin (Users / Agent Keys / Audit / Backups / Config) is currently
web-only. Could be added under Account in mobile if needed.

---

## 4. Every screen — what it does, what data, what actions

For each screen below, design needs to cover:
- Loading state
- Empty state
- Error state
- Success state (where applicable)
- Mobile and web variants where they diverge

### 4.1 Login

**Goal** Log in with username + password. Show a "Forgot password?" link if a
rescue password is configured server-side.

**Data**
- Username (text)
- Password (text, masked)
- Server URL (mobile only, shown read-only at bottom, e.g. `http://192.168.29.206:8000`)

**Actions**
- Sign in
- Forgot password? → opens recovery modal:
  - Username
  - Recovery password (from a safe / password manager)
  - New password + confirm

**Errors**
- "Incorrect username or password" — uniform message, no enumeration
- Network failure — "Cannot reach server"

**Notes**
- Always autofocus username on web, password on phone after username
- Show "Sign in" button busy state
- Footer text: "Internal system · clinic LAN only"

---

### 4.2 Dashboard (Home)

**Goal** "What's happening right now?" — at-a-glance for the owner; useful
launching pad for staff.

**Data (auto-refreshes every 30s)**
- Today's records (count)
- Today's revenue (Rs.)
- Reports sent today (count)
- Outstanding dues (Rs. + count of records)
- Total records all-time (count)
- Total revenue all-time (Rs.)
- Reports ready to send (count) — needs attention
- Reports needing review (count) — pending + mismatch

**Action items list** (clickable, each routes to filtered list)
- Reports ready to send via WhatsApp
- Pending reports (no matching record yet)
- Mismatch reports (need manual review)
- Records with outstanding dues

**Recent activity** (latest 10 records)
- Patient name, patient ID, date, Sl#, time ago
- Amount + due if applicable
- Report status badge (Pending / Ready / Sent)

**States**
- All-zero state: clinic just opened, dashboard says "Quiet morning".
  Currently shows literal zeros — could be friendlier.
- Stale: if the 30s polling fails, indicate "Offline · last updated 3 min ago"

**Design suggestions**
- Hero number for "Today" — make it big and obvious
- Sparkline for today vs same day last week
- Action items could be cards, not just rows, so they look more like CTAs
- Show owner-only financial info conditional on role

---

### 4.3 Records — list

**Goal** Find any patient record. Make filtering fast.

**Filters**
- Search box (matches patient name / patient ID / serial number)
- Date (dd/mm/yyyy) — exact match
- Payment: All / Paid / Has dues
- Report: All / Pending / Ready / Sent
- Clear filters button

**Table columns**
- Patient (name + phone underneath if known)
- Patient ID (mono)
- Date + Sl#
- Charged (right-aligned, tabular)
- Balance (red if > 0, em-dash if 0)
- Status badges: Paid/Due, Report Pending/Ready/Sent, WhatsApp if opted in
- Updated (relative: "5m ago")

**Pagination** 25 per page, prev/next at bottom

**Interactions**
- Row click → record detail
- Header shows total count
- Debounced search (300ms)

**Mobile differences**
- FlatList with infinite scroll instead of pagination
- Chips instead of dropdowns for filters
- One row = one card, two-line layout: name + amount stacked

**States**
- Empty (no matches): "No records match these filters."
- Loading: skeleton rows or spinner
- Background refresh: small "refreshing…" hint

---

### 4.4 Records — detail

**Goal** All info about one patient visit. Edit contact details. Send report.
View history.

**Layout (web)** Two-column on desktop, stacked on mobile.

**Left column (main info)**
- Header: patient name (large) + patient ID + date + Sl# + status badges (Paid/Due, Report status, WhatsApp)
- Patient card: name, ID, age/sex, ref doctor, date+time
- Tests card: list of tests with charges + nested sub-items per test
- Financial summary: Charged → Discount → Payable → Received → Balance

**Right column (actions + meta)**
- Contact card (editable):
  - View mode: phone, WhatsApp (Yes/No), expected report time
  - Edit mode: form with phone, time, WhatsApp toggle, Save / Cancel
- Report card:
  - If report not yet uploaded: empty message
  - If ready: status badge, uploaded time, Download button, **Send via WhatsApp** button (primary)
  - If sent: "Sent" badge + sent timestamp
- Version history: timeline of past states (balance, paid status)

**Send via WhatsApp flow**
- Tap Send → if no phone: button is disabled with helper text
- If has dues: modal opens — "⚠ Patient has outstanding dues of Rs.380.
  The report will be sent via WhatsApp to +91 9876543210. Send anyway?"
  → Cancel / Send anyway
- If clean: send immediately, button shows "Sending…", then "Sent" state

**Mobile**
- Single column, cards stacked
- Bottom-anchored Send button when scrolled to report card

---

### 4.5 Reports — pending + mismatch

**Goal** Reports that arrived but couldn't auto-match a record. Staff resolves them.

**Tabs (top)**
- **Pending** — patient ID not yet in DB. Will retry every 5 min for 24h.
- **Mismatch** — patient ID matched a record, but name / age / gender didn't verify.

**Top-right**
- Retry pending now button (forces a retry sweep)

**Each row**
- Patient name from filename
- Patient ID (mono)
- Age + Gender
- First received (time ago), last attempt (time ago), attempts count
- Actions: **Assign…** (opens search modal to pick correct record) / **Discard** (confirm modal)

**Assign modal**
- Header: shows filename metadata being assigned
- Search box (debounced) → searches records by name/ID/serial
- Each result row: patient name + ID + date + Sl# + **Assign** button
- Tap Assign → confirms, closes modal, list refreshes

**Empty states**
- Pending: "No pending reports — every incoming report has matched a record."
- Mismatch: "No mismatched reports."

**Mobile**
- Same tabs at top
- Cards instead of table rows
- Two action buttons per card

---

### 4.6 Account / Profile (mobile)

**Goal** Profile + sign out + a few owner shortcuts.

**Cards**
- Signed in as: name, @username, role badge, last login timestamp
- Server: connection URL + helpful note
- Owner actions (owner only): "Backup database now" button
- Security: Change password / Sign out
- Footer: version

**Change password flow**
- Modal: current password / new password / confirm
- Server revokes all existing tokens, app signs the user out

---

### 4.7 Users (web, owner only)

**Goal** Add staff, edit roles, deactivate ex-staff. Never delete (audit trail).

**Table**
- Username
- Full name
- Role badge
- Status badge (Active / Inactive)
- Last login
- Edit button per row

**New user modal**
- Username (3+ chars)
- Full name
- Password (8+ chars)
- Role: Staff / Owner

**Edit user modal**
- Full name
- Role
- Active toggle
- Reset password (optional)

---

### 4.8 Agent keys (web, owner only)

**Goal** Issue/revoke API keys for each reception PC running the agent.

**Header note** Explains that the plaintext key is shown only once at create
time and needs to go straight into the agent's config.

**Table**
- Agent ID (mono, e.g. `agent-pc-1`)
- Description (free text)
- Status: Online (green dot) / Offline (gray) / Revoked (red)
  — based on last heartbeat (<5 min = online)
- Last seen (relative time)
- IP (mono)
- Revoke button per row

**Generate key flow**
- Agent ID + Description
- On success, **show the plaintext key once** in a copy-able code block with
  a big "⚠ Only shown once — save it now" warning
- Big primary button: "I've saved it"

---

### 4.9 Audit log (web, owner only)

**Goal** Forensic log — every action by users and agents.

**Filters**
- Actor (username or agent ID)
- Entity type: record / report / user / agent
- Entity ID
- Clear button

**Table**
- When (timestamp mono)
- Actor (name + actor_type below)
- Action (badge, color depends on action category — login=success, login_failed=danger, etc.)
- Entity (e.g. `record/42`)
- Details (encrypted at rest, decrypted here for owner)
- IP

**Pagination** 50 per page, prev / next

---

### 4.10 Backups (web, owner only)

**Goal** Take backups, restore from any snapshot.

**Top**
- "Backup now" button (primary)

**Table**
- When (label like "04/06/2026 02:00:00")
- Size (KB, right-aligned)
- Salt badge: ✓ pair / ⚠ no salt — the salt file is needed to decrypt the DB
- Restore button per row

**Restore confirm** — big warning that current DB is saved as a pre-restore
safety snapshot first, and records added after the chosen backup point
become inactive (still on disk in `backups/`, just not in the live DB).

---

### 4.11 Config (web, owner only)

**Goal** Edit live server config. View locked fields. Set the recovery password.

**Top card: Recovery password**
- Title + 3-line explanation of what the rescue password is and why
- "✓ Configured" / "Not set" status badge top-right
- "Set" / "Change recovery password" button
- Edit form (current password / new recovery / confirm)

**Below: live config card**
- Each config key as a row: monospace key label + editable input by type
  (text, number, boolean, list, JSON object)
- Locked fields show a 🔒 indicator and are read-only
- Bottom bar: "N changes pending · Reset · Save changes"

---

## 5. Cross-cutting flows

### 5.1 Booking → record stored → contact captured
1. PDF lands in agent's hot folder
2. Agent parses, prints thermal receipt, POSTs to server
3. Contact popup appears on agent PC (separate Tkinter window — not part
   of this redesign, mentioning for context)
4. Web/mobile records list shows the new record within 30s

### 5.2 Lab report ready → matched → sent
1. Lab uploads PDF named `serialid_Name_age_Gender.pdf` to agent's report folder
2. Agent overlays clinic header, POSTs to server with metadata
3. Server matches against existing record by patient_id + name/age/gender
4. Match → record's Report card flips to "Ready" → Send button enables
5. Staff/owner taps Send → dues check → confirm → status flips to "Sent"

### 5.3 Forgot password
1. User taps "Forgot password?" on Login (only visible when recovery is set)
2. Modal: username + recovery password + new password + confirm
3. Server resets password, revokes all sessions
4. Modal turns into "✓ Password reset. Please sign in."

---

## 6. Empty / loading / error states (please design all three for each screen)

| State | When | Current behavior | Suggestion |
|---|---|---|---|
| Empty (zero data) | First-run / no records yet | Dim text | Friendly illustration + CTA explaining what to expect |
| Empty (filtered) | No matches | "No records match these filters." | Same, plus "Clear filters" shortcut |
| Loading | Initial query | "Loading…" text | Skeleton rows or shimmer |
| Background refresh | Re-fetch on interval | Small dim "refreshing…" | Subtle progress bar at top of card |
| Error (network) | Server unreachable | Red text | Offline banner + retry button |
| Error (forbidden) | Staff hits owner page | "Restricted" card | Same, with link back to Dashboard |

---

## 7. Things the redesign should specifically address

1. **Dashboard hero**
   Make today's revenue and dues feel like the headline. Currently buried in
   a grid of equal-weight tiles.

2. **Records list density vs scannability**
   Currently a tight table. Designer can choose whether to keep it dense
   (good for staff scanning hundreds of rows) or go for a more spacious
   card layout (better on mobile).

3. **Record detail action prominence**
   The "Send via WhatsApp" button is the most important action and needs to
   feel like it. Currently a normal-sized button buried in a side card.

4. **Status colour overload**
   Some rows can show four badges: Paid/Due, Report status, WhatsApp,
   Updated time. Needs visual hierarchy or grouping.

5. **Mobile dashboard tile grid**
   Six equal tiles is too many. Group / prioritize.

6. **Empty-state moments**
   "No records" feels cold. The clinic identity could come through here
   (a small mascot, a friendly message in Hindi, etc.).

7. **Login screen**
   Currently very generic. Could carry the clinic's brand (logo, accent
   colour). The lab name "RAGINI DIAGNOSTIC" with the red header bar from
   the thermal receipt could inspire the visual language.

8. **Mobile contact edit**
   Form is fine but the Switch for WhatsApp could be a more obvious
   toggle pair (Send via: WhatsApp / SMS / Print).

9. **Audit log readability**
   Wide table, monospace heavy. Could chunk by date or actor.

---

## 8. Accessibility / practical constraints

- Staff often work in bright fluorescent light → ensure contrast holds
  even at low brightness; current dark theme can wash out
- Owner is 50+ and may have presbyopia → don't go below 14px for body
- Many patient names contain non-ASCII characters (Hindi/Sanskrit
  honorifics in Latin script: "Mst.", "Smt.") — line-breaking matters
- Phone keyboards open often — phone-number inputs must be `keyboardType="phone-pad"`
- Tablets / large phones are likely targets for staff in addition to small
  phones for the owner

---

## 9. Deliverable shape (what the team needs back)

- High-fidelity screens for all 11 pages (light states + one error/empty per page)
- Component library: Badge, Card, Button, Input, Select, Switch, Modal, Table, NavItem
- Specific spec for: Login screen, Dashboard hero, Record detail layout
- Mobile + web variants of: Dashboard, Records list, Record detail, Reports
- Updated color tokens / type scale / spacing — replace the rough palette in §2 if you want

Open questions for the designer to flag:
- Should the clinic name and logo show on every screen, or only login + nav?
- Should financial info hide for staff role, or show but de-emphasized?
- One global accent colour or one per nav section?
- Dark-only or do we also want light mode?

---

## 10. Files to look at if you need source-of-truth

```
ragini/web/src/pages/    Login, Dashboard, Records, RecordDetail, Reports,
                          Users, AgentKeys, Audit, Backups, Config
ragini/web/src/components/  Badge, StatCard, AppShell, RequireAuth, RequireRole
ragini/mobile/src/screens/  Same set, RN-styled
ragini/mobile/src/theme.ts  Colours / spacing tokens currently in use
ragini/shared/src/types/    Data shapes (Record, User, Stats, AuditEntry…)
```

End of handoff.
