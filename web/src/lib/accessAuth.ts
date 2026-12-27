import { Capacitor, registerPlugin } from '@capacitor/core';

/**
 * Bridge to the native Android plugin `app.mediary.bridge.AccessAuthPlugin`
 * — Cloudflare Access sign-in through a real browser (Custom Tab).
 *
 * The native side stores the token; the web app only asks for the status,
 * starts the sign-in and signs out. In the browser (no Capacitor) nothing is
 * available and every helper resolves to `null`.
 */

export interface AccessAuthStatus {
  signedIn: boolean;
  email?: string | null;
  /** Expiry in epoch milliseconds. */
  expiresAt?: number | null;
}

interface AccessAuthPlugin {
  status(): Promise<AccessAuthStatus>;
  login(options: { apiBase?: string }): Promise<AccessAuthStatus>;
  logout(): Promise<void>;
}

const native = Capacitor.isNativePlatform() ? registerPlugin<AccessAuthPlugin>('AccessAuth') : null;

export function hasAccessAuth(): boolean {
  return native !== null;
}

export async function accessStatus(): Promise<AccessAuthStatus | null> {
  if (!native) return null;
  try {
    return await native.status();
  } catch {
    return null;
  }
}

/**
 * Opens the browser sign-in. Resolves with the new status, rejects with an
 * error whose `message` is `cancelled` when the user closed the browser
 * without signing in, or `no-api-base` when no server address is set.
 */
export async function accessLogin(apiBase: string): Promise<AccessAuthStatus> {
  if (!native) throw new Error('unavailable');
  return native.login({ apiBase });
}

export async function accessLogout(): Promise<void> {
  if (!native) return;
  await native.logout();
}
