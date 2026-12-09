import { useState } from 'react';
import type { FormEvent } from 'react';
import styles from './PasswordConfirmForm.module.scss';

interface PasswordConfirmFormProps {
  title: string;
  /** What goes, and what stays. */
  description: string;
  /** A way to keep a copy first, offered above the password. */
  keepCopy: { label: string; onClick: () => void };
  /** Ticked as a second, deliberate step after typing the password. */
  checkLabel: string;
  submitLabel: string;
  /** Resolves with what to tell the user when it didn't go through; `null` once it did. */
  onConfirm: (password: string) => Promise<string | null>;
  onBack: () => void;
}

/**
 * The strong confirmation for what can't easily be undone: the current password, so a device left
 * signed in can't do it, and a checkbox, so a stray tap can't either.
 */
export function PasswordConfirmForm({
  title,
  description,
  keepCopy,
  checkLabel,
  submitLabel,
  onConfirm,
  onBack,
}: PasswordConfirmFormProps) {
  const [password, setPassword] = useState('');
  const [confirmed, setConfirmed] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setBusy(true);
    const problem = await onConfirm(password);
    setBusy(false);
    setError(problem);
  };

  return (
    <form onSubmit={handleSubmit}>
      <h2 className={styles.title}>{title}</h2>
      <div className={styles.sub}>{description}</div>

      <button type="button" className={styles.outline} onClick={keepCopy.onClick}>
        {keepCopy.label}
      </button>

      <div className={styles.field}>
        <label htmlFor="confirm-password">Passwort</label>
        <input
          id="confirm-password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          required
        />
      </div>

      <label className={styles.checkRow}>
        <input
          type="checkbox"
          checked={confirmed}
          onChange={(e) => setConfirmed(e.target.checked)}
        />
        <span>{checkLabel}</span>
      </label>

      {error && <div className={styles.error}>{error}</div>}

      <button
        type="submit"
        className={styles.dangerSolid}
        disabled={busy || !confirmed || !password}
      >
        {submitLabel}
      </button>
      <button type="button" className={styles.ghost} onClick={onBack}>
        Zurück
      </button>
    </form>
  );
}
