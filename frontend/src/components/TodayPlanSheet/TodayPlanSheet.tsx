import { useState } from 'react';
import type { Day, PlannedSession, SessionType } from '../../types';
import { sessionTypeAccent } from '../../utils/cssVar';
import styles from './TodayPlanSheet.module.scss';

interface TodayPlanSheetProps {
  days: Day[];
  types: SessionType[];
  /** Today's session that is still to do, if any: the one a picked plan may take the place of. */
  planned: PlannedSession | undefined;
  onReplace: (day: Day) => void;
  onAdd: (day: Day) => void;
  onCancel: () => void;
}

/**
 * "Heute anderes Training": any plan, of any type, for today only. With nothing left to do today
 * the plan is simply planned; otherwise it asks whether it replaces today's or comes on top.
 */
export function TodayPlanSheet({
  days,
  types,
  planned,
  onReplace,
  onAdd,
  onCancel,
}: TodayPlanSheetProps) {
  const [picked, setPicked] = useState<Day | null>(null);

  const typeById = new Map(types.map((t) => [t.id, t]));
  const groups = types
    .map((type) => ({ type, plans: days.filter((d) => d.sessionTypeId === type.id) }))
    .filter((g) => g.plans.length > 0);
  const plannedTitle =
    planned &&
    (days.find((d) => d.id === planned.dayId)?.title ??
      typeById.get(planned.sessionTypeId)?.label ??
      'Termin');

  const pick = (day: Day) => {
    if (planned) setPicked(day);
    else onAdd(day);
  };

  if (picked && planned) {
    return (
      <>
        <h2 className={styles.title}>{picked.title}</h2>
        <div className={styles.sub}>
          Heute ist schon {plannedTitle} geplant.
          {planned.rotating && ' Ersetzt, kommt es beim nächsten Termin der Serie dran.'}
        </div>
        <div className={styles.row}>
          <button type="button" className={styles.rowButton} onClick={() => onReplace(picked)}>
            {plannedTitle} ersetzen
          </button>
          <button type="button" className={styles.rowButton} onClick={() => onAdd(picked)}>
            Zusätzlich einplanen
          </button>
        </div>
        <button type="button" className={styles.ghost} onClick={() => setPicked(null)}>
          Zurück
        </button>
      </>
    );
  }

  return (
    <>
      <h2 className={styles.title}>Heute anderes Training</h2>
      <div className={styles.sub}>Gilt nur für heute — deine Serien bleiben, wie sie sind.</div>
      {groups.map(({ type, plans }) => (
        <section key={type.id} className={styles.group} style={sessionTypeAccent(type)}>
          <h3 className={styles.overline}>{type.label}</h3>
          {plans.map((day) => (
            <button key={day.id} type="button" className={styles.plan} onClick={() => pick(day)}>
              <span className={styles.dot} />
              {day.title}
            </button>
          ))}
        </section>
      ))}
      <button type="button" className={styles.ghost} onClick={onCancel}>
        Abbrechen
      </button>
    </>
  );
}
