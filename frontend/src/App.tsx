import { useCallback, useEffect, useRef, useState } from 'react';
import { Header } from './components/Header/Header';
import { Footer } from './components/Footer/Footer';
import { DayView } from './components/DayView/DayView';
import { CalendarView } from './components/CalendarView/CalendarView';
import { Sheet } from './components/Sheet/Sheet';
import { InfoSheet } from './components/InfoSheet/InfoSheet';
import { EntrySheet } from './components/EntrySheet/EntrySheet';
import { AddSessionSheet } from './components/AddSessionSheet/AddSessionSheet';
import { SessionDetailSheet } from './components/SessionDetailSheet/SessionDetailSheet';
import { TodayPlanSheet } from './components/TodayPlanSheet/TodayPlanSheet';
import { PlanSheet } from './components/PlanSheet/PlanSheet';
import { ImportPlanSheet } from './components/ImportPlanSheet/ImportPlanSheet';
import { AccountSheet } from './components/AccountSheet/AccountSheet';
import { LogoutSheet } from './components/LogoutSheet/LogoutSheet';
import { CalendarFeedSheet } from './components/CalendarFeedSheet/CalendarFeedSheet';
import { HistorySheet } from './components/HistorySheet/HistorySheet';
import { PlanExportSheet } from './components/PlanExportSheet/PlanExportSheet';
import { DataExportSheet } from './components/DataExportSheet/DataExportSheet';
import { AdminUsersSheet } from './components/AdminUsersSheet/AdminUsersSheet';
import { WhatsNewSheet } from './components/WhatsNewSheet/WhatsNewSheet';
import { EmptyTraining } from './components/EmptyTraining/EmptyTraining';
import { Onboarding } from './components/Onboarding/Onboarding';
import { Tour, type TourStep } from './components/Tour/Tour';
import { TOUR_TARGET } from './components/Tour/targets';
import { Toast } from './components/Toast/Toast';
import { AuthScreen } from './components/AuthScreen/AuthScreen';
import { PlainSession } from './components/PlainSession/PlainSession';
import { StatsView } from './components/StatsView/StatsView';
import { TimersSheet } from './components/TimersSheet/TimersSheet';
import { LibrarySheet } from './components/LibrarySheet/LibrarySheet';
import { LibraryEntrySheet } from './components/LibraryEntrySheet/LibraryEntrySheet';
import { LibraryPhotosSheet } from './components/LibraryPhotosSheet/LibraryPhotosSheet';
import { TimerRun } from './components/TimerRun/TimerRun';
import { RestTimer } from './components/RestTimer/RestTimer';
import type { SheetState } from './components/Sheet/sheetState';
import type { TimerActions } from './components/actions';
import { useTrainingState } from './hooks/useTrainingState';
import { usePlannedSessions } from './hooks/usePlannedSessions';
import { useTimers } from './hooks/useTimers';
import { useBlockKinds } from './hooks/useBlockKinds';
import { blockKindOf, kindUses } from './state/blockKinds';
import { BlockKindSheet } from './components/BlockKindSheet/BlockKindSheet';
import { useToast } from './hooks/useToast';
import type { AccountChanges } from './auth/authContext';
import { useAuth } from './auth/useAuth';
import { forgetUser } from './api/offlineStore';
import { pickLibraryEntry } from './api/library';
import { SYNC_STATUS } from './utils/stateSync';
import type { TabItem } from './components/Tabs/Tabs';
import type {
  BlockRef,
  ExerciseType,
  IntervalTimer,
  Mode,
  PlannedSession,
  SetKind,
  Side,
  View,
} from './types';
import {
  addMonths,
  formatMonthLabel,
  formatTabDate,
  isSameMonth,
  monthRange,
  today,
} from './utils/date';
import { isOnboarded, markOnboarded } from './utils/onboarding';
import { readInviteToken } from './utils/inviteLink';
import { readRestoreToken } from './utils/restoreLink';
import {
  currentVersion,
  lastSeenVersion,
  loadReleases,
  markSeen,
  recentReleases,
  unseenReleases,
} from './utils/whatsNew';
import {
  currentStep,
  exerciseGroupOf,
  exerciseReps,
  intervalRounds,
  libraryEntryFromExercise,
  plansForType,
  sortByType,
  timerUses,
} from './state/planOps';
import { toDays } from './state/planImport';
import { finishesRound, startsWorkout } from './state/logOps';
import { setRecord } from './state/stats';
import { formatRecord } from './utils/format';
import { loadSoundOn, unlockAudio } from './utils/sound';
import { NAV, SET_KIND } from './data/constants';

/** The tab of a today with nothing planned; never a session id, which are UUIDs. */
const FREE_TODAY_TAB = 'today';

