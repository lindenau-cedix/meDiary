/**
 * Automatische Plan-Einnahmen.
 *
 * Für jeden Tag ab (heute − `PLAN_AUTO_BACKFILL_DAYS`, Default 1 = gestern)
 * und jeden Plan-Slot, dessen feste Uhrzeit bereits vergangen ist, legt der
 * Generator genau eine Einnahme pro Plan-Substanz an:
 *
 *   Morgens        07:30
 *   Morgens 2      09:30
 *   Mittags        12:00
 *   Abends         17:00
 *   Nachts         20:00
 *
 * Eigenschaften:
 *  - **Editierbar**: die erzeugten Zeilen sind ganz normale `intakes` — sie
 *    lassen sich wie jede andere Einnahme ändern, verschieben oder löschen.
 *  - **Idempotent**: der Ledger `plan_auto_entries` merkt sich (Tag, Slot,
 *    Substanz). Ein einmal erzeugter Eintrag wird NIE erneut erzeugt — auch
 *    nicht, nachdem der Nutzer ihn bearbeitet oder gelöscht hat.
 *  - **Keine Duplikate**: existiert für die Substanz im Zeitfenster um die
 *    Slot-Uhrzeit (Default ±120 min) bereits eine Einnahme mit passender
 *    Dosis, wird nichts angelegt (der Nutzer hat sie schon selbst erfasst).
 *  - **Versteckte Plan-Einträge** (`plan_items.hidden = 1`) werden ignoriert.
 *  - **Keine Begleitstoffe** (`Mit:` aus DEFAULTS.md) — wie beim Plan-Batch
 *    ist der Plan die maßgebliche Liste.
 *
 * Konfiguration (Umgebungsvariablen):
 *   PLAN_AUTO_ENTRIES_DISABLED=true   Generator komplett abschalten
 *   PLAN_AUTO_BACKFILL_DAYS=1         Tage rückwirkend (Default 1 = gestern + heute)
 *   PLAN_AUTO_MATCH_MINUTES=120       Fenster für die Duplikat-Erkennung
 *   PLAN_AUTO_INTERVAL_MS=60000       Intervall des In-Process-Schedulers
 */
import { db, planVersionAt, planItemsFor, nowLocalISO, type PlanItemRow } from '../db.js';
import { findOrCreateSubstance } from './substances.js';
import { defaultsFor } from './defaults.js';
import { nameKey } from './names.js';
import { doseKey } from './doses.js';
import { toLocalISO } from './time.js';

/** Die fünf Plan-Slots in kanonischer Reihenfolge. */
export const PLAN_SLOTS = ['morning', 'morning2', 'noon', 'evening', 'night'] as const;
export type PlanSlot = (typeof PLAN_SLOTS)[number];

/** Feste Uhrzeiten der Slots (lokale Wanduhrzeit, "HH:MM"). */
export const AUTO_SLOT_TIMES: Record<PlanSlot, string> = {
  morning: '07:30',
  morning2: '09:30',
  noon: '12:00',
  evening: '17:00',
  night: '20:00',
};

/**
 * Präfix in `intakes.source_event_id`. Die UI erkennt daran automatisch
 * erzeugte Einträge und kann sie auf Wunsch ausblenden.
 */
export const AUTO_SOURCE_PREFIX = 'auto:';

function envInt(name: string, fallback: number): number {
  const raw = process.env[name];
  if (raw == null || raw.trim() === '') return fallback;
  const n = Number(raw);
  return Number.isFinite(n) && n >= 0 ? Math.floor(n) : fallback;
}

export function autoEntriesDisabled(): boolean {
  return (process.env.PLAN_AUTO_ENTRIES_DISABLED ?? '').toLowerCase() === 'true';
}

/** Wie viele Tage rückwirkend erzeugt werden (Default 1 = gestern + heute). */
export function backfillDays(): number {
  return envInt('PLAN_AUTO_BACKFILL_DAYS', 1);
}

/** Zeitfenster (± Minuten) um die Slot-Uhrzeit für die Duplikat-Erkennung. */
export function matchWindowMinutes(): number {
  return envInt('PLAN_AUTO_MATCH_MINUTES', 120);
}

