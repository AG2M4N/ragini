// PDF helpers — download an (auth-protected) PDF to a local cache file, then
// hand it to the OS sheet so the user can preview/view it and share it
// (WhatsApp, email, Files, Print, etc.).
//
// We go through api.raw() rather than FileSystem.downloadAsync so the shared
// API client handles the bearer token + automatic refresh on 401.

import * as FileSystem from "expo-file-system";
import * as Sharing from "expo-sharing";

import { api } from "@/auth/api";

function blobToBase64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Failed to read PDF data."));
    reader.onloadend = () => {
      const result = typeof reader.result === "string" ? reader.result : "";
      // Strip the "data:application/pdf;base64," prefix.
      resolve(result.slice(result.indexOf(",") + 1));
    };
    reader.readAsDataURL(blob);
  });
}

/** Downloads a PDF endpoint into the cache dir; returns its file URI. */
async function downloadPdf(path: string, cacheName: string): Promise<string> {
  const res = await api.raw(path);
  if (!res.ok) {
    if (res.status === 404) throw new Error("This document is not available yet.");
    if (res.status === 410) throw new Error("The file no longer exists.");
    throw new Error(`Could not fetch document (HTTP ${res.status}).`);
  }
  const base64 = await blobToBase64(await res.blob());
  const uri = `${FileSystem.cacheDirectory}${cacheName}`;
  await FileSystem.writeAsStringAsync(uri, base64, {
    encoding: FileSystem.EncodingType.Base64,
  });
  return uri;
}

async function shareUri(uri: string, dialogTitle: string): Promise<void> {
  if (!(await Sharing.isAvailableAsync())) {
    throw new Error("Sharing is not available on this device.");
  }
  await Sharing.shareAsync(uri, {
    mimeType: "application/pdf",
    UTI: "com.adobe.pdf",
    dialogTitle,
  });
}

/**
 * Downloads then opens the native share / preview sheet for the report.
 * On iOS this shows a Quick Look preview (view) with a share button; on
 * Android it offers "Open with" a PDF viewer plus share/print targets.
 */
export async function openReport(recordId: number): Promise<void> {
  const uri = await downloadPdf(`/records/${recordId}/report`, `report_${recordId}.pdf`);
  await shareUri(uri, "Report");
}

/** Same as openReport but for the booking bill (server-rendered thermal receipt). */
export async function openBill(recordId: number): Promise<void> {
  const uri = await downloadPdf(`/records/${recordId}/bill.pdf`, `bill_${recordId}.pdf`);
  await shareUri(uri, "Booking bill");
}
