/**
 * English counterpart of `./components.ts`. Key coverage is enforced by the
 * `Messages` annotation in `../index.ts` — a missing key is a compile error,
 * not a silent German fallback.
 */
export const components = {
  // ── bottom navigation ──
  // Nav labels reuse the existing `nav.*` keys from the common catalog.

  // ── AppShell / PageHeader ──
  // These components take raw ReactNode props; no user-visible strings.

  // ── TrendChart empty state ──
  'components.trendChart.empty': 'no data',

  // ── SentDreamsLog (dream delivery log) ──
  'components.sentDreams.title': 'Sent dreams',
  'components.sentDreams.subtitle':
    'Each night the app dreams and delivers the dream straight to WhatsApp — this is the delivery log.',
  'components.sentDreams.loadError': 'The delivery log could not be loaded.',
  'components.sentDreams.empty':
    'No dreams sent yet. Tonight at 04:20 the app will dream and send the dream straight to WhatsApp.',
  'components.sentDreams.voiceFailed': 'Voice note failed',
  'components.sentDreams.retry': 'Resend',
  'components.sentDreams.resent': 'Resent',
  'components.sentDreams.resendFailed': 'Resend failed',

  // status pills (kept short) — also used by SentDreamDrawer
  'components.delivery.status.sent': 'Sent',
  'components.delivery.status.failed': 'Failed',
  'components.delivery.status.abandoned': 'Abandoned',
  'components.delivery.status.pending': 'Pending',

  // ── SentDreamDrawer (slide-in dream detail) ──
  'components.sentDreamDrawer.aria': 'Dream {date}',
  'components.sentDreamDrawer.noDream': 'No dream saved.',
  'components.sentDreamDrawer.meta.delivery': 'Delivery',
  'components.sentDreamDrawer.meta.channel': 'Channel',
  'components.sentDreamDrawer.meta.channelFallback': 'WhatsApp',
  'components.sentDreamDrawer.meta.recipient': 'Recipient',
  'components.sentDreamDrawer.meta.attempts': 'Attempts',
  'components.sentDreamDrawer.meta.voice': 'Voice note',
  'components.sentDreamDrawer.voice.failed': 'failed',
  'components.sentDreamDrawer.voice.sent': 'sent',
  'components.sentDreamDrawer.meta.sentAt': 'Sent',

  // ── AssessmentSheet (day rating + short note) ──
  'components.assessmentSheet.title': 'Daily assessment',
  'components.assessmentSheet.subtitle': '{date} · {when}',
  'components.assessmentSheet.later': 'Later',
  'components.assessmentSheet.savedToast': 'Daily assessment saved',
  'components.assessmentSheet.savedDetail': '{date} · {rating}/10',
  'components.assessmentSheet.failedToast': 'Save failed',
  'components.assessmentSheet.promptToday':
    'Night medication is logged. How good was today? Scale 1–10.',
  'components.assessmentSheet.promptPast': 'Add or adjust the rating for {when}. Scale 1–10.',
  'components.assessmentSheet.promptFuture': 'Plan the rating for the upcoming consumption day. Scale 1–10.',
  'components.assessmentSheet.notePlaceholder': 'Short note for the day (optional) …',
  'components.assessmentSheet.legacyHeading': 'Legacy scales (archive)',
  'components.assessmentSheet.legacyHint':
    'These 11 scales are no longer collected. The values of this day are kept.',

  // ── EffectCheckinSheet (effect check-in) ──
  'components.effectCheckin.title': 'Effect check-in',
  'components.effectCheckin.takenAtSuffix': 'taken',
  'components.effectCheckin.prompt': 'How strong is the effect right now?',
  'components.effectCheckin.strengthLabel': 'Effect strength',
  'components.effectCheckin.strengthLow': '1 = none',
  'components.effectCheckin.strengthHigh': '10 = very strong',
  'components.effectCheckin.noteLabel': 'What do you feel?',
  'components.effectCheckin.notePlaceholder': 'Note on how you feel (optional) …',
  'components.effectCheckin.nextLabel': 'Next reminder',
  'components.effectCheckin.nextNone': 'No more',
  'components.effectCheckin.nextLater': 'Ask again later',
  'components.effectCheckin.inMinutes': 'in {minutes} min',
  'components.effectCheckin.later': 'Later',
  'components.effectCheckin.savedToast': 'Effect check-in saved',
  'components.effectCheckin.nextToast': 'Next reminder at {time}',
  'components.effectCheckin.failedToast': 'Saving failed',
} as const;
