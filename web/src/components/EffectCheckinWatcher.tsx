import { useEffect, useRef, useState } from 'react';
import { Capacitor } from '@capacitor/core';
import { App } from '@capacitor/app';
import { EffectCheckinSheet } from './EffectCheckinSheet';
import { api } from '../lib/api';
import { syncEffectCheckinNotifications } from '../lib/effectCheckins';
import { useDueEffectCheckins, useEffectCheckins } from '../lib/queries';
import type { EffectCheckin } from '../lib/types';

/**
 * Shows an effect check-in as soon as it is due, wherever the user is in the
 * app, and opens the one a tap on the Android notification points at
 * (`mediary://checkin/<id>`). "Later" postpones it for this session; the
 * pending reminders are also handed to the native side for notifications.
 */
export function EffectCheckinWatcher() {
  const { data: due } = useDueEffectCheckins();
  const { data: pending } = useEffectCheckins('pending');
  const [active, setActive] = useState<EffectCheckin | null>(null);
  const dismissed = useRef(new Set<number>());

  useEffect(() => {
    if (pending) void syncEffectCheckinNotifications(pending.checkins);
  }, [pending]);

  useEffect(() => {
    if (active) return;
    const next = due?.checkins.find((c) => !dismissed.current.has(c.id));
    if (next) setActive(next);
  }, [due, active]);

  useEffect(() => {
    if (!Capacitor.isNativePlatform()) return;
    const open = (url: string | undefined) => {
      const match = /^mediary:\/\/checkin\/(\d+)/.exec(url ?? '');
      if (!match) return;
      const id = Number(match[1]);
      void api.effectCheckins
        .get(id)
        .then(({ checkin }) => {
          if (checkin.status !== 'pending') return;
          dismissed.current.delete(id);
          setActive(checkin);
        })
        .catch(() => undefined);
    };
    void App.getLaunchUrl().then((result) => open(result?.url));
    const subscription = App.addListener('appUrlOpen', (event) => open(event.url));
    return () => {
      void subscription.then((handle) => handle.remove());
    };
  }, []);

  return (
    <EffectCheckinSheet
      checkin={active}
      onClose={() => {
        if (active) dismissed.current.add(active.id);
        setActive(null);
      }}
    />
  );
}
