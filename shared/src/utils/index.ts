// Formatters and helpers used by both web and mobile.

export function rupees(value: number | null | undefined): string {
  if (value === null || value === undefined) return "—";
  const n = Math.abs(value);
  // Indian numbering: 1,23,456
  const s = n.toLocaleString("en-IN");
  return value < 0 ? `-Rs.${s}` : `Rs.${s}`;
}

export function isPaid(paidStatus: string | null | undefined): boolean {
  return !!paidStatus && paidStatus.toUpperCase().includes("PAID");
}

export function ddmmyyyy(s: string | null | undefined): string {
  return s || "";
}

// Convert "DD/MM/YYYY" → "YYYY-MM-DD" for sorting
export function isoDate(s: string | null | undefined): string {
  if (!s) return "";
  const m = s.match(/^(\d{2})\/(\d{2})\/(\d{4})$/);
  return m ? `${m[3]}-${m[2]}-${m[1]}` : s;
}

export function relativeTime(iso: string | null | undefined): string {
  if (!iso) return "";
  const d = new Date(iso.replace(" ", "T"));
  if (Number.isNaN(d.getTime())) return iso;
  const diffMs = Date.now() - d.getTime();
  const s = Math.floor(diffMs / 1000);
  if (s < 60)       return `${s}s ago`;
  if (s < 3600)     return `${Math.floor(s / 60)}m ago`;
  if (s < 86400)    return `${Math.floor(s / 3600)}h ago`;
  return `${Math.floor(s / 86400)}d ago`;
}
