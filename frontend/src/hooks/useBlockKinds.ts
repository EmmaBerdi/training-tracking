import { useCallback, useEffect, useState } from 'react';
import type { BlockKind, BlockKindInput } from '../types';
import { deleteBlockKind, loadBlockKinds, saveBlockKind } from '../api/blockKinds';
import { loadKept } from '../api/offlineStore';

/**
 * The shared block kinds and the user's own. Each change waits for the backend and is saved at once,
 * not with the plan: every plan already shows a renamed or recoloured kind the new way.
 */
export function useBlockKinds(notify: (message: string) => void, userId: string) {
  const [kinds, setKinds] = useState<BlockKind[]>([]);

  // `notify` is stable and the account doesn't change while this is mounted, so this loads once.
  useEffect(() => {
    let cancelled = false;
    (async () => {
      const data = await loadKept(userId, 'blockKinds', loadBlockKinds);
      if (cancelled) return;
      if (data) setKinds(data);
      else notify('Blockarten konnten nicht geladen werden');
    })();
    return () => {
      cancelled = true;
    };
  }, [notify, userId]);

  /** The refusals the form explains itself come back as they are; others get a toast. */
  const saveKind = useCallback(
    async (input: BlockKindInput, id?: string) => {
      const result = await saveBlockKind(input, id);
      if (result === 'failed') notify('Blockart konnte nicht gespeichert werden');
      if (typeof result !== 'string') {
        setKinds((prev) =>
          id == null ? [...prev, result] : prev.map((k) => (k.id === id ? result : k)),
        );
      }
      return result;
    },
    [notify],
  );

  const removeKind = useCallback(
    async (id: string) => {
      const result = await deleteBlockKind(id);
      if (result === 'failed') notify('Blockart konnte nicht gelöscht werden');
      if (result === 'ok') setKinds((prev) => prev.filter((k) => k.id !== id));
      return result;
    },
    [notify],
  );

  return { kinds, saveKind, removeKind };
}
