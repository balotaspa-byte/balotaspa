import { Capacitor } from '@capacitor/core';
import { firebaseConfig } from '../firebase';

const HOSTING_ORIGIN = `https://${firebaseConfig.projectId}.web.app`;
const SYNC_INTERVAL_MS = 5 * 60 * 1000;

let offsetMs = 0;
let syncInFlight: Promise<boolean> | null = null;

export class SaleBlockedError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'SaleBlockedError';
  }
}

export const getServerNow = (): number => Date.now() + offsetMs;

async function requestServerTimeSync(): Promise<boolean> {
  const url = `${Capacitor.isNativePlatform() ? HOSTING_ORIGIN : ''}/time.json?t=${Date.now()}`;
  const controller = new AbortController();
  const timeout = window.setTimeout(() => controller.abort(), 10000);
  try {
    const sentAt = Date.now();
    const response = await fetch(url, { cache: 'no-store', signal: controller.signal });
    const receivedAt = Date.now();
    const header = response.headers.get('Date');
    const serverMs = header ? Date.parse(header) : NaN;
    if (!response.ok || !Number.isFinite(serverMs)) return false;
    // El encabezado Date tiene resolución de 1 s; se toma el centro de ese segundo.
    offsetMs = serverMs + 500 - (sentAt + receivedAt) / 2;
    return true;
  } catch {
    return false;
  } finally {
    window.clearTimeout(timeout);
  }
}

export function syncServerTime(): Promise<boolean> {
  if (syncInFlight) return syncInFlight;
  const request = requestServerTimeSync();
  syncInFlight = request;
  return request.finally(() => {
    if (syncInFlight === request) syncInFlight = null;
  });
}

export function startServerTimeSync(): void {
  void syncServerTime();
  window.setInterval(() => void syncServerTime(), SYNC_INTERVAL_MS);
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') void syncServerTime();
  });
}
