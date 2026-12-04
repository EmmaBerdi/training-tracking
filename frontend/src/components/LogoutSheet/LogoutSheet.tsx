import { useState } from 'react';
import type { FormEvent } from 'react';
import { logoutAll } from '../../api/account';
import styles from './LogoutSheet.module.scss';

interface LogoutSheetProps {
  /** `everywhere` once the server has ended the account's other sessions too. */
  onLogout: (everywhere: boolean) => void;
  onClose: () => void;
}

export function LogoutSheet({ onLogout, onClose }: LogoutSheetProps) {
  const [everywhere, setEverywhere] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // Stays signed in when the server didn't confirm: signing out here alone would look done while
  // the other devices keep their sessions.
  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!everywhere) {
      onLogout(false);
      return;
    }
    setError(null);
    setBusy(true);
    const ok = await logoutAll();
    setBusy(false);
    if (ok) onLogout(true);
    else setError('Abmelden auf allen Geräten fehlgeschlagen — Verbindung prüfen.');
  };

  return (
    <form onSubmit={handleSubmit}>
      <h2 className={styles.title}>Abmelden</h2>
      <div className={styles.sub}>Willst du dich wirklich abmelden?</div>

      <label className={styles.checkRow}>
        <input
          type="checkbox"
          checked={everywhere}
          onChange={(e) => setEverywhere(e.target.checked)}
        />
        <span>Überall abmelden — auch auf allen anderen Geräten</span>
      </label>

      {error && <div className={styles.error}>{error}</div>}

      <button type="submit" className={styles.dangerSolid} disabled={busy}>
        Abmelden
      </button>
      <button type="button" className={styles.ghost} onClick={onClose}>
        Abbrechen
      </button>
    </form>
  );
}
