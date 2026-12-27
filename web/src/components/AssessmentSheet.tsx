import { useEffect, useRef, useState } from 'react';
import { Moon, Check, ChevronDown } from 'lucide-react';
import { Sheet } from './ui/Sheet';
import { Scale } from './ui/Scale';
import { Button } from './ui/Button';
import { TextArea } from './ui/inputs';
import { useToast } from './Toaster';
import { dayRatingMetric, metricList } from '../lib/metrics';
import { scoreColor } from '../lib/colors';
import { cx } from '../lib/cx';
import { formatFull, relativeDays } from '../lib/format';
import { haptics } from '../lib/haptics';
import { useAssessment, useSaveAssessment } from '../lib/queries';
import { consumptionToday } from '../lib/time';
import { useT } from '../lib/i18n';

/**
 * The daily entry: one 1–10 scale ("How good was the day?") and a short note.
 * Days that were logged with the 11 former scales keep them as a read-only
 * archive below; they are never written from here.
 */
export function AssessmentSheet({
  open,
  onClose,
  date,
}: {
  open: boolean;
  onClose: () => void;
  date: string;
}) {
  const t = useT();
  const toast = useToast();
  const existing = useAssessment(date, open);
  const save = useSaveAssessment();
  // `date` is the consumption day (the 03:30 boundary). We surface that
  // explicitly in the subtitle — especially when it differs from the
  // current wall-clock day (e.g. a backdated log at 02:30 that belongs to
  // the previous day) or when the sheet was opened retroactively from the
  // "Trends" tab (any consumption day).
  const today = consumptionToday();
  const isToday = date === today;
  const relative = isToday ? t('date.today') : relativeDays(date);
  const subtitle = t('components.assessmentSheet.subtitle', { date: formatFull(date), when: relative });

  const [rating, setRating] = useState<number | null>(null);
  const [note, setNote] = useState('');
  const [legacy, setLegacy] = useState<Record<string, number>>({});
  const [legacyOpen, setLegacyOpen] = useState(false);
  const initFor = useRef<string | null>(null);

  // Initialise once the sheet opens and the data has loaded.
  useEffect(() => {
    if (!open) {
      initFor.current = null;
      return;
    }
    if (existing.isLoading) return;
    if (initFor.current === date) return;
    initFor.current = date;

    if (existing.data?.exists) {
      setRating(existing.data.rating ?? null);
      setNote(existing.data.note ?? '');
      setLegacy(existing.data.scores ?? {});
    } else {
      // The rating is a judgement about this day, so nothing is carried over
      // from an earlier entry.
      setRating(null);
      setNote('');
      setLegacy({});
    }
    setLegacyOpen(false);
  }, [open, date, existing.isLoading, existing.data]);

  const ratingMetric = dayRatingMetric();
  const legacyMetrics = metricList().filter((m) => typeof legacy[m.key] === 'number');

  const onSave = async () => {
    try {
      await save.mutateAsync({ date, rating, note: note.trim() || null });
      haptics.success();
      toast.show({
        message: t('components.assessmentSheet.savedToast'),
        detail: t('components.assessmentSheet.savedDetail', { date: formatFull(date), rating: rating ?? '–' }),
      });
      onClose();
    } catch (e) {
      haptics.warning();
      toast.show({
        tone: 'warning',
        message: t('components.assessmentSheet.failedToast'),
        detail: (e as Error).message,
      });
    }
  };

  return (
    <Sheet
      open={open}
      onClose={onClose}
      size="md"
      title={
        <span className="flex items-center gap-2">
          <Moon size={20} className="text-accent" />
          {t('components.assessmentSheet.title')}
        </span>
      }
      subtitle={subtitle}
      footer={
        <div className="flex items-center gap-3">
          <div className="flex-1 text-sm text-ink-muted">
            <span className="tabular font-semibold text-ink">{rating ?? '–'}</span>/10
          </div>
          <Button variant="ghost" size="md" onClick={onClose}>
            {t('components.assessmentSheet.later')}
          </Button>
          <Button size="md" icon={<Check size={18} />} loading={save.isPending} onClick={onSave}>
            {t('action.save')}
          </Button>
        </div>
      }
    >
      <p className="text-sm text-ink-muted leading-relaxed mb-4">
        {isToday
          ? t('components.assessmentSheet.promptToday')
          : date < today
            ? t('components.assessmentSheet.promptPast', { when: relative })
            : t('components.assessmentSheet.promptFuture')}
      </p>

      <div>
        <div className="flex items-baseline justify-between gap-3 mb-2">
          <p className="font-sans text-[15px] font-semibold text-ink">{ratingMetric.label}</p>
          <span
            className="font-display text-2xl leading-none tabular"
            style={{ color: rating ? scoreColor(rating, 'positive') : 'rgb(var(--text-faint))' }}
          >
            {rating ?? '–'}
          </span>
        </div>
        <Scale value={rating} onChange={setRating} polarity="positive" ariaLabel={ratingMetric.label} />
        <div className="flex justify-between mt-1.5 px-0.5 text-[11px] text-ink-faint">
          <span>{ratingMetric.lowLabel}</span>
          <span>{ratingMetric.highLabel}</span>
        </div>
      </div>

      <div className="pt-4">
        <TextArea
          placeholder={t('components.assessmentSheet.notePlaceholder')}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          rows={2}
        />
      </div>

      {legacyMetrics.length > 0 && (
        <div className="pt-5">
          <button
            onClick={() => {
              haptics.select();
              setLegacyOpen((v) => !v);
            }}
            className="press w-full flex items-center justify-between gap-3"
            aria-expanded={legacyOpen}
          >
            <span className="text-[13px] font-semibold text-ink-muted">
              {t('components.assessmentSheet.legacyHeading')}
            </span>
            <ChevronDown
              size={16}
              className={cx('text-ink-faint transition-transform', legacyOpen && 'rotate-180')}
            />
          </button>
          {legacyOpen && (
            <div className="mt-2">
              <p className="text-[12px] text-ink-faint leading-snug mb-2">
                {t('components.assessmentSheet.legacyHint')}
              </p>
              <dl className="grid grid-cols-2 gap-x-4 gap-y-1">
                {legacyMetrics.map((m) => (
                  <div key={m.key} className="flex items-baseline justify-between gap-2 text-[13px]">
                    <dt className="text-ink-muted truncate">{m.label}</dt>
                    <dd className="tabular font-semibold" style={{ color: scoreColor(legacy[m.key], m.polarity) }}>
                      {legacy[m.key]}
                    </dd>
                  </div>
                ))}
              </dl>
            </div>
          )}
        </div>
      )}
    </Sheet>
  );
}
