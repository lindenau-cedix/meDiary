import { Capacitor, registerPlugin } from '@capacitor/core';
import { activeIntlLocale } from './i18n';
import type { EffectCheckin } from './types';

/**
 * Effect check-ins: reminders that ask, some time after an entry, how strong
 * the effect is right now and how you feel.
 *
 * The server owns the reminders; on Android the app also schedules a local
 * notification for every pending one (native plugin `EffectCheckins`).
 */

/** "YYYY-MM-DDTHH:mm" in local time — what a `datetime-local` input wants. */
export function toLocalInput(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** The quick choices offered for "when should the reminder come?", in minutes. */
export const REMINDER_CHOICES = [30, 60, 120, 240] as const;

export function minutesFromNow(minutes: number, now: Date = new Date()): string {
  return toLocalInput(new Date(now.getTime() + minutes * 60_000));
}

/** Whole minutes from now until a local wall-clock stamp; negative when it is past. */
export function minutesUntil(dueAt: string, now: Date = new Date()): number {
  const due = new Date(dueAt.length === 16 ? `${dueAt}:00` : dueAt);
  if (Number.isNaN(due.getTime())) return -1;
  return Math.round((due.getTime() - now.getTime()) / 60_000);
}

/** "in 30 Minuten" / "vor 5 Minuten" / "in 2 Stunden". */
export function relativeDue(dueAt: string, now: Date = new Date()): string {
  const minutes = minutesUntil(dueAt, now);
  const format = new Intl.RelativeTimeFormat(activeIntlLocale(), { numeric: 'auto' });
  if (Math.abs(minutes) < 60) return format.format(minutes, 'minute');
  const hours = Math.round(minutes / 60);
  if (Math.abs(hours) < 24) return format.format(hours, 'hour');
  return format.format(Math.round(hours / 24), 'day');
}

// ---------- Native notifications (Android) ----------

interface EffectCheckinsPlugin {
  sync(options: { items: { id: number; dueAt: string; title: string; body: string }[] }): Promise<{ scheduled: number }>;
  cancel(options: { id: number }): Promise<void>;
  requestPermission(): Promise<{ granted: boolean }>;
}

const native = Capacitor.isNativePlatform() ? registerPlugin<EffectCheckinsPlugin>('EffectCheckins') : null;

export function hasEffectCheckinNotifications(): boolean {
  return native !== null;
}

/**
 * Hands the pending reminders to the native side, which schedules (or
 * cancels) a local notification for each. Without the plugin (browser) the
 * in-app prompt is all there is.
 */
export async function syncEffectCheckinNotifications(checkins: EffectCheckin[]): Promise<void> {
  if (!native) return;
  try {
    await native.sync({
      items: checkins.map((c) => ({
        id: c.id,
        dueAt: c.dueAt.slice(0, 16),
        title: c.substanceName,
        body: [c.amount, `${c.takenAt.slice(11, 16)}`].filter(Boolean).join(' · '),
      })),
    });
  } catch {
    // The in-app prompt still works.
  }
}

/** Asks for the notification permission (Android 13+); false when it is not granted. */
export async function requestEffectCheckinPermission(): Promise<boolean> {
  if (!native) return false;
  try {
    return (await native.requestPermission()).granted;
  } catch {
    return false;
  }
}
