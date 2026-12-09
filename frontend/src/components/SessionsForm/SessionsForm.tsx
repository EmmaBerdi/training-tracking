import { useEffect, useState } from 'react';
import { listSessions, revokeSession, type AccountSession } from '../../api/account';
import { formatInstant, formatRecentInstant } from '../../utils/date';
import { describeUserAgent } from '../../utils/userAgent';
import styles from './SessionsForm.module.scss';

interface SessionsFormProps {
  onBack: () => void;
}

/** The devices the account is signed in on; any but this one can be signed out from here. */
export function SessionsForm({ onBack }: SessionsFormProps) {
  const [sessions, setSessions] = useState<AccountSession[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    void listSessions().then((result) => {
      if (cancelled) return;
      if (result) setSessions(result);
      else setError('Geräte konnten nicht geladen werden — Backend erreichbar?');
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const revoke = async (id: string) => {
    setError(null);
    setBusyId(id);
    const ok = await revokeSession(id);
    setBusyId(null);
    if (ok) setSessions((prev) => prev?.filter((s) => s.id !== id) ?? null);
    else setError('Abmelden fehlgeschlagen — Verbindung prüfen.');
  };

  return (
    <div>
      <h2 className={styles.title}>Angemeldete Geräte</h2>
      <div className={styles.sub}>
        Ein abgemeldetes Gerät verliert den Zugang spätestens nach 15 Minuten.
      </div>

      {sessions === null && !error && <div className={styles.empty}>Wird geladen …</div>}
      {sessions?.map((session) => (
        <div key={session.id} className={styles.card}>
          <div className={styles.text}>
            <span className={styles.label}>
              {describeUserAgent(session.userAgent)}
              {session.current && <span className={styles.tag}>Dieses Gerät</span>}
            </span>
            <span className={styles.meta}>
              aktiv {formatRecentInstant(session.lastActiveAt)} · angemeldet seit{' '}
              {formatInstant(session.startedAt)}
            </span>
          </div>
          {!session.current && (
            <button
              type="button"
              className={styles.revoke}
              disabled={busyId !== null}
              onClick={() => void revoke(session.id)}
            >
              Abmelden
            </button>
          )}
        </div>
      ))}

      {error && <div className={styles.error}>{error}</div>}

      <button type="button" className={styles.ghost} onClick={onBack}>
        Zurück
      </button>
    </div>
  );
}