export function App() {
  const { status, user, logout, updateUser } = useAuth();
  const [inviteToken, setInviteToken] = useState(() => readInviteToken(window.location.hash));
  const [restoreToken, setRestoreToken] = useState(() => readRestoreToken(window.location.hash));

  // Also on `hashchange`: a link opened in a tab that already runs the app doesn't reload the page.
  // The token leaves the address bar at once, so the one-time link isn't kept in history or a
  // bookmark.
  useEffect(() => {
    const takeLinkToken = () => {
      const invite = readInviteToken(window.location.hash);
      const restore = readRestoreToken(window.location.hash);
      if (!invite && !restore) return;
      if (invite) setInviteToken(invite);
      if (restore) setRestoreToken(restore);
      window.history.replaceState(null, '', window.location.pathname + window.location.search);
    };
    takeLinkToken();
    window.addEventListener('hashchange', takeLinkToken);
    return () => window.removeEventListener('hashchange', takeLinkToken);
  }, []);

  // Ahead of any session in this browser: accepting or restoring replaces it with that account.
  // Keyed so a login screen already showing starts over in the link's mode instead of keeping its
  // state.
  if (inviteToken) {
    return (
      <AuthScreen
        key={inviteToken}
        inviteToken={inviteToken}
        onLinkDone={() => setInviteToken(null)}
      />
    );
  }
  if (restoreToken) {
    return (
      <AuthScreen
        key={restoreToken}
        restoreToken={restoreToken}
        onLinkDone={() => setRestoreToken(null)}
      />
    );
  }
  if (status === 'loading') return null;
  if (status === 'anonymous' || !user) return <AuthScreen />;

  return (
    <TrainingApp
      userId={user.id}
      userEmail={user.email}
      userDisplayName={user.displayName}
      admin={user.admin}
      onLogout={logout}
      onAccountChanged={updateUser}
    />
  );
}

