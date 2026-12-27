import { Router } from 'express';
import { z } from 'zod';
import { db, type AssessmentRow } from '../db.js';
import { nowLocalISO } from '../lib/time.js';
import { serializeAssessment } from '../lib/serialize.js';
import { DAY_RATING_MAX, DAY_RATING_MIN, METRIC_KEYS } from '../lib/metrics.js';

export const assessmentsRouter = Router();

/** List for trends. ?from=YYYY-MM-DD&to=YYYY-MM-DD (ascending by date). */
assessmentsRouter.get('/', (req, res) => {
  const where: string[] = [];
  const params: Record<string, unknown> = {};
  if (typeof req.query.from === 'string') {
    where.push(`date >= @from`);
    params.from = req.query.from.slice(0, 10);
  }
  if (typeof req.query.to === 'string') {
    where.push(`date <= @to`);
    params.to = req.query.to.slice(0, 10);
  }
  const rows = db
    .prepare(`SELECT * FROM daily_assessments ${where.length ? 'WHERE ' + where.join(' AND ') : ''} ORDER BY date ASC`)
    .all(params) as AssessmentRow[];
  res.json(rows.map(serializeAssessment));
});

/** Single day. Always returns 200 (with an exists flag), for pre-filling the sheet. */
assessmentsRouter.get('/:date', (req, res) => {
  const date = req.params.date.slice(0, 10);
  const row = db.prepare(`SELECT * FROM daily_assessments WHERE date = ?`).get(date) as AssessmentRow | undefined;
  if (!row) return res.json({ date, rating: null, scores: {}, note: null, exists: false });
  res.json({ ...serializeAssessment(row), exists: true });
});

const ratingSchema = z.number().int().min(DAY_RATING_MIN).max(DAY_RATING_MAX).nullish();
const scoresSchema = z.record(z.number().int().min(1).max(10));
const putSchema = z.object({
  rating: ratingSchema,
  note: z.string().nullish(),
  scores: scoresSchema.optional(),
});

/**
 * Upsert a daily assessment.
 *
 * Every field is optional and only written when the request carries it, so
 *   - saving the day rating never drops the legacy scales of an older day, and
 *   - an older client that still sends only `scores` keeps the rating.
 * `rating: null` / `note: null` clear a value explicitly.
 */
assessmentsRouter.put('/:date', (req, res) => {
  const date = req.params.date.slice(0, 10);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return res.status(400).json({ error: 'Invalid date' });

  const parsed = putSchema.safeParse(req.body);
  if (!parsed.success) return res.status(400).json({ error: parsed.error.flatten() });
  const body = parsed.data;
  if (body.rating === undefined && body.note === undefined && body.scores === undefined) {
    return res.status(400).json({ error: 'Nothing to save: expected rating, note or scores' });
  }

  const existing = db.prepare(`SELECT * FROM daily_assessments WHERE date = ?`).get(date) as AssessmentRow | undefined;

  const rating = body.rating !== undefined ? body.rating : existing?.rating ?? null;
  const note =
    body.note !== undefined
      ? body.note && body.note.trim()
        ? body.note
        : null
      : existing?.note ?? null;

  let scores: Record<string, number> = {};
  if (body.scores !== undefined) {
    // only allow known (legacy) metrics
    for (const [k, v] of Object.entries(body.scores)) {
      if (METRIC_KEYS.includes(k)) scores[k] = v;
    }
  } else if (existing) {
    try {
      scores = JSON.parse(existing.scores);
    } catch {
      scores = {};
    }
  }

  const now = nowLocalISO();
  db.prepare(
    `INSERT INTO daily_assessments (date, rating, scores, note, created_at, updated_at)
     VALUES (@date, @rating, @scores, @note, @now, @now)
     ON CONFLICT(date) DO UPDATE SET
       rating = @rating,
       scores = @scores,
       note = @note,
       updated_at = @now`,
  ).run({ date, rating, scores: JSON.stringify(scores), note, now });

  const row = db.prepare(`SELECT * FROM daily_assessments WHERE date = ?`).get(date) as AssessmentRow;
  res.json({ ...serializeAssessment(row), exists: true });
});

assessmentsRouter.delete('/:date', (req, res) => {
  const date = req.params.date.slice(0, 10);
  const info = db.prepare(`DELETE FROM daily_assessments WHERE date = ?`).run(date);
  if (info.changes === 0) return res.status(404).json({ error: 'No assessment for this day' });
  res.status(204).end();
});
