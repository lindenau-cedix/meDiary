import type {
  SubstanceRow,
  IntakeRow,
  EffectCheckinRow,
  PlanVersionRow,
  PlanItemRow,
  AssessmentRow,
  HabitRow,
  DreamRow,
  DailyReportRow,
  DreamDeliveryRow,
} from '../db.js';
import { METRIC_KEYS } from './metrics.js';
import { consumptionDay } from './time.js';
import { defaultAmountFor } from './defaults.js';

export function serializeSubstance(r: SubstanceRow) {
  return {
    id: r.id,
    name: r.name,
    // Single Source of Truth = DEFAULTS.md. Die DB-Spalte `default_dose` wird
    // nicht mehr als Autorität gelesen (nur noch fürs Snapshot-Restore im
    // Schema gehalten); die Standarddosis kommt aus der Markdown-Datei.
    defaultDose: defaultAmountFor(r.name),
    unit: r.unit,
    color: r.color,
    isNightMed: !!r.is_night_med,
    sortOrder: r.sort_order,
    archived: !!r.archived_at,
    archivedAt: r.archived_at,
    createdAt: r.created_at,
  };
}

export function serializeEffectCheckin(r: EffectCheckinRow) {
  return {
    id: r.id,
    intakeId: r.intake_id,
    parentId: r.parent_id,
    substanceId: r.substance_id,
    substanceName: r.substance_name,
    amount: r.amount,
    takenAt: r.taken_at,
    dueAt: r.due_at,
    status: r.status,
    strength: r.strength,
    note: r.note,
    answeredAt: r.answered_at,
    createdAt: r.created_at,
  };
}

export function serializeIntake(r: IntakeRow) {
  return {
    id: r.id,
    substanceId: r.substance_id,
    substanceName: r.substance_name,
    takenAt: r.taken_at,
    // Konsum-/Medikations-Tag mit 03:30-Grenze (Europe/Berlin): Einnahmen
    // 00:00–03:29 zählen zum Vortag. Siehe server/src/lib/time.ts.
    date: consumptionDay(r.taken_at),
    amount: r.amount,
    notes: r.notes,
    createdAt: r.created_at,
    /** Herkunftsmarker (z. B. `auto:2026-12-22:morning`). */
    sourceEventId: r.source_event_id,
    /** true = früher automatisch aus dem Plan erzeugt (source_event_id beginnt mit "auto:"). */
    autoPlan: !!r.source_event_id && r.source_event_id.startsWith('auto:'),
  };
}

export function serializePlanItem(r: PlanItemRow) {
  return {
    id: r.id,
    substanceId: r.substance_id,
    substanceName: r.substance_name,
    strength: r.strength,
    morning: r.morning,
    morning2: r.morning2,
    noon: r.noon,
    evening: r.evening,
    night: r.night,
    unit: r.unit,
    reason: r.reason,
    notes: r.notes,
    hidden: !!r.hidden,
    sortOrder: r.sort_order,
  };
}

export type SerializedPlanItem = ReturnType<typeof serializePlanItem>;

export function serializePlanVersion(v: PlanVersionRow, items: PlanItemRow[]) {
  return {
    versionId: v.id,
    createdAt: v.created_at,
    effectiveFrom: v.effective_from,
    note: v.note,
    items: items.map(serializePlanItem),
  };
}

export function serializeAssessment(r: AssessmentRow) {
  let scores: Record<string, number> = {};
  try {
    scores = JSON.parse(r.scores);
  } catch {
    scores = {};
  }
  // nur bekannte Metriken durchreichen
  const clean: Record<string, number> = {};
  for (const k of METRIC_KEYS) {
    if (typeof scores[k] === 'number') clean[k] = scores[k];
  }
  return {
    date: r.date,
    rating: r.rating ?? null,
    scores: clean,
    note: r.note,
    createdAt: r.created_at,
    updatedAt: r.updated_at,
  };
}

export function serializeHabit(r: HabitRow) {
  return {
    date: r.date,
    wakeFirstUnix: r.wake_first_unix,
    wakeLastUnix: r.wake_last_unix,
    createdAt: r.created_at,
    updatedAt: r.updated_at,
  };
}

export function serializeDream(r: DreamRow) {
  return {
    date: r.date,
    content: r.content,
    model: r.model,
    status: r.status,
    createdAt: r.created_at,
    updatedAt: r.updated_at,
  };
}

export function serializeReport(r: DailyReportRow) {
  return {
    date: r.date,
    report: r.report,
    source: r.source,
    createdAt: r.created_at,
    updatedAt: r.updated_at,
  };
}

export function serializeDelivery(r: DreamDeliveryRow) {
  return {
    id: r.id,
    dreamDate: r.dream_date,
    channel: r.channel,
    recipient: r.recipient,
    status: r.status,
    voiceStatus: r.voice_status,
    attempts: r.attempts,
    error: r.error,
    sentAt: r.sent_at,
    createdAt: r.created_at,
    updatedAt: r.updated_at,
  };
}
