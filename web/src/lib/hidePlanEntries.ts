import { useSyncExternalStore } from 'react';
import type { Intake } from './types';

/**
 * "Hide automatic plan entries" preference (Settings).
 *
 * Intakes the server used to create automatically from the medication plan
 * (`autoPlan: true`; the feature was removed on 2027-01-01) stay in the
 * database and remain editable — this switch only hides them from the Today
 * and History lists. Stored per device in localStorage, same pattern as the
 * theme (`mediary.theme`) and the sort mode.
 */
const KEY = 'mediary.hidePlanEntries';

const listeners = new Set<() => void>();

function read(): boolean {
  try {
    return localStorage.getItem(KEY) === '1';
  } catch {
    // Restrictive WebViews can deny localStorage — then the choice is off.
    return false;
  }
}

export function getHidePlanEntries(): boolean {
  return read();
}

export function setHidePlanEntries(value: boolean): void {
  try {
    localStorage.setItem(KEY, value ? '1' : '0');
  } catch {
    /* preference stays session-only when storage is unavailable */
  }
  listeners.forEach((l) => l());
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/** Reactive preference: `[hidden, setHidden]`. */
export function useHidePlanEntries(): [boolean, (v: boolean) => void] {
  const value = useSyncExternalStore(subscribe, read, () => false);
  return [value, setHidePlanEntries];
}

/** Drops the plan entries created automatically in the past when the preference is on. */
export function visibleIntakes(items: Intake[], hide: boolean): Intake[] {
  return hide ? items.filter((i) => !i.autoPlan) : items;
}