function intervalMs(): number {
  return Math.max(10_000, envInt('PLAN_AUTO_INTERVAL_MS', 60_000));
}

/** Fügt zwischen Ziffer und Buchstabe ein Leerzeichen ein: "100ml" → "100 ml". */
function normalizeAmount(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed) return null;
  return trimmed.replace(/(\d)([a-zA-ZäöüÄÖÜßµ])/g, '$1 $2');
}

/** Verschiebt einen lokalen Wanduhr-Zeitpunkt um `delta` Minuten. */
function shiftMinutes(localIso: string, delta: number): string {
  const d = new Date(localIso);
  d.setMinutes(d.getMinutes() + delta);
  return toLocalISO(d);
}

/** Konkrete Plan-Dosis eines Slots? ("✓" und leer zählen nicht als Dosis.) */
function concreteDose(raw: string | null | undefined): string | null {
  const key = doseKey(raw);
  return key && key !== '✓' ? key : null;
}

/**
 * Existiert für diese Substanz im Zeitfenster um die Slot-Uhrzeit schon eine
 * passende Einnahme? Dann legt der Generator nichts an (kein Duplikat).
 *  - Substanz-Treffer über `nameKey` ODER die im Plan hinterlegte `substance_id`.
 *  - Dosis-scharf: bei konkreter Slot-Dosis muss eine Einnahme mit genau
 *    dieser Dosis im Fenster liegen; ohne konkrete Vorgabe genügt der Name.
 *  - Eigene (automatisch erzeugte) Einträge zählen NICHT als „schon erfasst" —
 *    sonst würde z. B. ein zweiter Morgen-Slot mit identischer Dosis durch den
 *    ersten Auto-Eintrag unterdrückt. Für die eigenen Einträge ist der Ledger
 *    zuständig.
 */
function alreadyCovered(
  item: PlanItemRow,
  windowStart: string,
  windowEnd: string,
  slotDoseKey: string | null,
): boolean {
  const rows = db
    .prepare(
      `SELECT substance_id, substance_name, amount FROM intakes
        WHERE taken_at >= ? AND taken_at <= ?
          AND (source_event_id IS NULL OR source_event_id NOT LIKE 'auto:%')`,
    )
    .all(windowStart, windowEnd) as { substance_id: number | null; substance_name: string; amount: string | null }[];
  const key = nameKey(item.substance_name);
  const matches = rows.filter(
    (r) =>
      nameKey(r.substance_name) === key ||
      (item.substance_id != null && r.substance_id === item.substance_id),
  );
  if (matches.length === 0) return false;
  if (!slotDoseKey) return true;
  return matches.some((r) => doseKey(r.amount) === slotDoseKey);
}

const insertIntake = db.prepare(
  `INSERT INTO intakes (substance_id, substance_name, taken_at, amount, notes, created_at, source_event_id)
   VALUES (?, ?, ?, ?, ?, ?, ?)`,
);
const insertLedger = db.prepare(
  `INSERT OR IGNORE INTO plan_auto_entries (day, slot, substance_key, intake_id, created_at)
   VALUES (?, ?, ?, ?, ?)`,
);
const ledgerExists = db.prepare(
  `SELECT 1 FROM plan_auto_entries WHERE day = ? AND slot = ? AND substance_key = ?`,
);

