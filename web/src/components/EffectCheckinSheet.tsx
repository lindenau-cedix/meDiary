import { useEffect, useState } from 'react';
import { BellRing, Check } from 'lucide-react';
import { Sheet } from './ui/Sheet';
import { Button } from './ui/Button';
import { TextArea } from './ui/inputs';
import { useToast } from './Toaster';
import { cx } from '../lib/cx';
import { haptics } from '../lib/haptics';
import { useT } from '../lib/i18n';
import { useEffectCheckinMutations } from '../lib/queries';
import { REMINDER_CHOICES, minutesFromNow } from '../lib/effectCheckins';
import type { EffectCheckin } from '../lib/types';

/**
 * The effect check-in: how strong is the effect right now (1–10), what do you
 * feel, and when — if at all — should the next reminder come.
 */
export function EffectCheckinSheet({
  checkin,
  onClose,
}: {
  checkin: EffectCheckin | null;
  onClose: () => void;
}) {
  const t = useT();
  const toast = useToast();
  const { answer } = useEffectCheckinMutations();
  const [strength, setStrength] = useState<number | null>(null);
  const [note, setNote] = useState('');
  const [nextMode, setNextMode] = useState<'none' | 'later'>('none');
  const [nextAt, setNextAt] = useState(() => minutesFromNow(60));

  useEffect(() => {
    if (!checkin) return;
    setStrength(null);
    setNote('');
    setNextMode('none');
    setNextAt(minutesFromNow(60));
  }, [checkin?.id]);

  const onSave = async () => {
    if (!checkin || strength == null) return;
    try {
      const res = await answer.mutateAsync({
        id: checkin.id,
        strength,
        note: note.trim() || null,
        nextDueAt: nextMode === 'later' ? nextAt : null,
      });
      haptics.success();
      toast.show({
        message: t('components.effectCheckin.savedToast'),
        detail: res.next ? t('components.effectCheckin.nextToast', { time: res.next.dueAt.slice(11, 16) }) : undefined,
      });
      onClose();
    } catch (e) {
      haptics.warning();
      toast.show({
        tone: 'warning',
        message: t('components.effectCheckin.failedToast'),
        detail: (e as Error).message,
      });
    }
  };

  return (
    <Sheet
      open={!!checkin}
      onClose={onClose}
      size="md"
      title={
        <span className="flex items-center gap-2">
          <BellRing size={20} className="text-accent" />
          {t('components.effectCheckin.title')}
        </span>
      }
      subtitle={
        checkin
          ? `${checkin.substanceName}${checkin.amount ? ` · ${checkin.amount}` : ''} · ${checkin.takenAt.slice(11, 16)} ${t('components.effectCheckin.takenAtSuffix')}`
          : undefined
      }
      footer={
        <div className="flex items-center gap-3">
          <div className="flex-1 text-sm text-ink-muted">
            <span className="tabular font-semibold text-ink">{strength ?? '–'}</span>/10
          </div>
          <Button variant="ghost" size="md" onClick={onClose}>
            {t('components.effectCheckin.later')}
          </Button>
          <Button
            size="md"
            icon={<Check size={18} />}
            loading={answer.isPending}
            disabled={strength == null}
            onClick={onSave}
          >
            {t('action.save')}
          </Button>
        </div>
      }
    >
      {checkin && (
        <div className="space-y-5">
          <p className="text-sm text-ink-muted leading-relaxed">{t('components.effectCheckin.prompt')}</p>

          <div>
            <p className="text-[13px] font-medium text-ink-muted mb-2">
              {t('components.effectCheckin.strengthLabel')}
            </p>
            <div
              className="grid grid-cols-10 gap-1.5"
              role="radiogroup"
              aria-label={t('components.effectCheckin.strengthLabel')}
            >
              {Array.from({ length: 10 }, (_, i) => i + 1).map((n) => (
                <button
                  key={n}
                  type="button"
                  role="radio"
                  aria-checked={strength === n}
                  onClick={() => {
                    setStrength(n);
                    haptics.select();
                  }}
                  className={cx(
                    'press h-11 rounded-xl text-sm font-semibold tabular ring-1 transition-colors',
                    strength === n
                      ? 'bg-primary text-primary-fg ring-primary'
                      : 'bg-surface2 text-ink ring-line hover:bg-line/60',
                  )}
                >
                  {n}
                </button>
              ))}
            </div>
            <div className="flex justify-between text-[11px] text-ink-faint mt-1">
              <span>{t('components.effectCheckin.strengthLow')}</span>
              <span>{t('components.effectCheckin.strengthHigh')}</span>
            </div>
          </div>

          <div>
            <p className="text-[13px] font-medium text-ink-muted mb-2">
              {t('components.effectCheckin.noteLabel')}
            </p>
            <TextArea
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder={t('components.effectCheckin.notePlaceholder')}
              rows={3}
            />
          </div>

          <div className="space-y-2">
            <p className="text-[13px] font-medium text-ink-muted">{t('components.effectCheckin.nextLabel')}</p>
            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => setNextMode('none')}
                className={cx(
                  'press rounded-2xl px-3 h-11 text-sm font-medium ring-1 text-left',
                  nextMode === 'none'
                    ? 'bg-primary-soft text-primary ring-primary/40'
                    : 'bg-surface2 text-ink ring-line',
                )}
              >
                {t('components.effectCheckin.nextNone')}
              </button>
              <button
                type="button"
                onClick={() => setNextMode('later')}
                className={cx(
                  'press rounded-2xl px-3 h-11 text-sm font-medium ring-1 text-left',
                  nextMode === 'later'
                    ? 'bg-primary-soft text-primary ring-primary/40'
                    : 'bg-surface2 text-ink ring-line',
                )}
              >
                {t('components.effectCheckin.nextLater')}
              </button>
            </div>
            {nextMode === 'later' && (
              <div className="space-y-2 pt-1">
                <div className="flex flex-wrap gap-1.5">
                  {REMINDER_CHOICES.map((m) => (
                    <button
                      key={m}
                      type="button"
                      onClick={() => setNextAt(minutesFromNow(m))}
                      className="press rounded-xl bg-surface2 px-3 h-9 text-xs font-semibold text-ink-muted hover:text-ink ring-1 ring-line"
                    >
                      {t('components.effectCheckin.inMinutes', { minutes: m })}
                    </button>
                  ))}
                </div>
                <input
                  type="datetime-local"
                  value={nextAt}
                  onChange={(e) => setNextAt(e.target.value)}
                  aria-label={t('components.effectCheckin.nextLabel')}
                  className="w-full bg-surface2 text-ink rounded-2xl px-4 h-12 ring-1 ring-line focus:outline-none focus:ring-2 focus:ring-primary/55 tabular"
                />
              </div>
            )}
          </div>
        </div>
      )}
    </Sheet>
  );
}
