import styles from './EmptyTraining.module.scss';

interface EmptyTrainingProps {
  /** Nothing planned this month vs. no plans in the account at all — different next step. */
  hasPlans: boolean;
  monthLabel: string;
  onOpenCalendar: () => void;
  onAddPlan: () => void;
  /**
   * Picks a plan for today; absent without plans or outside the current month. Given, this view is
   * today's free tab, so picking a training leads.
   */
  onPlanToday?: () => void;
}

export function EmptyTraining({
  hasPlans,
  monthLabel,
  onOpenCalendar,
  onAddPlan,
  onPlanToday,
}: EmptyTrainingProps) {
  if (onPlanToday) {
    return (
      <div className={styles.empty}>
        <div className={styles.icon} aria-hidden="true">
          ⌇
        </div>
        <h2 className={styles.title}>Heute ist nichts geplant</h2>
        <p className={styles.text}>
          Spontan trainieren? Wähle einen Plan, und er steht für heute im Protokoll.
        </p>
        <button type="button" className={styles.solid} onClick={onPlanToday}>
          Training wählen
        </button>
        <button type="button" className={styles.ghost} onClick={onOpenCalendar}>
          Zum Kalender
        </button>
      </div>
    );
  }

  return (
    <div className={styles.empty}>
      <div className={styles.icon} aria-hidden="true">
        ⌇
      </div>
      <h2 className={styles.title}>
        {hasPlans ? `Nichts geplant im ${monthLabel}` : 'Noch kein Training angelegt'}
      </h2>
      <p className={styles.text}>
        {hasPlans
          ? 'Im Kalender einen Tag antippen, um ein Training einzuplanen — danach erscheint es hier.'
          : 'Plane im Kalender, was du trainieren willst. Für Kraft-Trainings kannst du zusätzlich einen Plan mit Übungen anlegen.'}
      </p>
      <button type="button" className={styles.solid} onClick={onOpenCalendar}>
        Zum Kalender
      </button>
      <button type="button" className={styles.ghost} onClick={onAddPlan}>
        Plan mit Übungen anlegen
      </button>
    </div>
  );
}
