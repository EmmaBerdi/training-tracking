import { useEffect, useRef, useState } from 'react';
import { TOUR_TARGET } from '../Tour/targets';
import styles from './UserMenu.module.scss';

interface UserMenuProps {
  email: string;
  displayName: string | null;
  onOpenAccount: () => void;
  onReopenIntro: () => void;
  onOpenWhatsNew: () => void;
  onOpenHistory: () => void;
  onOpenCalendarFeed: () => void;
  onExportPlans: () => void;
  onExportData: () => void;
  /** Only given to admins; without it the entry doesn't show. */
  onManageUsers?: () => void;
  onLogout: () => void;
}

export function UserMenu({
  email,
  displayName,
  onOpenAccount,
  onReopenIntro,
  onOpenWhatsNew,
  onOpenHistory,
  onOpenCalendarFeed,
  onExportPlans,
  onExportData,
  onManageUsers,
  onLogout,
}: UserMenuProps) {
  const [open, setOpen] = useState(false);
  const wrapRef = useRef<HTMLDivElement>(null);

  // A popover has no backdrop to tap, so closing has to come from the document itself.
  useEffect(() => {
    if (!open) return;
    const onPointerDown = (e: PointerEvent) => {
      if (!wrapRef.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('pointerdown', onPointerDown);
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [open]);

  const run = (action: () => void) => () => {
    setOpen(false);
    action();
  };

  return (
    <div className={styles.wrap} ref={wrapRef}>
      <button
        type="button"
        className={styles.avatar}
        aria-label="Konto"
        data-tour={TOUR_TARGET.account}
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
      >
        <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
          <circle cx="12" cy="8.5" r="3.75" />
          <path d="M4.5 20.5a7.5 7.5 0 0 1 15 0" />
        </svg>
      </button>

      {open && (
        <div className={styles.menu} role="menu">
          {/* Who is signed in is also the way to their account, as on most sites. */}
          <button
            type="button"
            role="menuitem"
            className={styles.identity}
            aria-label={`Konto: ${displayName ?? email}`}
            onClick={run(onOpenAccount)}
          >
            <span className={styles.identityText}>
              {displayName && <span className={styles.name}>{displayName}</span>}
              <span className={styles.email}>{email}</span>
            </span>
            <span className={styles.chevron} aria-hidden="true">
              ›
            </span>
          </button>
          <div className={styles.divider} role="separator" />
          <button
            type="button"
            role="menuitem"
            className={styles.item}
            onClick={run(onOpenHistory)}
          >
            Verlauf
          </button>
          <button
            type="button"
            role="menuitem"
            className={styles.item}
            onClick={run(onOpenCalendarFeed)}
          >
            Kalender abonnieren
          </button>
          <button
            type="button"
            role="menuitem"
            className={styles.item}
            onClick={run(onExportPlans)}
          >
            Pläne als PDF
          </button>
          <button type="button" role="menuitem" className={styles.item} onClick={run(onExportData)}>
            Daten exportieren
          </button>
          {onManageUsers && (
            <button
              type="button"
              role="menuitem"
              className={styles.item}
              onClick={run(onManageUsers)}
            >
              Benutzer verwalten
            </button>
          )}
          <div className={styles.divider} role="separator" />
          <button
            type="button"
            role="menuitem"
            className={styles.item}
            onClick={run(onReopenIntro)}
          >
            Einführung
          </button>
          <button
            type="button"
            role="menuitem"
            className={styles.item}
            onClick={run(onOpenWhatsNew)}
          >
            Neuigkeiten
          </button>
          <div className={styles.divider} role="separator" />
          <button type="button" role="menuitem" className={styles.item} onClick={run(onLogout)}>
            Abmelden
          </button>
          {import.meta.env.VITE_APP_VERSION && (
            <>
              <div className={styles.divider} role="separator" />
              <div className={styles.version}>Version {import.meta.env.VITE_APP_VERSION}</div>
            </>
          )}
        </div>
      )}
    </div>
  );
}
