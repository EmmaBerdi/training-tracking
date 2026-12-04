import { useEffect, useRef, useState } from 'react';
import {
  createCalendarFeed,
  getCalendarFeed,
  revokeCalendarFeed,
  type CalendarFeed,
} from '../../api/account';
import { formatInstant } from '../../utils/date';
import styles from './CalendarFeedSheet.module.scss';

interface CalendarFeedSheetProps {
  onClose: () => void;
}

export function CalendarFeedSheet({ onClose }: CalendarFeedSheetProps) {
  // `undefined` while loading, `null` when there is no feed or it couldn't be loaded.
  const [feed, setFeed] = useState<CalendarFeed | null | undefined>(undefined);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [copied, setCopied] = useState(false);
  const linkRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    let cancelled = false;
    getCalendarFeed().then((result) => {
      if (cancelled) return;
      if (result === 'failed') {
        setFeed(null);
        setError('Abo konnte nicht geladen werden — Backend erreichbar?');
      } else setFeed(result);
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const create = async () => {
    setError(null);
    setBusy(true);
    const result = await createCalendarFeed();
    setBusy(false);
    if (result) {
      setFeed(result);
      setCopied(false);
    } else setError('Link erstellen fehlgeschlagen — Backend erreichbar?');
  };

  const revoke = async () => {
    setError(null);
    setBusy(true);
    const ok = await revokeCalendarFeed();
    setBusy(false);
    if (ok) setFeed(null);
    else setError('Abo beenden fehlgeschlagen — Backend erreichbar?');
  };

  const copy = async () => {
    if (!feed?.url) return;
    try {
      await navigator.clipboard.writeText(feed.url);
      setCopied(true);
    } catch {
      // No clipboard access (an http dev server, an old browser): select it for a manual copy.
      linkRef.current?.select();
    }
  };

  return (
    <div>
      <h2 className={styles.title}>Kalender abonnieren</h2>
      <div className={styles.sub}>
        Füge den Link in deinem Kalender als abonnierten Kalender hinzu — deine geplanten Einheiten
        erscheinen dort und bleiben aktuell.
      </div>

      {feed?.url ? (
        <>
          <div className={styles.field}>
            <label htmlFor="feed-link">Kalender-Link</label>
            <div className={styles.linkRow}>
              <input
                id="feed-link"
                ref={linkRef}
                type="text"
                readOnly
                value={feed.url}
                onFocus={(e) => e.target.select()}
              />
              <button type="button" className={styles.copy} onClick={copy}>
                {copied ? 'Kopiert' : 'Kopieren'}
              </button>
            </div>
          </div>
          <div className={styles.hint}>
            Er wird nur jetzt angezeigt. Wer ihn hat, sieht deine Termine — gib ihn nicht weiter.
          </div>
        </>
      ) : (
        feed && (
          <div className={styles.hint}>
            Abo aktiv seit {formatInstant(feed.createdAt)}. Der Link wird nur beim Erstellen
            angezeigt; ein neuer ersetzt ihn, und du trägst ihn im Kalender neu ein.
          </div>
        )
      )}

      {error && <div className={styles.error}>{error}</div>}

      {feed !== undefined && (
        <button type="button" className={styles.solid} onClick={create} disabled={busy}>
          {feed ? 'Neuen Link erstellen' : 'Link erstellen'}
        </button>
      )}
      {feed && (
        <button type="button" className={styles.ghost} onClick={revoke} disabled={busy}>
          Abo beenden
        </button>
      )}
      <button type="button" className={styles.ghost} onClick={onClose}>
        Fertig
      </button>
    </div>
  );
}