function TrainingApp({
  userId,
  userEmail,
  userDisplayName,
  admin,
  onLogout,
  onAccountChanged,
}: {
  userId: string;
  userEmail: string;
  userDisplayName: string | null;
  admin: boolean;
  onLogout: (notice?: string) => void;
  onAccountChanged: (changes: AccountChanges) => void;
}) {
  const toast = useToast();
  const sessions = usePlannedSessions(toast.show, userId);
  const timers = useTimers(toast.show, userId);
  const blockKinds = useBlockKinds(toast.show, userId);
  const [sheet, setSheet] = useState<SheetState>(null);
  /**
   * The timer on screen, if one is running. `sessionId` is the planned session a finished run ticks
   * off, like a first logged value does; a test run from the timer page has none.
   */
  const [timerRun, setTimerRun] = useState<{
    timer: IntervalTimer;
    rounds: number;
    title: string;
    sessionId?: string;
  } | null>(null);
  /** The rest after a set or a group's round; each new `run` starts the countdown over. */
  const [rest, setRest] = useState<{ seconds: number; run: number } | null>(null);
  const endRest = useCallback(() => setRest(null), []);
  const [view, setView] = useState<View>('training');
  const [month, setMonth] = useState(() => new Date());
  const [mode, setMode] = useState<Mode>('log');
  /** Log mode follows the calendar: which scheduled session the training view is showing. */
  const [selectedSessionId, setSelectedSessionId] = useState<string | null>(null);
  /** Edit mode follows the plan list instead, since an unscheduled plan still needs editing. */
  const [editDayId, setEditDayId] = useState('');
  const [introDone, setIntroDone] = useState(false);
  /** Set once the introduction is asked for or under way; null leaves it to the first-run rule. */
  const [introStage, setIntroStage] = useState<'welcome' | 'tour' | null>(null);

  const currentDate = today();
  const { setVisibleRange } = sessions;

  // Only the sessions of the month on screen, in the order they happen.
  const monthSessions = sessions.sessions
    .filter((s) => isSameMonth(s.date, month))
    .sort((a, b) => a.date.localeCompare(b.date) || (a.time ?? '').localeCompare(b.time ?? ''));

  const todayOnScreen = isSameMonth(currentDate, month);
  /** Nothing on today's date: it still gets a tab of its own, to pick a training on the spot. */
  const todayFree = todayOnScreen && !monthSessions.some((s) => s.date === currentDate);

  // Nothing picked yet: today — its session, or the free tab — else the next one coming up, else
  // the last one.
  const activeSession: PlannedSession | undefined =
    monthSessions.find((s) => s.id === selectedSessionId) ??
    monthSessions.find((s) => s.date === currentDate) ??
    (todayFree
      ? undefined
      : (monthSessions.find((s) => s.date > currentDate) ??
        monthSessions[monthSessions.length - 1]));

  const t = useTrainingState(
    toast.show,
    mode === 'edit'
      ? { date: currentDate, dayId: editDayId }
      : { date: activeSession?.date ?? currentDate, dayId: activeSession?.dayId ?? '' },
    userId,
  );

  // An edit kept from last time opens where it was left, once the device's copy is read.
  const [draftReopened, setDraftReopened] = useState(false);
  if (t.ready && !draftReopened) {
    setDraftReopened(true);
    if (t.draft) {
      setEditDayId(t.draft.day.id);
      setMode('edit');
    }
  }

  // A brand-new account has nothing to look at, so the introduction opens by itself — once.
  const empty = t.plan.days.length === 0 && sessions.sessions.length === 0;
  const firstRun = t.ready && sessions.ready && empty && !introDone && !isOnboarded(userEmail);
  const intro = introStage ?? (firstRun ? 'welcome' : null);

  const closeIntro = () => {
    markOnboarded(userEmail);
    // A new account starts out current: the news is about changes it never knew the old way.
    const version = currentVersion();
    if (version) markSeen(userEmail, version);
    setIntroDone(true);
    setIntroStage(null);
  };

  useEffect(() => {
    const { from, to } = monthRange(month);
    setVisibleRange(from, to);
  }, [month, setVisibleRange]);

  // Once per app start, after the introduction if there is one: the releases not seen yet.
  const whatsNewChecked = useRef(false);
  const appReady = t.ready && sessions.ready;
  useEffect(() => {
    const version = currentVersion();
    if (!appReady || intro !== null || !version || whatsNewChecked.current) return;
    whatsNewChecked.current = true;
    void loadReleases().then((releases) => {
      const unseen = unseenReleases(releases, lastSeenVersion(userEmail), version);
      markSeen(userEmail, version);
      if (unseen.length) setSheet((s) => s ?? { type: 'whatsNew', releases: unseen });
    });
  }, [appReady, intro, userEmail]);

  const openWhatsNew = () =>
    void loadReleases().then((releases) =>
      setSheet({ type: 'whatsNew', releases: recentReleases(releases, currentVersion()) }),
    );

  /** Leaves nothing of the account on the device, unless edits there still wait to be sent. */
  const signOut = (notice?: string) => {
    if (t.syncStatus === SYNC_STATUS.synced) void forgetUser(userId);
    onLogout(notice);
  };

  if (!t.ready) return null;

  const typeById = new Map(sessions.types.map((ty) => [ty.id, ty]));

  const tabItems: TabItem[] =
    mode === 'edit'
      ? sortByType(t.plan.days, sessions.types).map((d) => ({
          id: d.id,
          top: d.short,
          bottom: d.title,
          accent: typeById.get(d.sessionTypeId)?.color,
        }))
      : monthSessions.map((s) => {
          const type = typeById.get(s.sessionTypeId);
          const day = t.plan.days.find((d) => d.id === s.dayId);
          return {
            id: s.id,
            top: formatTabDate(s.date),
            bottom: day?.title ?? type?.label ?? '',
            accent: type?.color,
            dim: s.status !== 'planned',
            today: s.date === currentDate,
          };
        });
  if (mode === 'log' && todayFree) {
    const after = monthSessions.findIndex((s) => s.date > currentDate);
    tabItems.splice(after === -1 ? tabItems.length : after, 0, {
      id: FREE_TODAY_TAB,
      top: formatTabDate(currentDate),
      bottom: 'Frei',
      today: true,
    });
  }

  /** Anything that takes the plan being edited off screen ends the edit, asking first if it changed. */
  const leaveEditing = (then: () => void) => {
    if (t.draft) {
      if (t.draftChanged && !window.confirm('Änderungen verwerfen?')) return;
      t.discardDraft();
    }
    then();
  };

  /** A plan made in the edit is gone with it, so the first other plan is shown instead. */
  const cancelEditing = () => {
    const made = t.draft?.original.day === null ? t.draft.day.id : null;
    leaveEditing(() => {
      if (made) setEditDayId(t.plan.days.find((d) => d.id !== made)?.id ?? '');
    });
  };

  const handleSelectTab = (id: string) => {
    const select = () => {
      if (mode === 'edit') setEditDayId(id);
      else setSelectedSessionId(id);
      t.setOpen(null);
    };
    if (mode === 'edit' && id === editDayId) select();
    else leaveEditing(select);
  };

  const handleModeChange = (next: Mode) => {
    const change = () => {
      // Entering edit mode: start on the plan the selected day uses, if it has one.
      if (next === 'edit' && !editDayId) setEditDayId(t.dayId || t.plan.days[0]?.id || '');
      setMode(next);
      setView('training');
      t.setOpen(null);
    };
    if (next === mode && view === 'training') change();
    else leaveEditing(change);
  };

  // Only while today's month is on screen: the sessions of any other month don't include today's.
  const planToday =
    mode === 'log' && todayOnScreen && t.plan.days.length > 0
      ? () => setSheet({ type: 'todayPlan' })
      : undefined;
  /** What a plan picked for today may replace: the one on screen if it's today's, else the first. */
  const todayPlanned = [activeSession, ...monthSessions].find(
    (s) => s?.date === currentDate && s.status === 'planned',
  );

  const openTraining = (session: PlannedSession) => {
    setSelectedSessionId(session.id);
    setMode('log');
    setView('training');
  };

  /**
   * Logging a value also ticks the session off — on the workout's first entry only, and only while
   * it is still "geplant", so a manual "übersprungen" or a deliberate reset is never overridden.
   */
  const logValue = (
    exId: string,
    side: Side,
    index: number,
    kind: SetKind,
    value: string,
    reps: string,
  ) => {
    const session = mode === 'log' ? activeSession : undefined;
    if (session?.status === 'planned' && startsWorkout(t.log, value)) {
      void sessions.markStatus(session.id, 'done');
    }
    const exercise = t.findExercise(exId);
    // Done in turns, an exercise rests once the whole round is in; on its own, after each set.
    const grouped = t.day && exerciseGroupOf(t.day, exId);
    const restSec = grouped ? grouped.group.restSec : exercise?.restSec;
    const members = grouped ? grouped.members : exercise ? [exercise] : [];
    if (
      kind === SET_KIND.work &&
      restSec &&
      finishesRound(t.log, members, exId, side, index, value)
    ) {
      startRest(restSec);
    }
    // Checked before saving: once saved, the set would be among those it has to beat.
    const record =
      kind === SET_KIND.work && exercise
        ? setRecord(
            t.logs,
            { date: t.selectedDate, dayId: t.dayId, exId, side, index },
            exercise.type,
            value,
            reps,
          )
        : null;
    t.setVal(exId, side, index, kind, value, reps);
    if (record && exercise) toast.celebrate(formatRecord(record, exercise.type, side));
  };

  /** Runs inside the tap that starts it: iOS only lets a gesture wake the audio for the beeps. */
  const startRest = (seconds: number) => {
    if (loadSoundOn()) unlockAudio();
    setRest((running) => ({ seconds, run: (running?.run ?? 0) + 1 }));
  };

  const openEntry = (
    exId: string,
    side: Side,
    index: number,
    name: string,
    exType: ExerciseType,
    kind: SetKind,
  ) => setSheet({ type: 'entry', exId, side, index, kind, name, exType });

  const exerciseActions = {
    addExercise: t.addExercise,
    pickFromLibrary: (ref: BlockRef) => setSheet({ type: 'library', ref }),
    saveToLibrary: (ref: BlockRef, exId: string) => {
      const block = t.plan.days.find((d) => d.id === ref.dayId)?.blocks[ref.index];
      const exercise = block?.ex.find((x) => x.id === exId);
      const input = block && exercise && libraryEntryFromExercise(exercise, block.kind);
      if (input) setSheet({ type: 'libraryEntry', input });
    },
    deleteExercise: t.deleteExercise,
    moveExercise: t.moveExercise,
    linkWithNext: t.linkWithNext,
    unlinkFromNext: t.unlinkFromNext,
    setUni: t.setExerciseUni,
    setType: t.setExerciseType,
    setTimer: t.setExerciseTimer,
    setText: t.setExerciseText,
    setSets: t.setExerciseSets,
    setWarmupSets: t.setExerciseWarmupSets,
    setRest: t.setExerciseRest,
    addStep: t.addExerciseStep,
    setStepField: t.setExerciseStepField,
    removeStep: t.removeExerciseStep,
    setStep: t.setExerciseStep,
    addImages: t.addExerciseImages,
    removeImage: t.removeExerciseImage,
  };

  const progressActions = {
    getRating: t.getRating,
    rate: t.setRating,
    suggestNext: t.suggestNext,
    setStep: t.setExerciseStep,
  };

  const blockActions = {
    addBlock: t.addBlock,
    deleteBlock: t.deleteBlock,
    moveBlock: t.moveBlock,
    setBlockName: t.setBlockName,
    pickKind: (ref: BlockRef) => setSheet({ type: 'blockKind', ref }),
    setGroupRest: t.setGroupRest,
  };

  const warmupActions = {
    addWarmupItem: t.addWarmupItem,
    deleteWarmupItem: t.deleteWarmupItem,
    moveWarmupItem: t.moveWarmupItem,
    setWarmupText: t.setWarmupText,
  };

  const timerActions: TimerActions = {
    timers: timers.timers,
    manage: (link) => setSheet({ type: 'timers', link }),
    run: (x) => {
      const timer = timers.timers.find((tm) => tm.id === x.timerId);
      if (!timer) return;
      const session = mode === 'log' ? activeSession : undefined;
      setTimerRun({
        timer,
        rounds: intervalRounds(x),
        title: x.name,
        sessionId: session?.status === 'planned' ? session.id : undefined,
      });
    },
  };

  const closeSheet = () => setSheet(null);

  // This browser's intro and news flags are kept per address; carried over, so neither comes back.
  const handleEmailChanged = (email: string) => {
    if (isOnboarded(userEmail)) markOnboarded(email);
    const seen = lastSeenVersion(userEmail);
    if (seen) markSeen(email, seen);
    onAccountChanged({ email });
    toast.show(`E-Mail-Adresse geändert — ab jetzt meldest du dich mit ${email} an.`);
  };

  // Sets are only on screen when the training the log opens on has a plan with exercises.
  const hasSets = !!t.plan.days
    .find((d) => d.id === activeSession?.dayId)
    ?.blocks.some((b) => b.ex.length > 0);
  const showLog = () => handleModeChange('log');

  const tourSteps: TourStep[] = [
    {
      target: TOUR_TARGET.log,
      title: NAV.log.label,
      text: 'Hier steht dein aktuelles Training, so wie du es im Studio vor dir hast.',
      show: showLog,
    },
    {
      target: TOUR_TARGET.tabs,
      title: 'Deine Trainings',
      text: 'Die Trainings des Monats nebeneinander. Antippen wechselt, mit ‹ und › blätterst du Monate.',
      show: showLog,
    },
    ...(hasSets
      ? [
          {
            target: TOUR_TARGET.sets,
            title: 'Sätze eintragen',
            text: 'Einen Satz antippen und den Wert eintragen. Grau steht der Wert vom letzten Mal, und der erste Eintrag hakt das Training ab.',
            show: showLog,
          },
        ]
      : []),
    {
      target: TOUR_TARGET.edit,
      title: NAV.edit.label,
      text: 'Workout-Pläne aus Blöcken und Übungen, mit Sätzen und Wiederholungen. Oben mit „+ Plan“ legst du einen an, mit „Bearbeiten“ änderst du ihn; Laufen oder Bouldern kommen auch ohne Plan aus.',
      show: () => handleModeChange('edit'),
    },
    {
      target: TOUR_TARGET.calendar,
      title: NAV.calendar.label,
      text: 'Einen Tag antippen, um ein Training einmalig oder als Serie einzuplanen. Serien tragen ein ↻.',
      show: () => setView('calendar'),
    },
    {
      target: TOUR_TARGET.stats,
      title: NAV.stats.label,
      text: 'Verlauf und Rekorde je Übung, und je Woche, wie viel vom Geplanten erledigt ist.',
      show: () => setView('stats'),
    },
    {
      target: TOUR_TARGET.account,
      title: 'Konto',
      text: 'Hier findest du diese Einführung wieder, änderst dein Passwort oder meldest dich ab.',
    },
  ];

  return (
    <div data-view={view}>
      <Header
        monthLabel={formatMonthLabel(month)}
        view={view}
        tabItems={tabItems}
        activeTabId={
          mode === 'edit'
            ? t.dayId || null
            : (activeSession?.id ?? (todayFree ? FREE_TODAY_TAB : null))
        }
        onSelectTab={handleSelectTab}
        onPrevMonth={mode === 'log' ? () => setMonth(addMonths(month, -1)) : undefined}
        onNextMonth={mode === 'log' ? () => setMonth(addMonths(month, 1)) : undefined}
        onAddPlan={
          mode === 'edit' ? () => leaveEditing(() => setSheet({ type: 'newPlan' })) : undefined
        }
        onOpenTimers={mode === 'edit' ? () => setSheet({ type: 'timers' }) : undefined}
        userEmail={userEmail}
        userDisplayName={userDisplayName}
        onOpenAccount={() => setSheet({ type: 'account' })}
        onReopenIntro={() => leaveEditing(() => setIntroStage('welcome'))}
        onOpenWhatsNew={openWhatsNew}
        onOpenHistory={() => setSheet({ type: 'history' })}
        onOpenCalendarFeed={() => setSheet({ type: 'calendarFeed' })}
        onExportPlans={() => setSheet({ type: 'planExport' })}
        onExportData={() => setSheet({ type: 'dataExport' })}
        onManageUsers={admin ? () => setSheet({ type: 'adminUsers' }) : undefined}
        unsynced={t.syncStatus === SYNC_STATUS.pending}
        onLogout={() => leaveEditing(() => setSheet({ type: 'logout' }))}
      />

      <main>
        {view === 'stats' ? (
          <StatsView plan={t.plan} logs={t.logs} types={sessions.types} />
        ) : view === 'calendar' ? (
          <CalendarView
            month={month}
            onMonthChange={setMonth}
            sessions={sessions.sessions}
            types={sessions.types}
            days={t.plan.days}
            onSelectDay={(date) => setSheet({ type: 'addSession', date })}
            onSelectSession={(session) => setSheet({ type: 'sessionDetail', session })}
            onMoveSession={(session, date) => {
              // A one-off just moves; a series first asks whether the rest of it moves along.
              if (session.ruleId == null) void sessions.reschedule(session.id, date, session.time);
              else setSheet({ type: 'sessionDetail', session, moveTo: date });
            }}
          />
        ) : t.day ? (
          <DayView
            day={t.day}
            type={typeById.get(t.day.sessionTypeId)}
            mode={mode}
            editing={t.draft !== null}
            warmup={t.plan.warmup}
            blockKinds={blockKinds.kinds}
            log={t.log}
            warmOpen={t.open === 'warm'}
            onToggleWarmOpen={() => t.setOpen(t.open === 'warm' ? null : 'warm')}
            onToggleWarmupItem={t.toggleWarmupItem}
            warmupActions={warmupActions}
            getVal={t.getVal}
            lastVal={t.lastVal}
            getReps={t.getReps}
            lastReps={t.lastReps}
            isRecord={t.isRecord}
            onOpenInfo={(exId) => setSheet({ type: 'info', exId })}
            onOpenEntry={openEntry}
            actions={exerciseActions}
            progress={progressActions}
            timerActions={timerActions}
            blockActions={blockActions}
            onStartRest={startRest}
            onStartEditing={() => t.startEditing(t.dayId)}
            onSaveEditing={t.saveDraft}
            onCancelEditing={cancelEditing}
            onEditPlan={() => t.day && setSheet({ type: 'editPlan', day: t.day })}
            onOpenSession={
              mode === 'log' && activeSession
                ? () => setSheet({ type: 'sessionDetail', session: activeSession })
                : undefined
            }
            onPlanToday={planToday}
          />
        ) : activeSession && mode === 'log' ? (
          <PlainSession
            session={activeSession}
            type={typeById.get(activeSession.sessionTypeId)}
            canAttachPlan={plansForType(t.plan.days, activeSession.sessionTypeId).length > 0}
            onMarkStatus={(status) => void sessions.markStatus(activeSession.id, status)}
            onAttachPlan={() => setSheet({ type: 'sessionDetail', session: activeSession })}
            onPlanToday={planToday}
          />
        ) : (
          <EmptyTraining
            hasPlans={t.plan.days.length > 0}
            monthLabel={formatMonthLabel(month)}
            onOpenCalendar={() => setView('calendar')}
            onAddPlan={() => setSheet({ type: 'newPlan' })}
            onPlanToday={planToday}
          />
        )}
      </main>

      <Footer
        view={view}
        mode={mode}
        onModeChange={handleModeChange}
        onOpenCalendar={() => leaveEditing(() => setView('calendar'))}
        onOpenStats={() => leaveEditing(() => setView('stats'))}
      />

      {sheet && (
        <Sheet onClose={closeSheet}>
          {sheet.type === 'info' &&
            (() => {
              const exercise = t.findExercise(sheet.exId);
              return exercise ? <InfoSheet exercise={exercise} onClose={closeSheet} /> : null;
            })()}

          {sheet.type === 'entry' &&
            (() => {
              const { exId, side, index, kind } = sheet;
              const exercise = t.findExercise(exId);
              // The plan's reps and the step's target describe working sets, not the ramp to them.
              const working = kind === SET_KIND.work && exercise;
              return (
                <EntrySheet
                  key={`${exId}-${side}-${kind}-${index}`}
                  name={sheet.name}
                  type={sheet.exType}
                  side={side}
                  index={index}
                  kind={kind}
                  current={t.getVal(exId, side, index, kind)}
                  last={t.lastVal(exId, side, index, kind)}
                  currentReps={t.getReps(exId, side, index, kind)}
                  lastReps={t.lastReps(exId, side, index, kind)}
                  planReps={working ? exerciseReps(working) : ''}
                  step={working ? currentStep(working) : undefined}
                  // Index -1 reads as empty, so the first set has no previous one.
                  previous={{
                    value: t.getVal(exId, side, index - 1, kind),
                    reps: t.getReps(exId, side, index - 1, kind),
                  }}
                  onSubmit={(value, reps) => {
                    logValue(exId, side, index, kind, value, reps);
                    closeSheet();
                  }}
                  onClear={() => {
                    t.setVal(exId, side, index, kind, '');
                    closeSheet();
                  }}
                />
              );
            })()}

          {sheet.type === 'newPlan' && (
            <PlanSheet
              types={sessions.types}
              onSubmit={(input) => {
                const day = t.startNewPlan(input);
                setEditDayId(day.id);
                setMode('edit');
                closeSheet();
              }}
              onImport={() => setSheet({ type: 'importPlan' })}
            />
          )}

          {sheet.type === 'importPlan' && (
            <ImportPlanSheet
              types={sessions.types}
              onAddType={sessions.addSessionType}
              kinds={blockKinds.kinds}
              onAddKind={blockKinds.saveKind}
              onImport={(imported, typeFor, kindFor) => {
                const days = toDays(imported, typeFor, kindFor);
                t.importDays(days, imported.warmup);
                setEditDayId(days[0].id);
                setMode('edit');
                setView('training');
                closeSheet();
                toast.show(
                  days.length === 1 ? 'Plan importiert' : `${days.length} Pläne importiert`,
                );
              }}
            />
          )}

          {sheet.type === 'editPlan' && (
            <PlanSheet
              key={sheet.day.id}
              day={sheet.day}
              types={sessions.types}
              onSubmit={(input) => {
                t.updateDay(sheet.day.id, input);
                closeSheet();
              }}
              onDelete={() => {
                t.deleteDay(sheet.day.id);
                setEditDayId(t.plan.days.find((d) => d.id !== sheet.day.id)?.id ?? '');
                closeSheet();
              }}
            />
          )}

          {sheet.type === 'addSession' && (
            <AddSessionSheet
              date={sheet.date}
              types={sessions.types}
              days={t.plan.days}
              onAddType={sessions.addSessionType}
              onDeleteType={sessions.removeSessionType}
              onSubmit={async (input) => {
                if (await sessions.addSession(input)) closeSheet();
              }}
              onSubmitRule={async (input) => {
                if (await sessions.addRule(input)) closeSheet();
              }}
            />
          )}

          {sheet.type === 'sessionDetail' && (
            <SessionDetailSheet
              key={sheet.session.id}
              session={sheet.session}
              type={typeById.get(sheet.session.sessionTypeId)}
              day={t.plan.days.find((d) => d.id === sheet.session.dayId)}
              days={t.plan.days}
              moveTo={sheet.moveTo}
              onReschedule={async (date, time, scope) => {
                if (await sessions.reschedule(sheet.session.id, date, time, scope)) closeSheet();
              }}
              onChangePlan={async (dayId, scope) => {
                const updated = await sessions.updateSession(
                  sheet.session.id,
                  { sessionTypeId: sheet.session.sessionTypeId, dayId, notes: sheet.session.notes },
                  scope,
                );
                if (updated) closeSheet();
              }}
              onMarkStatus={async (status, rotation) => {
                if (await sessions.markStatus(sheet.session.id, status, rotation)) closeSheet();
              }}
              onDelete={async (scope, rotation) => {
                if (await sessions.removeSession(sheet.session.id, scope, rotation)) closeSheet();
              }}
              onStartWorkout={() => {
                openTraining(sheet.session);
                closeSheet();
              }}
              onEditSeries={
                sheet.session.ruleId == null
                  ? undefined
                  : async () => {
                      const ruleId = sheet.session.ruleId as string;
                      const rule = await sessions.loadRule(ruleId);
                      if (rule) setSheet({ type: 'editSeries', rule, from: sheet.session.date });
                    }
              }
            />
          )}

          {sheet.type === 'todayPlan' && (
            <TodayPlanSheet
              days={t.plan.days}
              types={sessions.types}
              planned={todayPlanned}
              onReplace={async (day) => {
                if (!todayPlanned) return;
                // A rotation's replaced plan is done next time rather than skipped.
                const updated = await sessions.updateSession(
                  todayPlanned.id,
                  { sessionTypeId: day.sessionTypeId, dayId: day.id, notes: todayPlanned.notes },
                  'one',
                  todayPlanned.rotating ? 'shift' : undefined,
                );
                if (!updated) return;
                openTraining(todayPlanned);
                closeSheet();
              }}
              onAdd={async (day) => {
                const created = await sessions.addSession({
                  date: currentDate,
                  sessionTypeId: day.sessionTypeId,
                  dayId: day.id,
                });
                if (!created) return;
                openTraining(created);
                closeSheet();
              }}
              onCancel={closeSheet}
            />
          )}

          {sheet.type === 'editSeries' && (
            <AddSessionSheet
              key={sheet.rule.id}
              date={sheet.from}
              rule={sheet.rule}
              types={sessions.types}
              days={t.plan.days}
              onAddType={sessions.addSessionType}
              onDeleteType={sessions.removeSessionType}
              onSubmitRule={async ({ startDate, ...rest }) => {
                // The sheet's "Ab" date is where the new definition takes over.
                if (await sessions.updateRule(sheet.rule.id, { ...rest, from: startDate })) {
                  closeSheet();
                }
              }}
            />
          )}

          {sheet.type === 'timers' && (
            <TimersSheet
              timers={timers.timers}
              usesOf={(timerId) => timerUses(t.plan, timerId)}
              startWithNew={!!sheet.link}
              onCreate={async (input) => {
                const created = await timers.addTimer(input);
                if (created && sheet.link) {
                  t.setExerciseTimer(sheet.link.ref, sheet.link.exId, created.id);
                  closeSheet();
                }
                return created;
              }}
              onSave={timers.saveTimer}
              onDelete={async (id) => {
                if (!(await timers.removeTimer(id))) return false;
                t.clearTimer(id);
                return true;
              }}
              onTest={(timer) => setTimerRun({ timer, rounds: 2, title: 'Test' })}
            />
          )}

          {sheet.type === 'library' && (
            <LibrarySheet
              onPick={async (entry) => {
                const { ref } = sheet;
                // Photos come back as the user's own copies; without them the exercise still lands.
                const photos = entry.imageCount > 0 ? await pickLibraryEntry(entry.id) : [];
                t.addLibraryExercise(ref, entry, Array.isArray(photos) ? photos : []);
                closeSheet();
                if (photos === 'quota') {
                  toast.show(
                    `„${entry.name}“ ohne Bilder hinzugefügt — Speicherlimit für Bilder erreicht`,
                  );
                } else if (photos === 'failed') {
                  toast.show(`„${entry.name}“ ohne Bilder hinzugefügt — Bilder nicht erreichbar`);
                } else {
                  toast.show(`„${entry.name}“ hinzugefügt`);
                }
              }}
              onEdit={(entry) =>
                setSheet({
                  type: 'libraryEntry',
                  input: entry,
                  edit: { id: entry.id, ref: sheet.ref },
                })
              }
              onManagePhotos={
                admin
                  ? (entry) => setSheet({ type: 'libraryPhotos', entry, ref: sheet.ref })
                  : undefined
              }
            />
          )}

          {sheet.type === 'libraryPhotos' && (
            <LibraryPhotosSheet
              entry={sheet.entry}
              onSaved={() => {
                setSheet({ type: 'library', ref: sheet.ref });
                toast.show(`Bilder von „${sheet.entry.name}“ gespeichert`);
              }}
            />
          )}

          {sheet.type === 'libraryEntry' &&
            (() => {
              const { edit } = sheet;
              // An edit goes back to the picker it came from; a save from the plan just closes.
              const back = edit ? () => setSheet({ type: 'library', ref: edit.ref }) : undefined;
              return (
                <LibraryEntrySheet
                  initial={sheet.input}
                  id={edit?.id}
                  onSaved={(entry) => {
                    if (back) {
                      back();
                    } else {
                      closeSheet();
                      toast.show(`„${entry.name}“ in deiner Bibliothek gespeichert`);
                    }
                  }}
                  onDeleted={back}
                />
              );
            })()}

          {sheet.type === 'account' && (
            <AccountSheet
              email={userEmail}
              displayName={userDisplayName}
              onNameChanged={(displayName) => {
                onAccountChanged({ displayName });
                toast.show(displayName ? 'Name gespeichert.' : 'Name entfernt.');
              }}
              onEmailChanged={handleEmailChanged}
              onPasswordChanged={() =>
                signOut('Passwort geändert — bitte mit dem neuen Passwort anmelden.')
              }
              settled={t.settled}
              onExportPlans={() => setSheet({ type: 'planExport' })}
              onExportData={() => setSheet({ type: 'dataExport' })}
              onReset={() => {
                // Plans, calendar, timers, kinds and library each sit in a hook of their own and in
                // the device's copy; starting the app afresh empties them all at once.
                void forgetUser(userId).then(() => window.location.reload());
              }}
              onDeleted={() => {
                // Unlike signOut, always: the form waited for every edit to reach the server.
                void forgetUser(userId);
                onLogout(
                  'Konto gelöscht. Mit dem Link aus der E-Mail kannst du es 7 Tage lang wiederherstellen.',
                );
              }}
              onClose={closeSheet}
            />
          )}

          {sheet.type === 'logout' && (
            <LogoutSheet
              onLogout={(everywhere) =>
                signOut(everywhere ? 'Auf allen Geräten abgemeldet.' : undefined)
              }
              onClose={closeSheet}
            />
          )}

          {sheet.type === 'history' && (
            <HistorySheet plan={t.plan} logs={t.logs} types={sessions.types} />
          )}

          {sheet.type === 'calendarFeed' && <CalendarFeedSheet onClose={closeSheet} />}

          {sheet.type === 'planExport' && (
            <PlanExportSheet
              days={t.plan.days}
              settled={t.settled}
              unsavedDraft={t.draftChanged}
              onClose={closeSheet}
            />
          )}

          {sheet.type === 'dataExport' && (
            <DataExportSheet
              plan={t.plan}
              logs={t.logs}
              types={sessions.types}
              kinds={blockKinds.kinds}
              unsavedDraft={t.draftChanged}
              onClose={closeSheet}
            />
          )}

          {sheet.type === 'blockKind' &&
            (() => {
              const block = t.plan.days.find((d) => d.id === sheet.ref.dayId)?.blocks[
                sheet.ref.index
              ];
              if (!block) return null;
              // The server refuses to delete a kind its saved plans use; the plan being edited
              // may use it without the server knowing, so both count.
              const savedDay = t.draft?.original.day;
              const days = savedDay ? [...t.plan.days, savedDay] : t.plan.days;
              return (
                <BlockKindSheet
                  kinds={blockKinds.kinds}
                  current={blockKindOf(block, blockKinds.kinds)}
                  blockName={block.name}
                  onPick={(kind) => t.setBlockKind(sheet.ref, kind)}
                  onSave={blockKinds.saveKind}
                  onDelete={blockKinds.removeKind}
                  usesOf={(kind) => kindUses(days, kind)}
                  onClose={closeSheet}
                />
              );
            })()}

          {sheet.type === 'adminUsers' && (
            <AdminUsersSheet currentUserId={userId} onError={toast.show} onClose={closeSheet} />
          )}

          {sheet.type === 'whatsNew' && (
            <WhatsNewSheet releases={sheet.releases} onClose={closeSheet} />
          )}
        </Sheet>
      )}

      {intro === 'welcome' && (
        <Onboarding
          onStartTour={() => {
            setSheet(null);
            setIntroStage('tour');
          }}
          onSkip={closeIntro}
        />
      )}

      {intro === 'tour' && (
        <Tour
          steps={tourSteps}
          onClose={() => {
            closeIntro();
            // A new account's next move is scheduling something; anyone else goes back to training.
            if (empty) setView('calendar');
            else handleModeChange('log');
          }}
        />
      )}

      {timerRun && (
        <TimerRun
          timer={timerRun.timer}
          rounds={timerRun.rounds}
          title={timerRun.title}
          onFinish={() => {
            if (timerRun.sessionId != null) void sessions.markStatus(timerRun.sessionId, 'done');
          }}
          onClose={() => setTimerRun(null)}
        />
      )}

      {rest && view === 'training' && (
        <RestTimer key={rest.run} seconds={rest.seconds} onClose={endRest} />
      )}

      <Toast message={toast.message} />
    </div>
  );
}
