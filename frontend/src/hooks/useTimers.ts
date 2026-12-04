import { useCallback, useEffect, useState } from 'react';
import type { IntervalTimer, IntervalTimerInput } from '../types';
import { createTimer, deleteTimer, loadTimers, updateTimer } from '../api/timers';
import { loadKept } from '../api/offlineStore';

/** The user's interval timers. Each change waits for the backend, which assigns ids and checks ranges. */
export function useTimers(notify: (message: string) => void, userId: string) {
  const [timers, setTimers] = useState<IntervalTimer[]>([]);

  // `notify` is stable and the account doesn't change while this is mounted, so this loads once.
  useEffect(() => {
    let cancelled = false;
    (async () => {
      const data = await loadKept(userId, 'timers', loadTimers);
      if (cancelled) return;
      if (data) setTimers(data);
      else notify('Timer konnten nicht geladen werden');
    })();
    return () => {
      cancelled = true;
    };
  }, [notify, userId]);

  const addTimer = useCallback(
    async (input: IntervalTimerInput) => {
      const created = await createTimer(input);
      if (!created) {
        notify('Timer konnte nicht angelegt werden');
        return null;
      }
      setTimers((prev) => [...prev, created]);
      return created;
    },
    [notify],
  );

  const saveTimer = useCallback(
    async (id: string, input: IntervalTimerInput) => {
      const updated = await updateTimer(id, input);
      if (!updated) {
        notify('Timer konnte nicht gespeichert werden');
        return null;
      }
      setTimers((prev) => prev.map((t) => (t.id === id ? updated : t)));
      return updated;
    },
    [notify],
  );

  const removeTimer = useCallback(
    async (id: string) => {
      if (!(await deleteTimer(id))) {
        notify('Timer konnte nicht gelöscht werden');
        return false;
      }
      setTimers((prev) => prev.filter((t) => t.id !== id));
      return true;
    },
    [notify],
  );

  return { timers, addTimer, saveTimer, removeTimer };
}
