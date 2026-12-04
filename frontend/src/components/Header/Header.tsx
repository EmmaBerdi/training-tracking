import { Tabs } from '../Tabs/Tabs';
import type { TabItem } from '../Tabs/Tabs';
import type { View } from '../../types';
import { UserMenu } from '../UserMenu/UserMenu';
import styles from './Header.module.scss';

interface HeaderProps {
  monthLabel: string;
  view: View;
  tabItems: TabItem[];
  activeTabId: string | null;
  onSelectTab: (id: string) => void;
  onPrevMonth: () => void;
  onNextMonth: () => void;
  /** Only while editing plans — in log mode the strip follows the calendar, not the plan list. */
  onAddPlan?: () => void;
  /** The timer page, offered next to "+ Plan" for the same reason. */
  onOpenTimers?: () => void;
  userEmail: string;
  onReopenIntro: () => void;
  onOpenWhatsNew: () => void;
  onChangePassword: () => void;
  onChangeEmail: () => void;
  onOpenCalendarFeed: () => void;
  onManageUsers?: () => void;
  /** Edits are kept on the device because they couldn't be sent yet. */
  unsynced: boolean;
  onLogout: () => void;
  onLogoutEverywhere: () => void;
}

export function Header({
  monthLabel,
  view,
  tabItems,
  activeTabId,
  onSelectTab,
  onPrevMonth,
  onNextMonth,
  onAddPlan,
  onOpenTimers,
  userEmail,
  onReopenIntro,
  onOpenWhatsNew,
  onChangePassword,
  onChangeEmail,
  onOpenCalendarFeed,
  onManageUsers,
  unsynced,
  onLogout,
  onLogoutEverywhere,
}: HeaderProps) {
  return (
    <header className={styles.header}>
      <div className={styles.hrow}>
        <div className={styles.eyebrow}>Training</div>
        <div className={styles.datewrap}>
          {view === 'training' && <span className={styles.month}>{monthLabel}</span>}
          {unsynced && (
            <span
              className={styles.unsynced}
              role="status"
              title="Auf dem Gerät gespeichert — wird gesendet, sobald wieder Verbindung besteht"
            >
              Offline
            </span>
          )}
          <UserMenu
            email={userEmail}
            onReopenIntro={onReopenIntro}
            onOpenWhatsNew={onOpenWhatsNew}
            onChangePassword={onChangePassword}
            onChangeEmail={onChangeEmail}
            onOpenCalendarFeed={onOpenCalendarFeed}
            onManageUsers={onManageUsers}
            onLogout={onLogout}
            onLogoutEverywhere={onLogoutEverywhere}
          />
        </div>
      </div>
      {view === 'training' && (
        <Tabs
          items={tabItems}
          activeId={activeTabId}
          onSelect={onSelectTab}
          onPrevMonth={onPrevMonth}
          onNextMonth={onNextMonth}
          onAddPlan={onAddPlan}
          onOpenTimers={onOpenTimers}
        />
      )}
    </header>
  );
}
