import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useAuth } from '../../auth/useAuth';
import {
  AuthError,
  confirmPasswordReset,
  lookupAccountRestore,
  lookupInvitation,
  requestPasswordReset,
  type AccountRestoreInfo,
  type InvitationInfo,
} from '../../auth/authClient';
import { PASSWORD_TOO_LONG, passwordTooLong } from '../../auth/passwordLimit';
import { MAX_LEN } from '../../data/constants';
import { formatInstant } from '../../utils/date';
import { CodeInput } from '../CodeInput/CodeInput';
import styles from './AuthScreen.module.scss';

/**
 * `forgot` asks for the address to mail a code to; `reset` takes that code and the new password.
 * `invite` sets the first password of an account an admin created, from its invitation link;
 * `restore` brings back an account pending deletion under a new password, from the mailed link.
 */
type Mode = 'login' | 'invite' | 'restore' | 'forgot' | 'reset';

const TITLE: Record<Mode, string> = {
  login: 'Anmelden',
  invite: 'Willkommen',
  restore: 'Konto wiederherstellen',
  forgot: 'Passwort vergessen',
  reset: 'Neues Passwort',
};

const SUBMIT: Record<Mode, string> = {
  login: 'Anmelden',
  invite: 'Passwort setzen und anmelden',
  restore: 'Wiederherstellen und anmelden',
  forgot: 'Code senden',
  reset: 'Passwort speichern',
};

interface AuthScreenProps {
  /** From an invitation link: the screen opens in `invite` mode for it. */
  inviteToken?: string;
  /** From the link in the deletion mail: the screen opens in `restore` mode for it. */
  restoreToken?: string;
  /** Leaves the link's mode, once it did its job or was given up on. */
  onLinkDone?: () => void;
}

function initialMode(inviteToken?: string, restoreToken?: string): Mode {
  if (inviteToken) return 'invite';
  return restoreToken ? 'restore' : 'login';
}

