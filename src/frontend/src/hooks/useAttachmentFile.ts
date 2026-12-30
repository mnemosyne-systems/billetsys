/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

// Attachment data needs the Bearer token, which only fetch() carries (through
// AuthProvider's patched fetch). So files are fetched and shown or saved from
// object URLs instead of being linked to directly.
import { useEffect, useState } from "react";
import type { MouseEvent } from "react";
import { toast } from "sonner";
import i18n from "../i18n";
import type { Id } from "../types/app";

const attachmentDataPattern = /^\/attachments\/\d+\/data$/;

export function attachmentDataPath(attachment: {
  id?: Id;
  downloadPath?: string;
}): string | undefined {
  if (attachment.id !== undefined && attachment.id !== null) {
    return `/attachments/${attachment.id}/data`;
  }
  return isAttachmentDataPath(attachment.downloadPath)
    ? attachment.downloadPath
    : undefined;
}

export function isAttachmentDataPath(path?: string | null): path is string {
  return typeof path === "string" && attachmentDataPattern.test(path);
}

function filenameFromDisposition(header: string | null): string | null {
  const encoded = header?.match(/filename\*=UTF-8''([^;]+)/i);
  if (encoded) {
    try {
      return decodeURIComponent(encoded[1]);
    } catch {
      return null;
    }
  }
  return header?.match(/filename="([^"]+)"/)?.[1] ?? null;
}

async function fetchFile(
  path: string,
  type?: string,
  signal?: AbortSignal,
): Promise<{ blob: Blob; filename: string | null }> {
  const response = await fetch(path, { credentials: "same-origin", signal });
  if (!response.ok) {
    throw new Error(
      i18n.t("Unable to load {{url}} ({{status}})", {
        url: path,
        status: response.status,
      }),
    );
  }
  const blob = await response.blob();
  return {
    blob: type ? new Blob([blob], { type }) : blob,
    filename: filenameFromDisposition(
      response.headers.get("Content-Disposition"),
    ),
  };
}

/** Saves the file under its server-given name; it is never opened. */
export async function downloadFile(
  path: string,
  fallbackName: string,
): Promise<void> {
  const { blob, filename } = await fetchFile(path, "application/octet-stream");
  const objectUrl = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = objectUrl;
  anchor.download = filename || fallbackName;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  window.setTimeout(() => URL.revokeObjectURL(objectUrl), 5000);
}

/** Click handler for a link to attachment data: downloads instead of navigating. */
export function downloadOnClick(path: string | undefined, name?: string) {
  return (event: MouseEvent<HTMLElement>) => {
    if (!path) {
      return;
    }
    event.preventDefault();
    downloadFile(path, name || "attachment").catch(() => {
      toast.error(i18n.t("Download failed. Please try again."));
    });
  };
}

interface ObjectUrlSnapshot {
  key: string;
  url: string | null;
  error: boolean;
}

export interface AttachmentObjectUrl {
  url: string | null;
  loading: boolean;
  error: boolean;
}

/**
 * An object URL for the file at path, revoked when path changes or the
 * component unmounts. type overrides the served content type.
 */
export default function useAttachmentFile(
  path: string | null | undefined,
  type?: string,
): AttachmentObjectUrl {
  const key = path ? `${type ?? ""}|${path}` : "";
  const [snapshot, setSnapshot] = useState<ObjectUrlSnapshot>({
    key: "",
    url: null,
    error: false,
  });

  useEffect(() => {
    if (!path) {
      return undefined;
    }
    const controller = new AbortController();
    let objectUrl: string | null = null;
    fetchFile(path, type, controller.signal)
      .then(({ blob }) => {
        objectUrl = URL.createObjectURL(blob);
        setSnapshot({ key, url: objectUrl, error: false });
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          setSnapshot({ key, url: null, error: true });
        }
      });
    return () => {
      controller.abort();
      if (objectUrl) {
        URL.revokeObjectURL(objectUrl);
      }
    };
  }, [key, path, type]);

  if (!path) {
    return { url: null, loading: false, error: false };
  }
  if (snapshot.key !== key) {
    return { url: null, loading: true, error: false };
  }
  return { url: snapshot.url, loading: false, error: snapshot.error };
}
