import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Loader2, LogIn, LogOut, ShieldCheck } from 'lucide-react';
import { Button } from './ui/Button';
import { useToast } from './Toaster';
import { accessLogin, accessLogout, accessStatus, type AccessAuthStatus } from '../lib/accessAuth';
import { getApiBase } from '../lib/api';
import { haptics } from '../lib/haptics';
import { useT } from '../lib/i18n';

/**
 * Cloudflare Access sign-in for the Android app: opens the browser, stores
 * the token natively, and from then on every request (app and widgets)
 * carries it. Rendered only on native platforms.
 */
export function AccessAuthPanel() {
  const t = useT();
  const toast = useToast();
  const qc = useQueryClient();
  const [status, setStatus] = useState<AccessAuthStatus | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let alive = true;
    void accessStatus().then((s) => {
      if (alive) setStatus(s);
    });
    return () => {
      alive = false;
    };
  }, []);

  const signIn = async () => {
    const apiBase = getApiBase();
    if (!apiBase) {
      toast.show({ tone: 'warning', message: t('settings.access.noServer') });
      return;
    }
    setBusy(true);
    try {
      const next = await accessLogin(apiBase);
      setStatus(next);
      qc.invalidateQueries();
      haptics.success();
      toast.show({ message: t('settings.access.signedInToast') });
    } catch (e) {
      const code = (e as Error).message;
      haptics.warning();
      if (code === 'cancelled') toast.show({ message: t('settings.access.cancelled') });
      else toast.show({ tone: 'warning', message: t('settings.access.failed'), detail: code });
    } finally {
      setBusy(false);
    }
  };

  const signOut = async () => {
    setBusy(true);
    try {
      await accessLogout();
      setStatus({ signedIn: false });
      qc.invalidateQueries();
      toast.show({ message: t('settings.access.signedOutToast') });
    } finally {
      setBusy(false);
    }
  };

  const signedIn = status?.signedIn === true;
  const expires = status?.expiresAt ? new Date(status.expiresAt).toLocaleString() : null;

  return (
    <div className="pt-3 border-t border-line/60 space-y-2.5">
      <div className="flex items-center gap-2.5 text-ink-muted">
        <ShieldCheck size={18} />
        <p className="text-sm">{t('settings.access.heading')}</p>
      </div>
      <p className="text-xs text-ink-faint leading-relaxed">
        {signedIn
          ? t('settings.access.signedInAs', { email: status?.email ?? '—' })
          : t('settings.access.hint')}
        {signedIn && expires ? ` · ${t('settings.access.expires', { date: expires })}` : ''}
      </p>
      {signedIn ? (
        <Button variant="soft" size="sm" icon={<LogOut size={16} />} onClick={signOut} disabled={busy}>
          {t('settings.access.signOut')}
        </Button>
      ) : (
        <Button
          variant="soft"
          size="sm"
          icon={busy ? <Loader2 size={16} className="animate-spin" /> : <LogIn size={16} />}
          onClick={signIn}
          disabled={busy}
        >
          {busy ? t('settings.access.signingIn') : t('settings.access.signIn')}
        </Button>
      )}
    </div>
  );
}