export function AuthScreen({ inviteToken, restoreToken, onLinkDone }: AuthScreenProps) {
  const { status, login, acceptInvitation, restoreAccount, notice: logoutNotice } = useAuth();
  const [mode, setMode] = useState<Mode>(() => initialMode(inviteToken, restoreToken));
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [passwordRepeat, setPasswordRepeat] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [code, setCode] = useState('');
  const [invitation, setInvitation] = useState<InvitationInfo | null>(null);
  const [restore, setRestore] = useState<AccountRestoreInfo | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(logoutNotice);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!inviteToken) return;
    let cancelled = false;
    lookupInvitation(inviteToken)
      .then((info) => {
        if (cancelled) return;
        setInvitation(info);
        setEmail(info.email);
        setDisplayName(info.displayName ?? '');
      })
      .catch((err) => {
        if (!cancelled)
          setError(err instanceof AuthError ? err.message : 'Etwas ist schiefgelaufen.');
      });
    return () => {
      cancelled = true;
    };
  }, [inviteToken]);

  useEffect(() => {
    if (!restoreToken) return;
    let cancelled = false;
    lookupAccountRestore(restoreToken)
      .then((info) => {
        if (cancelled) return;
        setRestore(info);
        setEmail(info.email);
      })
      .catch((err) => {
        if (!cancelled)
          setError(err instanceof AuthError ? err.message : 'Etwas ist schiefgelaufen.');
      });
    return () => {
      cancelled = true;
    };
  }, [restoreToken]);

  const switchTo = (next: Mode) => {
    setMode(next);
    setError(null);
    setNotice(null);
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    if ((mode === 'invite' || mode === 'restore') && password !== passwordRepeat) {
      setError('Die Passwörter stimmen nicht überein.');
      return;
    }
    setBusy(true);
    try {
      if (mode === 'login') await login(email, password);
      else if (mode === 'invite' && inviteToken) {
        await acceptInvitation(inviteToken, password, displayName.trim());
        onLinkDone?.();
      } else if (mode === 'restore' && restoreToken) {
        await restoreAccount(restoreToken, password);
        onLinkDone?.();
      } else if (mode === 'forgot') {
        await requestPasswordReset(email);
        switchTo('reset');
      } else {
        await confirmPasswordReset(email, code, password);
        setPassword('');
        setCode('');
        switchTo('login');
        setNotice('Passwort geändert — bitte mit dem neuen Passwort anmelden.');
      }
    } catch (err) {
      setError(err instanceof AuthError ? err.message : 'Etwas ist schiefgelaufen.');
    } finally {
      setBusy(false);
    }
  };

  // Until the lookup answers there is no account to show; if it fails, only the way out is left.
  const linkUnusable = (mode === 'invite' && !invitation) || (mode === 'restore' && !restore);
  const setsNewPassword = mode === 'invite' || mode === 'restore' || mode === 'reset';
  // Only where a password is set: one from before the limit still has to log in.
  const newPasswordTooLong = setsNewPassword && passwordTooLong(password);
  const fromLink = mode === 'invite' || mode === 'restore';

  return (
    <div className={styles.wrap}>
      <div className={styles.eyebrow}>Training</div>
      <h1 className={styles.title}>{TITLE[mode]}</h1>
      {mode === 'invite' && invitation && (
        <p className={styles.sub}>
          Du wurdest zu Training eingeladen. Setz ein Passwort, dann geht&apos;s los.
        </p>
      )}
      {mode === 'restore' && restore && (
        <p className={styles.sub}>
          Dein Konto wird ab dem {formatInstant(restore.deletionDueAt)} gelöscht. Setz ein neues
          Passwort, dann ist es wieder da — wer es gelöscht hat, kennt vielleicht dein altes.
        </p>
      )}
      {mode === 'forgot' && (
        <p className={styles.sub}>
          Wir schicken dir einen Code, mit dem du ein neues Passwort setzt.
        </p>
      )}
      {mode === 'reset' && (
        <>
          <p className={styles.sub}>
            Falls zu {email} ein Konto existiert, ist ein 6-stelliger Code unterwegs. Er ist 15
            Minuten gültig.
          </p>
          <p className={styles.sub}>Keine E-Mail erhalten? Schau auch im Spam-Ordner nach.</p>
        </>
      )}
      {notice && <p className={styles.sub}>{notice}</p>}

      {linkUnusable ? (
        error ? (
          <div className={styles.error}>{error}</div>
        ) : (
          <p className={styles.sub}>
            {mode === 'invite' ? 'Einladung wird geladen …' : 'Konto wird geladen …'}
          </p>
        )
      ) : (
        <form className={styles.form} onSubmit={handleSubmit}>
          <input
            className={styles.input}
            type="email"
            placeholder="E-Mail"
            autoComplete={fromLink ? 'username' : 'email'}
            autoCapitalize="none"
            maxLength={MAX_LEN.account}
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            readOnly={fromLink}
            required
          />
          {mode === 'invite' && (
            <input
              className={styles.input}
              type="text"
              placeholder="Anzeigename (optional)"
              autoComplete="nickname"
              maxLength={MAX_LEN.account}
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
            />
          )}
          {mode === 'reset' && (
            <CodeInput
              className={styles.input}
              placeholder="Code"
              value={code}
              onChange={setCode}
            />
          )}
          {mode !== 'forgot' && (
            <input
              className={styles.input}
              type="password"
              placeholder={mode === 'login' ? 'Passwort' : 'Neues Passwort (mind. 8 Zeichen)'}
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              minLength={mode === 'login' ? undefined : 8}
              required
            />
          )}
          {fromLink && (
            <input
              className={styles.input}
              type="password"
              placeholder="Passwort wiederholen"
              autoComplete="new-password"
              value={passwordRepeat}
              onChange={(e) => setPasswordRepeat(e.target.value)}
              minLength={8}
              required
            />
          )}

          {newPasswordTooLong && <div className={styles.error}>{PASSWORD_TOO_LONG}</div>}
          {error && <div className={styles.error}>{error}</div>}

          <button type="submit" className={styles.solid} disabled={busy || newPasswordTooLong}>
            {SUBMIT[mode]}
          </button>
        </form>
      )}

      {mode === 'login' && (
        <button type="button" className={styles.link} onClick={() => switchTo('forgot')}>
          Passwort vergessen?
        </button>
      )}
      {mode === 'reset' && (
        <button type="button" className={styles.link} onClick={() => switchTo('forgot')}>
          Neuen Code anfordern
        </button>
      )}

      {fromLink ? (
        <button type="button" className={styles.toggle} onClick={onLinkDone}>
          {status === 'authenticated' ? 'Zurück zur App' : 'Zur Anmeldung'}
        </button>
      ) : (
        mode !== 'login' && (
          <button type="button" className={styles.toggle} onClick={() => switchTo('login')}>
            Zurück zur Anmeldung
          </button>
        )
      )}
    </div>
  );
}
