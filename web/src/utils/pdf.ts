// Browser PDF actions shared by the bill + report cards.
//
// All take an already-fetched Blob (the caller pulls it through api.raw so the
// bearer token + refresh are handled). We create a short-lived object URL and
// revoke it a minute later — long enough for the new tab / share sheet to read.

const REVOKE_MS = 60_000;

export function viewBlob(blob: Blob): void {
  const url = URL.createObjectURL(blob);
  window.open(url, "_blank");
  setTimeout(() => URL.revokeObjectURL(url), REVOKE_MS);
}

export function downloadBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = fileName;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), REVOKE_MS);
}

/** Opens the PDF in a new tab and triggers the print dialog when it loads. */
export function printBlob(blob: Blob): void {
  const url = URL.createObjectURL(blob);
  const w = window.open(url, "_blank");
  if (w) {
    w.addEventListener("load", () => {
      try { w.print(); } catch { /* user can still print manually */ }
    });
  }
  setTimeout(() => URL.revokeObjectURL(url), REVOKE_MS);
}

/**
 * Uses the Web Share API when the browser supports sharing files (mobile +
 * some desktops); otherwise falls back to a download. Returns which happened
 * so the caller can show an appropriate note. Throws on real errors but
 * swallows the user cancelling the share sheet (AbortError).
 */
export async function shareBlob(
  blob: Blob,
  fileName: string,
  text: string,
): Promise<"shared" | "downloaded"> {
  const file = new File([blob], fileName, { type: "application/pdf" });
  const nav = navigator as Navigator & {
    canShare?: (data?: ShareData) => boolean;
  };
  if (nav.canShare?.({ files: [file] }) && nav.share) {
    try {
      await nav.share({ files: [file], title: fileName, text });
      return "shared";
    } catch (e) {
      if (e instanceof Error && e.name === "AbortError") return "shared";
      throw e;
    }
  }
  downloadBlob(blob, fileName);
  return "downloaded";
}
