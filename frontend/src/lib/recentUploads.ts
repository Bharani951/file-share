import { useSyncExternalStore } from "react";
import type { UploadResult } from "./api";

/**
 * "My recent uploads", saved in this browser only (localStorage).
 * The server never knows which uploads are "yours": there are no accounts.
 * That's also why the delete code is kept here: it's the only proof you uploaded the file.
 */
export type RecentUpload = UploadResult & {
  uploadedAt: string;
  deleted?: boolean; // you deleted it early from this browser
};

const KEY = "file-share:recent-uploads:v1";
const MAX_ITEMS = 50;

function read(): RecentUpload[] {
  try {
    const raw = localStorage.getItem(KEY);
    const parsed: unknown = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? (parsed as RecentUpload[]) : [];
  } catch {
    return []; // storage blocked (private mode) or corrupted JSON: start empty
  }
}

// The current list. React compares snapshots by reference, so we only replace it on change.
let snapshot: RecentUpload[] = typeof window === "undefined" ? [] : read();
const listeners = new Set<() => void>();

function write(next: RecentUpload[]) {
  snapshot = next;
  try {
    localStorage.setItem(KEY, JSON.stringify(next));
  } catch {
    // Storage full or blocked: the list still works until the tab closes.
  }
  listeners.forEach((listener) => listener());
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  // Another tab changed the list: reload it here too.
  const onStorage = (event: StorageEvent) => {
    if (event.key === KEY) {
      snapshot = read();
      listener();
    }
  };
  window.addEventListener("storage", onStorage);
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", onStorage);
  };
}

export const recentUploads = {
  add(upload: UploadResult) {
    const item: RecentUpload = {
      ...upload,
      uploadedAt: new Date().toISOString(),
    };
    write(
      [item, ...snapshot.filter((u) => u.code !== upload.code)].slice(
        0,
        MAX_ITEMS,
      ),
    );
  },
  markDeleted(code: string) {
    write(snapshot.map((u) => (u.code === code ? { ...u, deleted: true } : u)));
  },
  remove(code: string) {
    write(snapshot.filter((u) => u.code !== code));
  },
  clear() {
    write([]);
  },
};

/** The list, re-rendering the component whenever it changes (in this tab or another). */
export function useRecentUploads(): RecentUpload[] {
  return useSyncExternalStore(
    subscribe,
    () => snapshot,
    () => snapshot,
  );
}