/** Erzeugt die Einträge eines (Tag, Slot)-Paares. Liefert die Anzahl. */
const generateSlot = db.transaction((day: string, slot: PlanSlot, at: string): number => {
  const version = planVersionAt(at);
  if (!version) return 0;
  const items = planItemsFor(version.id).filter((it) => {
    if (it.hidden) return false;
    const v = it[slot];
    return v != null && v.trim() !== '';
  });
  if (items.length === 0) return 0;

  const windowStart = shiftMinutes(at, -matchWindowMinutes());
  const windowEnd = shiftMinutes(at, matchWindowMinutes());
  const now = nowLocalISO();
  const seen = new Set<string>();
  let created = 0;

  for (const item of items) {
    const key = nameKey(item.substance_name);
    if (seen.has(key)) continue; // doppelte Plan-Zeilen derselben Substanz
    seen.add(key);

    // Idempotenz: einmal erzeugt → nie wieder (auch nicht nach Edit/Löschen).
    if (ledgerExists.get(day, slot, key)) continue;

    const slotDose = normalizeAmount(item[slot]);
    if (alreadyCovered(item, windowStart, windowEnd, concreteDose(slotDose))) continue;

    const byId =
      item.substance_id != null
        ? (db.prepare(`SELECT * FROM substances WHERE id = ?`).get(item.substance_id) as
            | { id: number; name: string }
            | undefined)
        : undefined;
    const substance = byId ?? findOrCreateSubstance(item.substance_name);
    const def = defaultsFor(substance.name);

    // Priorität wie beim Plan-Batch: Slot-Dosis > DEFAULTS.md > Stärke.
    const amount = slotDose || normalizeAmount(def.amount) || normalizeAmount(item.strength) || null;
    const notes = def.note || null;

    const info = insertIntake.run(
      substance.id,
      substance.name,
      at,
      amount,
      notes,
      now,
      `${AUTO_SOURCE_PREFIX}${day}:${slot}`,
    );
    insertLedger.run(day, slot, key, Number(info.lastInsertRowid), now);
    created++;
  }
  return created;
});

export interface AutoRunResult {
  created: number;
  /** Tage, an denen mindestens ein Eintrag erzeugt wurde. */
  days: string[];
  /** true, wenn der Generator per Umgebungsvariable abgeschaltet ist. */
  disabled: boolean;
}

/**
 * Ein Lauf über alle relevanten Tage. Erzeugt nur Einträge für Slots, deren
 * Uhrzeit bereits vergangen ist (Slots in der Zukunft bleiben offen).
 */
export function runPlanAutoEntries(now: Date = new Date()): AutoRunResult {
  if (autoEntriesDisabled()) return { created: 0, days: [], disabled: true };

  const nowIso = toLocalISO(now);
  const result: AutoRunResult = { created: 0, days: [], disabled: false };

  for (let offset = backfillDays(); offset >= 0; offset--) {
    const d = new Date(now.getFullYear(), now.getMonth(), now.getDate() - offset, 12, 0, 0, 0);
    const day = toLocalISO(d).slice(0, 10);
    let createdForDay = 0;
    for (const slot of PLAN_SLOTS) {
      const at = `${day}T${AUTO_SLOT_TIMES[slot]}:00`;
      if (at > nowIso) continue; // Slot liegt noch in der Zukunft
      createdForDay += generateSlot(day, slot, at);
    }
    if (createdForDay > 0) result.days.push(day);
    result.created += createdForDay;
  }
  return result;
}

let timer: ReturnType<typeof setInterval> | null = null;

function runSafely(): void {
  try {
    const res = runPlanAutoEntries();
    if (res.created > 0) {
      console.log(`[plan-auto] ${res.created} Plan-Eintrag/Einträge erzeugt (${res.days.join(', ')}).`);
    }
  } catch (e) {
    console.error('[plan-auto] Lauf fehlgeschlagen:', (e as Error).message);
  }
}

/**
 * Startet den In-Process-Scheduler: ein Lauf beim Start (holt die Tage seit
 * dem letzten Lauf nach) und danach im Minutentakt. Der Ledger macht
 * wiederholte Läufe unschädlich.
 */
export function startPlanAutoScheduler(): void {
  if (autoEntriesDisabled()) {
    console.log('[plan-auto] Automatische Plan-Einträge deaktiviert (PLAN_AUTO_ENTRIES_DISABLED=true).');
    return;
  }
  runSafely();
  if (timer) clearInterval(timer);
  timer = setInterval(runSafely, intervalMs());
  if (typeof timer.unref === 'function') timer.unref();
  console.log(
    `[plan-auto] Automatische Plan-Einträge aktiv — Slots ${PLAN_SLOTS.map((s) => `${s} ${AUTO_SLOT_TIMES[s]}`).join(', ')}.`,
  );
}

/** Stoppt den Scheduler (Tests / sauberes Herunterfahren). */
export function stopPlanAutoScheduler(): void {
  if (timer) clearInterval(timer);
  timer = null;
}
