import type { Day, PlannedSession, SessionType } from '../../types';
import {
  addMonths,
  formatMonthLabel,
  isoDate,
  monthGrid,
  today,
  WEEKDAY_SHORT,
} from '../../utils/date';
import { sessionTypeAccent } from '../../utils/cssVar';
import { weekTotals } from '../../state/weekTotals';
import { useSessionDrag } from '../../hooks/useSessionDrag';
import styles from './CalendarView.module.scss';

interface CalendarViewProps {
  month: Date;
  onMonthChange: (month: Date) => void;
  sessions: PlannedSession[];
  types: SessionType[];
  /** The plans, so a pill pinned to one can show the plan instead of just its type. */
  days: Day[];
  onSelectDay: (date: string) => void;
  onSelectSession: (session: PlannedSession) => void;
  /** A pill dropped on a different day. */
  onMoveSession: (session: PlannedSession, date: string) => void;
}

function groupByDate(sessions: PlannedSession[]): Map<string, PlannedSession[]> {
  const byDate = new Map<string, PlannedSession[]>();
  for (const s of sessions) {
    const list = byDate.get(s.date);
    if (list) list.push(s);
    else byDate.set(s.date, [s]);
  }
  return byDate;
}

export function CalendarView({
  month,
  onMonthChange,
  sessions,
  types,
  days,
  onSelectDay,
  onSelectSession,
  onMoveSession,
}: CalendarViewProps) {
  const grid = monthGrid(month);
  const currentDate = today();
  const typeById = new Map(types.map((t) => [t.id, t]));
  const dayById = new Map(days.map((d) => [d.id, d]));
  const sessionsByDate = groupByDate(sessions);
  const totals = weekTotals(sessions, month);
  const { drag, start } = useSessionDrag((id, date) => {
    const session = sessions.find((s) => s.id === id);
    if (session && session.date !== date) onMoveSession(session, date);
  });

  return (
    <div className={styles.calendar}>
      <div className={styles.nav}>
        <button
          type="button"
          className={styles.navButton}
          aria-label="Vorheriger Monat"
          onClick={() => onMonthChange(addMonths(month, -1))}
        >
          ‹
        </button>
        <div className={styles.monthLabel}>{formatMonthLabel(month)}</div>
        <button
          type="button"
          className={styles.navButton}
          aria-label="Nächster Monat"
          onClick={() => onMonthChange(addMonths(month, 1))}
        >
          ›
        </button>
      </div>
      <button
        type="button"
        className={styles.todayButton}
        onClick={() => onMonthChange(new Date())}
      >
        Heute
      </button>

      <div className={styles.weekdayRow}>
        {WEEKDAY_SHORT.map((w) => (
          <div key={w} className={styles.weekdayName}>
            {w}
          </div>
        ))}
      </div>

      <div className={styles.grid}>
        {grid.map((day) => {
          const date = isoDate(day);
          const outsideMonth = day.getMonth() !== month.getMonth();
          const daySessions = sessionsByDate.get(date) ?? [];
          return (
            <div
              key={date}
              role="button"
              tabIndex={0}
              aria-label={`Termin am ${date} planen`}
              data-date={date}
              className={`${styles.cell} ${outsideMonth ? styles.cellOutside : ''} ${
                date === currentDate ? styles.cellToday : ''
              } ${drag?.over === date ? styles.cellDropTarget : ''}`}
              onClick={() => onSelectDay(date)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') onSelectDay(date);
              }}
            >
              <span className={styles.dayNumber}>{day.getDate()}</span>
              <span className={styles.pills}>
                {daySessions.map((s) => {
                  const type = typeById.get(s.sessionTypeId);
                  const plan = s.dayId ? dayById.get(s.dayId) : undefined;
                  // A cell is narrow: the plan's short label, its full title on hover.
                  const label = plan?.short ?? type?.label ?? '?';
                  const dragged = drag?.id === s.id ? drag : null;
                  return (
                    <button
                      key={s.id}
                      type="button"
                      className={`${styles.pill} ${s.status !== 'planned' ? styles.pillDone : ''} ${
                        dragged ? styles.pillDragging : ''
                      }`}
                      style={{
                        ...sessionTypeAccent(type),
                        ...(dragged && {
                          transform: `translate(${dragged.dx}px, ${dragged.dy}px)`,
                        }),
                      }}
                      title={plan ? `${type?.label ?? ''} · ${plan.title}` : (type?.label ?? '')}
                      onPointerDown={(e) => start(s.id, e)}
                      onClick={(e) => {
                        e.stopPropagation();
                        onSelectSession(s);
                      }}
                    >
                      {s.time && <span className={styles.pillTime}>{s.time.slice(0, 5)} </span>}
                      {label}
                      {s.ruleId != null && <span className={styles.repeat}> ↻</span>}
                    </button>
                  );
                })}
              </span>
            </div>
          );
        })}
      </div>

      {totals.length > 0 && (
        <section className={styles.weeks} aria-label="Wochenbilanz">
          {totals.map((w) => (
            <div key={w.start} className={styles.week}>
              <span className={styles.weekLabel}>KW {w.week}</span>
              <span className={styles.weekTypes}>
                {w.types.map((t) => {
                  const type = typeById.get(t.sessionTypeId);
                  return (
                    <span
                      key={t.sessionTypeId}
                      className={styles.weekType}
                      style={sessionTypeAccent(type)}
                    >
                      <span className={styles.weekDot} />
                      {type?.label ?? '?'}
                      <b className={styles.weekCount}>
                        {t.done}/{t.total}
                      </b>
                      {t.skipped > 0 && (
                        <span className={styles.weekSkipped}>{t.skipped} übersprungen</span>
                      )}
                    </span>
                  );
                })}
              </span>
            </div>
          ))}
        </section>
      )}
    </div>
  );
}
