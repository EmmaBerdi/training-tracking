import { useState } from 'react';
import type { FormEvent } from 'react';
import { changeDisplayName } from '../../api/account';
import { MAX_LEN } from '../../data/constants';
import { ChangeEmailForm } from '../ChangeEmailForm/ChangeEmailForm';
import { ChangePasswordForm } from '../ChangePasswordForm/ChangePasswordForm';
import { DeleteAccountForm } from '../DeleteAccountForm/DeleteAccountForm';
import { ResetDataForm } from '../ResetDataForm/ResetDataForm';
import { SessionsForm } from '../SessionsForm/SessionsForm';
import styles from './AccountSheet.module.scss';

interface AccountSheetProps {
  email: string;
  displayName: string | null;
  /** Called with the name as the server stored it; `null` once removed. */
  onNameChanged: (displayName: string | null) => void;
  onEmailChanged: (email: string) => void;
  /** Every session, this one too, has ended. */
  onPasswordChanged: () => void;
  /** Resolves once every edit made on this device has reached the server. */
  settled: () => Promise<boolean>;
  onExportPlans: () => void;
  onExportData: () => void;
  /** Everything the account trained with is gone on the server. */
  onReset: () => void;
  /** The account is locked for deletion and every session has ended. */
  onDeleted: () => void;
  onClose: () => void;
}

/** The overview, or one of the forms opened from it. */
type View = 'overview' | 'email' | 'password' | 'sessions' | 'reset' | 'delete';

/**
 * The user's own account: the name edited in place; address, password, signed-in devices,
 * deleting its data and deleting the account on a form each.
 */
export function AccountSheet({
  email,
  displayName,
  onNameChanged,
  onEmailChanged,
  onPasswordChanged,
  settled,
  onExportPlans,
  onExportData,
  onReset,
  onDeleted,
  onClose,
}: AccountSheetProps) {
  const [view, setView] = useState<View>('overview');
  const [name, setName] = useState(displayName ?? '');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const changed = name.trim() !== (displayName ?? '');

  const showOverview = () => setView('overview');

  if (view === 'email') {
    return (
      <ChangeEmailForm
        currentEmail={email}
        onChanged={(next) => {
          onEmailChanged(next);
          showOverview();
        }}
        onBack={showOverview}
      />
    );
  }

  if (view === 'password') {
    return <ChangePasswordForm onChanged={onPasswordChanged} onBack={showOverview} />;
  }

  if (view === 'sessions') return <SessionsForm onBack={showOverview} />;

  if (view === 'reset') {
    return (
      <ResetDataForm
        settled={settled}
        onExportData={onExportData}
        onReset={onReset}
        onBack={showOverview}
      />
    );
  }

  if (view === 'delete') {
    return (
      <DeleteAccountForm
        settled={settled}
        onExportPlans={onExportPlans}
        onDeleted={onDeleted}
        onBack={showOverview}
      />
    );
  }

  const saveName = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setBusy(true);
    const result = await changeDisplayName(name);
    setBusy(false);
    if (result === 'failed') {
      setError('Speichern fehlgeschlagen — Backend erreichbar?');
      return;
    }
    setName(result ?? '');
    onNameChanged(result);
  };

  return (
    <div>
      <h2 className={styles.title}>Konto</h2>

      <h3 className={styles.section}>Profil</h3>
      <form onSubmit={saveName}>
        <div className={styles.field}>
          <label htmlFor="account-name">Name</label>
          <div className={styles.nameRow}>
            <input
              id="account-name"
              autoComplete="name"
              maxLength={MAX_LEN.account}
              placeholder="Optional"
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
            {changed && (
              <button type="submit" className={styles.save} disabled={busy}>
                Sichern
              </button>
            )}
          </div>
        </div>
        {error && <div className={styles.error}>{error}</div>}
      </form>

      <h3 className={styles.section}>Anmeldung</h3>
      <button type="button" className={styles.row} onClick={() => setView('email')}>
        <span className={styles.rowText}>
          <span className={styles.rowLabel}>E-Mail-Adresse</span>
          <span className={styles.rowValue}>{email}</span>
        </span>
        <span className={styles.chevron} aria-hidden="true">
          ›
        </span>
      </button>
      <button type="button" className={styles.row} onClick={() => setView('password')}>
        <span className={styles.rowText}>
          <span className={styles.rowLabel}>Passwort ändern</span>
          <span className={styles.rowValue}>Danach wirst du überall abgemeldet.</span>
        </span>
        <span className={styles.chevron} aria-hidden="true">
          ›
        </span>
      </button>
      <button type="button" className={styles.row} onClick={() => setView('sessions')}>
        <span className={styles.rowText}>
          <span className={styles.rowLabel}>Angemeldete Geräte</span>
          <span className={styles.rowValue}>
            Sehen, wo du angemeldet bist, und Geräte abmelden.
          </span>
        </span>
        <span className={styles.chevron} aria-hidden="true">
          ›
        </span>
      </button>

      <h3 className={styles.section}>Konto</h3>
      <button type="button" className={styles.row} onClick={() => setView('reset')}>
        <span className={styles.rowText}>
          <span className={`${styles.rowLabel} ${styles.danger}`}>Alle Daten löschen</span>
          <span className={styles.rowValue}>Neu anfangen: sofort, das Konto bleibt.</span>
        </span>
        <span className={styles.chevron} aria-hidden="true">
          ›
        </span>
      </button>
      <button type="button" className={styles.row} onClick={() => setView('delete')}>
        <span className={styles.rowText}>
          <span className={`${styles.rowLabel} ${styles.danger}`}>Konto löschen</span>
          <span className={styles.rowValue}>Mit allen Daten, nach 7 Tagen endgültig.</span>
        </span>
        <span className={styles.chevron} aria-hidden="true">
          ›
        </span>
      </button>

      <button type="button" className={styles.ghost} onClick={onClose}>
        Schließen
      </button>
    </div>
  );
}
