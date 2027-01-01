import { Router } from 'express';
import { z } from 'zod';
import { db, type EffectCheckinRow } from '../db.js';
import { serializeEffectCheckin } from '../lib/serialize.js';
import { normalizeDateTime, nowLocalISO } from '../lib/time.js';

/**
 * Wirkungs-Check-ins: Erinnerungen an eine Einnahme, die zu einem Zeitpunkt
 * nach der Einnahme nach der Wirkungsstärke (1–10) und dem Befinden fragen.
 *
 * Die App legt sie beim Erfassen einer Einnahme an (`POST /`) und zeigt die
 * fällige Erinnerung als Benachrichtigung; die Antwort (`POST /:id/answer`)
 * kann eine weitere Erinnerung anlegen (`nextDueAt`) oder keine.
 *
 * Zeiten sind lokale Wanduhrzeit wie überall in meDiary.
 */
export const effectCheckinsRouter = Router();

const STATUSES = ['pending', 'answered', 'cancelled', 'all'] as const;

const createSchema = z.object({
  intakeId: z.number().int().positive().nullish(),
  substanceId: z.number().int().positive().nullish(),
  substanceName: z.string().trim().min(1).max(200),
  amount: z.string().trim().max(200).nullish(),
  takenAt: z.string().min(1).optional(),
  dueAt: z.string().min(1),
});

const answerSchema = z.object({
  strength: z.number().int().min(1).max(10),
  note: z.string().trim().max(4000).nullish(),
  /** Zeitpunkt der nächsten Erinnerung; null/weggelassen = keine weitere. */
  nextDueAt: z.string().min(1).nullish(),
});

function parseDateTime(value: string): string | null {
  try {
    return normalizeDateTime(value);
  } catch {
    return null;
  }
}

const selectAll = db.prepare(`SELECT * FROM effect_checkins ORDER BY due_at ASC, id ASC`);
const selectByStatus = db.prepare(
  `SELECT * FROM effect_checkins WHERE status = ? ORDER BY due_at ASC, id ASC`,
);
const selectDue = db.prepare(
  `SELECT * FROM effect_checkins WHERE status = 'pending' AND due_at <= ? ORDER BY due_at ASC, id ASC`,
);
const selectById = db.prepare(`SELECT * FROM effect_checkins WHERE id = ?`);
const insert = db.prepare(
  `INSERT INTO effect_checkins
     (intake_id, parent_id, substance_id, substance_name, amount, taken_at, due_at, status, created_at)
   VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', ?)`,
);
const markAnswered = db.prepare(
  `UPDATE effect_checkins SET status = 'answered', strength = ?, note = ?, answered_at = ? WHERE id = ?`,
);
const markCancelled = db.prepare(
  `UPDATE effect_checkins SET status = 'cancelled' WHERE id = ? AND status = 'pending'`,
);

effectCheckinsRouter.get('/', (req, res) => {
  const status = typeof req.query.status === 'string' ? req.query.status : 'pending';
  if (!(STATUSES as readonly string[]).includes(status)) {
    res.status(400).json({ error: 'status must be pending, answered, cancelled or all' });
    return;
  }
  const rows = (
    status === 'all' ? selectAll.all() : selectByStatus.all(status)
  ) as EffectCheckinRow[];
  res.json({ checkins: rows.map(serializeEffectCheckin) });
});

/** Offene Erinnerungen, deren Zeitpunkt erreicht ist. */
effectCheckinsRouter.get('/due', (_req, res) => {
  const now = nowLocalISO();
  const rows = selectDue.all(now) as EffectCheckinRow[];
  res.json({ checkins: rows.map(serializeEffectCheckin), now });
});

effectCheckinsRouter.get('/:id', (req, res) => {
  const id = Number(req.params.id);
  if (!Number.isInteger(id) || id <= 0) {
    res.status(400).json({ error: 'invalid id' });
    return;
  }
  const row = selectById.get(id) as EffectCheckinRow | undefined;
  if (!row) {
    res.status(404).json({ error: 'not found' });
    return;
  }
  res.json({ checkin: serializeEffectCheckin(row) });
});

effectCheckinsRouter.post('/', (req, res) => {
  const parsed = createSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: parsed.error.flatten() });
    return;
  }
  const dueAt = parseDateTime(parsed.data.dueAt);
  if (!dueAt) {
    res.status(400).json({ error: 'dueAt must be a date/time' });
    return;
  }
  const takenAt = parsed.data.takenAt ? parseDateTime(parsed.data.takenAt) : nowLocalISO();
  if (!takenAt) {
    res.status(400).json({ error: 'takenAt must be a date/time' });
    return;
  }
  const info = insert.run(
    parsed.data.intakeId ?? null,
    null,
    parsed.data.substanceId ?? null,
    parsed.data.substanceName,
    parsed.data.amount ?? null,
    takenAt,
    dueAt,
    nowLocalISO(),
  );
  const row = selectById.get(info.lastInsertRowid) as EffectCheckinRow;
  res.status(201).json({ checkin: serializeEffectCheckin(row) });
});

/**
 * Beantwortet eine offene Erinnerung: Wirkungsstärke 1–10 und Notiz.
 * `nextDueAt` legt eine weitere Erinnerung an; ohne Angabe folgt keine.
 */
effectCheckinsRouter.post('/:id/answer', (req, res) => {
  const id = Number(req.params.id);
  if (!Number.isInteger(id) || id <= 0) {
    res.status(400).json({ error: 'invalid id' });
    return;
  }
  const parsed = answerSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: parsed.error.flatten() });
    return;
  }
  const row = selectById.get(id) as EffectCheckinRow | undefined;
  if (!row) {
    res.status(404).json({ error: 'not found' });
    return;
  }
  if (row.status !== 'pending') {
    res.status(409).json({ error: `already ${row.status}` });
    return;
  }
  let nextDueAt: string | null = null;
  if (parsed.data.nextDueAt) {
    nextDueAt = parseDateTime(parsed.data.nextDueAt);
    if (!nextDueAt) {
      res.status(400).json({ error: 'nextDueAt must be a date/time' });
      return;
    }
  }

  const now = nowLocalISO();
  const answer = db.transaction(() => {
    markAnswered.run(parsed.data.strength, parsed.data.note ?? null, now, id);
    if (!nextDueAt) return null;
    const info = insert.run(
      row.intake_id,
      id,
      row.substance_id,
      row.substance_name,
      row.amount,
      row.taken_at,
      nextDueAt,
      now,
    );
    return selectById.get(info.lastInsertRowid) as EffectCheckinRow;
  })();

  res.json({
    checkin: serializeEffectCheckin(selectById.get(id) as EffectCheckinRow),
    next: answer ? serializeEffectCheckin(answer) : null,
  });
});

/** Verwirft eine offene Erinnerung (keine Benachrichtigung mehr). */
effectCheckinsRouter.delete('/:id', (req, res) => {
  const id = Number(req.params.id);
  if (!Number.isInteger(id) || id <= 0) {
    res.status(400).json({ error: 'invalid id' });
    return;
  }
  const row = selectById.get(id) as EffectCheckinRow | undefined;
  if (!row) {
    res.status(404).json({ error: 'not found' });
    return;
  }
  if (row.status === 'pending') markCancelled.run(id);
  res.status(204).end();
});
