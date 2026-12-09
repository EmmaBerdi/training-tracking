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
  /** Only in log mode: the plan tabs of edit mode don't depend on the month. */
  onPrevMonth?: () => void;
  onNextMonth?: () => void;
  /** Only while editing plans — in log mode the strip follows the calendar, not the plan list. */
  onAddPlan?: () => void;
  /** The timer page, offered next to "+ Plan" for the same reason. */
  onOpenTimers?: () => void;
  userEmail: string;
  userDisplayName: string | null;
  onOpenAccount: () => void;
  onReopenIntro: () => void;
  onOpenWhatsNew: () => void;
  onOpenHistory: () => void;
  onOpenCalendarFeed: () => void;
  onExportPlans: () => void;
  onExportData: () => void;
  onManageUsers?: () => void;
  /** Edits are kept on the device because they couldn't be sent yet. */
  unsynced: boolean;
  onLogout: () => void;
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
  userDisplayName,
  onOpenAccount,
  onReopenIntro,
  onOpenWhatsNew,
  onOpenHistory,
  onOpenCalendarFeed,
  onExportPlans,
  onExportData,
  onManageUsers,
  unsynced,
  onLogout,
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
            displayName={userDisplayName}
            onOpenAccount={onOpenAccount}
            onReopenIntro={onReopenIntro}
            onOpenWhatsNew={onOpenWhatsNew}
            onOpenHistory={onOpenHistory}
            onOpenCalendarFeed={onOpenCalendarFeed}
            onExportPlans={onExportPlans}
            onExportData={onExportData}
            onManageUsers={onManageUsers}
            onLogout={onLogout}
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
