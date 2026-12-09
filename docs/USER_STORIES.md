# User stories

What this app is supposed to do, told as real situations rather than a feature list. Written after
reviewing how comparable apps solve the same problems (see [Competitive notes](#competitive-notes))
and after an interview with the product owner (see [Decisions](#decisions)).

Each story's heading ends with its status: (built), (partly built) or (missing).

Migration names like V4 or V7 below are the Flyway migrations the schema started with; they were
folded into the first Liquibase changeset, `001-init-schema.sql`. Later schema changes are numbered
changesets (`003`, `019`, …) under `backend/src/main/resources/db/changelog/changes/`.

## Personas

**Emma** — the owner. Trains a self-designed calisthenics/gym program, cares about exact numbers
(box height in cm, left/right sets counted separately, band strength), plus running and bouldering
on the side. She wants the app to be a training diary *and* a schedule.

**Jonas** — a new account. Wants "running Mondays and Thursdays, 30 minutes, and bouldering on
Fridays" on a calendar. He does not want exercise lists, sets or reps, ever. He is the user the app
used to fail: he got Emma's pistol-squat program handed to him on signup.

---

## E1 — Account and first run

### US-1.1 Get invited and land in my own empty app (built)

> An admin invites Jonas by mail. He opens the link, sets a password, and is in.

Invitations, login, refresh tokens and per-user data isolation work today
(`AuthScreen`, `InvitationService`, `AuthService`, JWT filter). Public registration was removed
with the admin area (#38); admins invite, deactivate and manage accounts under „Benutzer verwalten“
in the user menu (`AdminUsersSheet`).

Was broken: `useTrainingState.ts` seeded `defaultPlan()` — "Unterkörper + Pistol", the shared hip
block — into every brand-new account, with `dayId` hardcoded to `'mo'`, and `resetPlan()` restored
that same personal program. Now `frontend/src/data/plan.ts` exposes `emptyPlan()`, nothing is seeded, nothing
is written until the user creates something, and `Plan.hip` is optional so no one inherits a block
repeated on every day.

**Acceptance criteria**
- A new account has **no** workout plans and **no** planned sessions.
- Nothing in the app restores the pistol program; starting over (US-7.2) clears to empty.
- Nothing in `frontend/src/data/plan.ts` describes one specific person's training.
- Emma's existing plan is untouched — it lives in Postgres, not in the seed.

### US-1.2 Get told how the app works, once (built)

> Jonas' app is empty. Instead of guessing, he gets a short welcome that says what the app is for,
> then a tour that points at the real screens.

Progressive, skippable onboarding is the consensus pattern: show the minimum that makes the first
screen make sense, and teach the rest in place (Fitbod asks only about experience before showing
a first workout).

Built: a welcome (`Onboarding`) with three points — Planen, Eintragen, Besser werden — each marked
with the icon of the section it happens in, then a spotlight tour (`Tour`) through Protokoll, the
tab strip, logging a set (when the plan has sets), Plan, Kalender, Statistik and the account menu.
This replaced an earlier three-step setup wizard that wrote recurring rules.

**Acceptance criteria**
- Opens by itself only when the account has no plans and no planned sessions, and only once per
  account on this device (`utils/onboarding.ts`).
- Welcome and tour are both skippable.
- The tour explains the two things Jonas cannot guess: that tapping a calendar day plans a session
  (once or as a series), and that an activity like Laufen needs no workout plan.
- Re-runnable on demand from the user menu ("Einführung nochmal ansehen").

### US-1.3 Log out on a shared device (built)

> Emma hands her tablet to a friend and logs out first.

Built (`UserMenu` → „Abmelden“ → `LogoutSheet`). It asks first, and offers „Überall abmelden“,
which also ends every other device's session (`POST /api/account/logout-all`). Tokens cleared,
back to `AuthScreen`.

### US-1.4 Get back in after forgetting my password (built)

> Jonas forgot his password, taps "Passwort vergessen?", gets a code by mail and sets a new one.

Built: `AuthScreen` modes `forgot` and `reset`, `PasswordService`, `password_reset_token`. After
the reset he is sent back to the login screen and logs in with the new password; every other
device is logged out. The code arrives as an HTML mail sent through Proton SMTP (`MAIL_*`, see
`docs/DEPLOY-PI.md`).

### US-1.5 Change my password (built)

> Emma wants a new password without going through her mail.

"Passwort ändern" on the Konto page asks for the current and the new password, then logs out every
device, this one included.

### US-1.6 Change my email address (built)

> Jonas switches mail providers and wants to log in with his new address from now on.

"E-Mail-Adresse" on the Konto page asks for the new address and the current password, then
for the 6-digit code mailed to the new address (`EmailChangeService`, `email_change_request`). He
stays logged in, the menu shows the new address, and the old address gets a notice that it was
replaced. Without the code nothing changes; an address another account uses is refused.

### US-1.7 Find out what changed (built)

> After an update, Emma wants to know what is new before she goes looking.

Built (#8, #9): after a release the app opens once on its GitHub release notes (`WhatsNewSheet`,
`utils/whatsNew.ts`, fed from the `whats-new.json` the Pi fetches on deploy). „Neuigkeiten“ in the
user menu shows the last few releases again, and the menu shows the running version. A brand-new
account starts current and sees no news.

### US-1.8 My account in one place (built)

> Emma wants to see and change her name, address and password without hunting through the menu.

Built (#150): the top of the user menu shows her name (or her address, without one) and opens the
Konto page (`AccountSheet`). There she edits her name in place (`PUT /api/account/display-name`);
address and password open their forms (US-1.5, US-1.6) and come back to the page.

### US-1.9 See where I am signed in (built)

> Jonas logged in on a friend's laptop once and wants to sign that one out, not his phone too.

"Angemeldete Geräte" on the Konto page lists every signed-in device with its browser, when it was
last active and since when it is signed in; this device is marked and has no button. "Abmelden"
signs another device out at its next refresh, while "Überall abmelden" (US-1.3) stays for all at
once. Built (#30): `SessionsForm`, `GET`/`DELETE /api/account/sessions`.

### US-1.10 Delete my account (built)

> Emma stops using the app and wants her data gone, without asking anyone.

"Konto löschen" on the Konto page asks for her password and a confirmation, and offers to save her
plans as a PDF first (US-4.11). The account is locked and every device signed out at once; 7 days
later it is removed with all its plans, logs and photos. Until then a mail to her address has a link
that brings it back under a new password, in case it wasn't her. The last admin can't delete their
account. Built (#30): `DeleteAccountForm`, `DELETE /api/account`, and the restore screen behind
`#restore=` (`AuthScreen`).

---

## E2 — Planning: the calendar

### US-2.1 See the month at a glance (built)

> Sunday evening. Emma opens the calendar and sees the week ahead: colored pills per day.

Built (`CalendarView`, 6×7 grid, Monday-first, pills tinted per session type, done/skipped dimmed,
month navigation, "Heute").

### US-2.2 Plan a single session on a day (built)

> Emma is invited bouldering on Thursday. She taps the 27th, picks "Bouldern", saves.

Built (`AddSessionSheet` → `POST /api/planned-sessions`). The sheet never sent `time` even though
`PlannedSession.time` and `scheduled_time` both existed, so "07:00 laufen" was impossible to express
on creation; it has a time field now, and pills show it.

**Acceptance criteria**
- The add sheet has an optional time field, sent on create.
- Calendar pills show the time when one is set, ordered by time within the day.

### US-2.3 Move a session that did not fit (built)

> It rained Monday morning. Emma opens the session and moves it to Tuesday.

Built (`SessionDetailSheet` → `onReschedule`, optimistic update, rollback on failure).
Interacts with recurrence — see US-2.6.

### US-2.4 Tick a session off, or admit I skipped it (built)

> Emma got back from her run and marks it "gemacht".

Built (`markStatus`, `planned | done | skipped`).

Logging is connected to the plan: the first value entered for a workout (`logOps.startsWorkout`)
flips the session being logged from "geplant" to "erledigt" (`App.logValue`). Only the first entry
does it and only from "geplant", so neither a manual "übersprungen" nor a session deliberately set
back to "geplant" is overridden by the next set. Checking off warm-up items does not count. This
happens client-side: the log and the planned session are saved through separate APIs, and the
session being logged is known only to the view.

**Acceptance criteria**
- Logging any value for a workout on a date flips that date's matching planned session to "done"
  automatically, once, without stealing a manual "skipped".
- Manual override still wins: marking "skipped" stays skipped.

### US-2.5 Delete a session (built)

Built (`removeSession`, optimistic with rollback). An occurrence of a series asks for the scope
first (US-2.7).

### US-2.6 Set up a rhythm, not 30 single entries (built)

> Emma wants: every Monday and Thursday, gym; every third day, mobility. She sets it up once.

Built as `recurring_rule` + `recurring_rule_exception` (V4), with occurrences materialized into
`planned_session` the first time a date range is requested — so status, notes and logging work on an
occurrence exactly as on a one-off, and no read path needs to know about rules. Intervals.icu and
TrainingPeaks both treat the calendar as the primary surface with repeatable plans applied to it;
Hevy and Strong instead keep *routines* reusable and let you schedule them.

**Acceptance criteria**
- A rule carries: activity type, optional workout plan, optional time, and a pattern —
  either **weekly on chosen weekdays** (optionally only every N weeks) or **every N days**.
- Start date, optional end date; open-ended is allowed and renders indefinitely into future months.
- Occurrences appear in the calendar visually identical to single sessions, with a subtle
  repeat marker.
- Different plans on different weekdays, in **one** series: *Monday → Beine, Thursday → Arme*
  (plan mode `weekday`, V7). Two separate rules still work, but are no longer the only way.
- A series can rotate an ordered cycle of plans instead — *Beine / Push / Pull*, one step per date,
  independent of the weekday (plan mode `rotation`, V7). A cycle of three brings each plan back
  every third session.
- One rule per activity+pattern; editing the rule updates all future occurrences at once. The
  rhythm and the plan assignment are edited through `PUT /api/recurring-rules/{id}`, which splits
  the series at the chosen date exactly like a scope=future edit.

### US-2.7 Change one occurrence without wrecking the series (built)

> Emma moves *this* Monday's gym session to Tuesday because of a dentist appointment. Next Monday
> must stay Monday.

Built. The established option set is "this occurrence" / "this and all future" / "all"; Apple
Calendar shows the first two, and so does this app — no retroactive edits. A single-occurrence edit
detaches that row and records an exception; a scope=future edit splits the rule so occurrences
already generated before it keep the old pattern.

**Acceptance criteria**
- Editing, moving or deleting an occurrence of a series prompts:
  **"Nur dieser Termin"** / **"Alle künftigen Termine"**.
- "Nur dieser Termin" writes an exception, so the series is otherwise untouched.
- "Alle künftigen Termine" reaches the *end of the series*, not merely the next earlier edit: the
  rules a series was split into are chained by `series_id` (V8), and the half taking over from a
  date makes the later halves step aside. Without the chain, a second edit made on an earlier half
  produced a rule overlapping its own successors — two sessions on every date after the older
  split — which also made it impossible to switch a once-edited series to per-weekday or rotating
  plans.
- Deleting a single occurrence hides exactly that date, permanently, and survives a reload.
- Deleting all future occurrences ends the series at that date; past occurrences and their logged
  data remain.
- No prompt at all for a session that is not part of a series.
- Skipping or deleting one date of a **rotating** series asks what becomes of the plan it was
  carrying: *verfallen lassen* (the missed date keeps its cycle step, later dates are untouched) or
  *nachholen* (the missed plan moves to the next date and the rest slides one step along).

### US-2.8 Recurrence, but the plan changes over time (built)

> After eight weeks Emma swaps the Monday plan from "Aufbau" to "Intensiv".

Falls out of US-2.7: edit the rule, choose "alle künftigen Termine", done. Explicitly *not* in
scope: periodized multi-week programs that progress weights automatically (Hevy Trainer territory).

### US-2.9 See my training in the calendar I already use (built)

> Emma wants Thursday's bouldering next to her work meetings, in Proton Calendar.

Built (#33): „Kalender abonnieren“ in the user menu (`CalendarFeedSheet`) creates a secret
subscription link to an iCalendar feed (`GET /api/calendar/{token}.ics`, changeset `015`). The link
is shown once; a new one replaces it, and „Abo beenden“ revokes it. The feed covers 30 days back and
180 ahead, gives timed sessions an hour, carries notes and leaves skipped sessions out. Read-only:
nothing edited in the other calendar comes back.

### US-2.10 Today, a different workout (built)

> Emma's series has Beine today, but she wants to do her Mobility plan instead — just today.

Built (#147): „Heute anderes Training“ in Protokoll (`TodayPlanSheet`) offers every plan, grouped
by type, while today's month is on screen.

**Acceptance criteria**
- Nothing left to do today: the plan is planned as a one-off for today.
- A session still to do today: asks whether the plan **replaces** it („Nur dieser Termin“, the
  session takes the plan's type) or comes **on top** as a one-off.
- Replacing a date of a **rotating** series always carries the replaced plan to the next date
  (`rotation=shift` on `PUT /api/planned-sessions/{id}`), so it is done rather than lost.
- Protokoll then opens on the chosen session.
- Today always has a tab in Protokoll, even with nothing planned: a free „Heute“ tab in date order,
  selected and centred by default, whose view leads with „Training wählen“.

---

## E3 — Activity types

### US-3.1 Pick from sensible activities out of the box (built)

> Jonas expects "Laufen" to already exist. It does — but it is called "Jogging".

Eight types are seeded globally, which is right. They were first seeded (V3) in **English**
(`Jogging`, `Strength`, …) inside an otherwise German app; V5 renamed the global rows in place, so
ids and every reference to them survived. `001-init-schema.sql` now seeds the German labels
directly.

**Acceptance criteria**
- Seeded labels are German: Laufen, Kraft, Bouldern, Radfahren, Schwimmen, Yoga / Mobility,
  Ruhetag, Sonstiges.
- Renaming is a migration on the global rows only; user-created types are untouched, and existing
  planned sessions keep pointing at the same ids.

### US-3.2 Add my own activity with its own color (built)

> Emma starts climbing outdoors and adds "Klettern" in pink.

Built (`AddSessionSheet` → "+ Neu", label + color + optional icon, per-user, unique per user).

### US-3.3 Clean up an activity I no longer use (built)

> Emma stopped swimming and wants "Schwimmen" out of her chip row.

Built: selecting a custom type in `AddSessionSheet` offers „… löschen“ with a confirmation. The
backend refuses while a planned session, a series or a workout plan still uses the type (`409`),
which surfaces as "Kategorie wird noch von einem Termin oder Plan verwendet". Global types are
undeletable (`custom: false`).

**Acceptance criteria**
- Custom types are deletable where they are shown, with the "noch verwendet" conflict surfaced as a
  readable message rather than a silent failure.

---

## E4 — Workout plans

### US-4.1 Create a workout plan for an activity (built)

> Emma creates "Oberkörper" and attaches it to "Kraft". Jonas never opens this screen.

Built: `PlanSheet` asks for title, short label and the activity (required, no preselection), and
the same sheet changes it later. `day.session_type_id` (changeset `003`) stores it; `slot` is gone.
Existing plans were given the type they were scheduled under most often, and unscheduled ones
"Kraft". Every scheduling picker (`AddSessionSheet`, `SessionDetailSheet`) lists only the chosen
type's plans, and hides the plan field entirely for a type that has none. A plan already attached
from another type stays listed, so opening an older entry never silently drops its plan.

**Acceptance criteria**
- A plan belongs to exactly one session type, chosen on creation and changeable later from inside
  the plan.
- Scheduling flows type-first: pick "Kraft" → pick which Kraft plan (or none). Types without plans
  (Laufen) never ask.
- `slot` is dropped in favour of the session time.

### US-4.2 Several plans under one activity (built)

> "Gym" is not one workout. Emma has Oberkörper, Unterkörper and Ganzkörper, all Gym.

Directly from the interview, and the reason type and plan must stay separate concepts rather than
collapsing into one.

Built: any number of plans per type. The scheduling pickers show only that type's plans; the
edit-mode tab strip groups plans by type and underlines them in the type's color; calendar pills
show the pinned plan's short label (full title on hover) and the type name otherwise.

**Acceptance criteria**
- Any number of plans per type; the plan picker groups them under their type.
- The calendar pill shows the plan name when one is pinned, the type name otherwise.

### US-4.3 Build up the plan's content (built)

> Emma adds a "Kraft" block, puts "Bulgarian Split Squat" in it, unilateral, 3 sets left, 3 right.

Built and genuinely good: blocks by kind — six shared ones plus the user's own, made, renamed,
recoloured and deleted in the block's kind picker (`BlockKindSheet`, #158) — bilateral/unilateral exercises with separate left/right
set counts, eight measurement types (kg, band, sek, bw, cm, m, min, kcal) plus interval exercises
that run a timer (US-5.8), reps as free text, warm-up sets (US-5.7), notes, reordering, edit mode
(`ExerciseEditor`, `planOps`).

### US-4.4 Rename or delete a plan I no longer use (built)

> The "Testphase" plan was a dead end. Emma wants it gone.

Built: in edit mode, „Plan bearbeiten“ (`PlanSheet`) renames a plan and „Plan löschen“ deletes it
after a confirmation; blocks are deleted from their header (`BlockSection`), also confirmed.
Sessions pointing at a deleted plan keep their `day_key`, which then reads as "no plan linked";
logged workouts keep theirs too.

**Acceptance criteria**
- Plans can be renamed and deleted from edit mode, with a confirmation.
- Deleting a plan leaves past logs readable and detaches — not deletes — planned sessions that
  pointed at it (`day_id ON DELETE SET NULL` already does the right thing).
- Blocks can be deleted.

### US-4.5 Remind me what an exercise is (built)

Built (`InfoSheet` shows the exercise's own description, written in `ExerciseEditor`).

### US-4.6 Show me what the setup looks like (built)

> The plyo session starts with a box jump. Emma set the box to a specific height and photographed
> it once; on the next session she wants to see that photo rather than remember a number.

Built: up to ten pictures per exercise (`MAX_IMAGES`). Attached in edit mode (`ExerciseEditor`),
the first shown as a thumbnail on the exercise card during the workout, and all of them full size in
the info sheet behind it.

**How it works**
- The picker's photo is downscaled to 1600px and re-encoded as JPEG in the browser
  (`utils/image.ts`) before upload — this converts the iPhone's HEIC, keeps a photo at a couple of
  hundred KB, and drops the EXIF block including the GPS coordinates of where it was taken.
- The bytes go to `POST /api/exercise-images` and live in their own table; the plan stores only the
  id that came back. That is what lets a picture survive the delete-and-recreate of every exercise
  row that each plan save performs.
- Removing a picture clears the reference. The backend collects images nothing points at any more
  — neither a plan nor a library entry — on the next save, once they are over an hour old.

### US-4.7 Pick an exercise instead of typing it (built)

> Emma adds a "Romanian Deadlift" and does not want to write its description herself.

Built (#72, #77): „+ Aus Bibliothek“ in a block opens `LibrarySheet`, a server-side search over
built-in exercises from free-exercise-db (English names, imported on startup by `LibraryImporter`),
the user's own entries and entries others shared. Picking **copies** the entry into the plan, photos
included; nothing stays linked. „In Bibliothek“ in `ExerciseEditor` saves an own exercise as an
entry, private or shared. Admins can add photos to built-in entries (`LibraryPhotosSheet`), never
change their text.

### US-4.8 Follow a planned progression (built)

> Emma's squat goes W1, W2, W3, Taper. She wants the app to tell her when to move on.

Built: an exercise can carry up to 20 named steps (`steps`, `MAX_STEPS`), each optionally changing
sets, reps and target. While logging, the current step is rated leicht / mittel / schwer; once a
new week has started since the step was last rated, the app offers the next one
(`state/progression.ts`). Never automatic — the user moves up.

### US-4.9 Bring in a plan written elsewhere (built)

> Emma has her new block as a document and lets an AI turn it into a plan.

Built: „Plan aus JSON importieren“ in `PlanSheet` opens `ImportPlanSheet`, which validates the JSON
(`state/planImport.ts`), previews it and adds the plans. The format is described in
`frontend/public/plan-import.md`, written for an AI to follow; it and an example file are
downloadable from the sheet.

### US-4.10 Do exercises back to back (built)

> Emma alternates pull-ups and dips, then rests 90 seconds, three rounds.

Built (#36): neighbouring exercises in a block can be linked into a group — two make a
„Supersatz“, three or more a „Zirkel“ (`exercise_group`, `exercise.group_key`, changeset `023`).
Members share one set count; interval exercises can't be grouped. A group can carry a rest of up to
10 minutes, which starts as a bar (`RestTimer`) once every member has the round logged, or by hand.
Logging stays per exercise: the entry sheet does not move through the rotation by itself.

### US-4.11 Take my plans along on paper (built)

> Emma's coach wants to see her plans, and at the hotel gym she'd rather tick sets off on paper.

Built (#151): „Pläne als PDF“ in the user menu opens `PlanExportSheet`, which picks the plans and
the options (warm-up list, notes, empty boxes per set) and asks `POST /api/plans/export` for one
PDF, a page per plan. It waits for pending edits to be saved first (`StateSync.settled()`), and
hands the file over through the share sheet where the device has one for files, else as a
download.

---

## E5 — Doing the training

### US-5.1 Open the app and see today's training (built)

> Monday 06:55. Emma opens the app and wants Monday's gym workout, nothing else.

Was: the Plan tab (`Tabs.tsx`) rendered **every** plan unconditionally, with no relation to what was
scheduled — the second half of the "still focused on my old gym plan" complaint. Now the strip is
schedule-driven in log mode, and plan-driven only in edit mode (an unscheduled plan still has to be
editable, which is the one deviation from the original acceptance criteria).

**Acceptance criteria**
- The tab strip shows **only days with something scheduled** in the current month — Mon, Tue, Fri
  if that is what is planned; the empty days in between do not appear. The one exception is today,
  which gets a free tab when nothing is planned (US-2.10).
- The strip scrolls horizontally, left and right, within the month.
- The day matching the selected date is preselected and scrolled into view.
- Each tab shows weekday and date plus the plan or activity name.
- Nothing scheduled all month → an empty state pointing at the calendar, not a blank bar.
- A scheduled activity without a plan (Laufen) shows as a tab too, with a minimal detail view —
  it is still a thing Emma did that day.

### US-5.2 Log a set the moment I finish it (built)

> Between sets, thumb on the phone: tap the set, type 62.5, done.

Built (`ExerciseTrack` → `EntrySheet`, per side and set index, immediate persist).

### US-5.3 See what I lifted last time (built)

> Emma cannot remember Monday's weight. The previous value sits greyed next to the input.

Built (`lastVal`, most recent earlier session for that exercise/side/set).

### US-5.4 Tick off the warm-up (built)

Built (`WarmupSection`, per-session checkboxes).

### US-5.5 Jump from a calendar entry into the workout (built)

> Emma taps Monday's gym pill, then "Training starten".

Built (`SessionDetailSheet` → `onStartWorkout` → switches `dayId` and view). Requires the session
to have a plan linked.

### US-5.6 Log something I did yesterday (built)

Built through the schedule-driven tab strip: yesterday's session is a tab like any other (earlier
months via the steppers), and selecting it logs under its date.

### US-5.7 Log warm-up sets apart from working sets (built)

> Before 3 × 5 at 80 kg, Emma does 40 × 8 and 60 × 5. She logs them, but they must not count
> as her squat sets.

Built (#71): the plan gives an exercise of type kg, band or bw a number of warm-up sets
(`warmupSets`). They show as dashed chips before the working sets and are stored apart
(`warmupVals` / `warmupReps`, `session_value.kind`), numbered from 0 on their own. Statistics,
records and "zuletzt" read the working sets only; a warm-up chip prefills from the same warm-up
last time, never from a progression target. A logged warm-up set starts the workout like any set.
Not built: extra warm-up sets during logging without changing the plan.

### US-5.8 Run an interval workout (built)

> Emma does 8 × 20 s on, 10 s off on the rower and wants beeps, not a stopwatch.

Built (#7, #10): an exercise of type `interval` runs a timer — a preparation phase, then rounds of
intervals, each with its own work and rest time and an optional exercise name. Timers belong to the
account (`/api/timers`) and are managed in `TimersSheet`; the run screen (`TimerRun`) counts down
with beeps, keeps the screen awake, and lets music from another app keep playing. Logging an
interval exercise records only how hard it felt. Details in [`INTERVAL_TIMER.md`](INTERVAL_TIMER.md).

### US-5.9 Log in the basement gym without signal (built)

> Emma's gym has no reception. She logs every set anyway and wants nothing lost.

Built (#25): the app keeps plans and logs on the device (`api/offlineStore.ts`, IndexedDB), opens
and logs without a connection, shows an „Offline“ badge, and saves once it is back online. Saves
carry a revision (`user.state_revision`, changeset `016`); a save based on an older revision gets a
`409`, and the client merges its offline edits per workout and per plan (`state/syncMerge.ts`)
instead of overwriting another device's newer data.

**Not built**
- Calendar writes are not queued: planning, moving or ticking off a session needs a connection, so
  the automatic "done" on the first logged value (US-2.4) fails with a message while offline.

### US-5.10 Notice a personal record the moment I set it (built)

> Emma squats 62.5 kg for 5, more than ever before. She wants to know now, not at the end of the
> month in the statistics.

Built (#28): a working set that beats every earlier set of that exercise and side — in every other
workout and earlier in its own — is a record (`state/stats.ts` `setRecord`). Three kinds, the
strongest one celebrated: best set, estimated max (Epley, kg with reps), or best weight for a rep
count done before. Logging it shows a message („Neuer 8er-Rekord links! 40 kg“), and its chip keeps
a PR badge. Ties, the very first set, warm-up sets and a rep count never done before don't count;
a set filled in for a past date counts against the workouts after it too.

---

## E6 — Looking back

### US-6.1 Review a past session (built)

A past session can be opened from the tab strip or the calendar, and shows the values logged for
it. "Verlauf" in the user menu (`HistorySheet`, `state/history.ts`) lists every logged workout,
newest first and grouped by month; tapping one shows its sets per exercise, warm-up sets and
effort included. A workout whose plan was deleted stays in the list without values: the server
drops a deleted exercise's values with it.

### US-6.2 See whether I actually did what I planned (built)

> End of month: Emma wants to know whether "3× Kraft pro Woche" happened.

Weekly totals are the one feature every planning app in this space converges on (Intervals.icu
shows them per week on the calendar itself).

Built: a strip under the month grid (`CalendarView`, `state/weekTotals.ts`), one row per
calendar week (KW) that has anything scheduled — "Kraft 2/3" is two of three done, with skipped
sessions counted separately. A week straddling the month boundary is counted whole. The Statistik
view adds the same planned-against-done count per week as bars over the chosen range (`WeekBars`).

**Acceptance criteria**
- Per week, per type: planned / done / skipped counts, on or next to the calendar.
- Cheap version first: a compact strip under the month grid. No charts, no training-load model.

### US-6.3 Track progress on one exercise (built)

> "Was my box pistol height going down?" — the numbers are logged, but only readable session by
> session.

Built: the Statistik view (`StatsView`) lists the plans (`PlanStats`) and, per exercise
(`ExerciseStats`), charts the best set and the average per workout over time, plus volume and an
estimated one-rep max (Epley) where reps were logged. It shows personal records, flags a new one,
compares left and right on unilateral exercises, and charts how the progression steps felt.
Ranges: 4 weeks, 3 and 6 months, a year, or everything (`state/stats.ts`); on tablet and laptop
the plan list and the exercise sit side by side.

---

## E7 — Data and account

### US-7.1 Export and import my data (built)

"Daten exportieren" in the user menu (`DataExportSheet`, `state/dataExport.ts`) saves the plans as
JSON in the import format, so "Plan aus JSON importieren" (US-4.9) brings them back, here or in
another account: progression steps, rest times, supersets and own block kinds included, photos and
interval timers not. The logs are saved as a CSV table (semicolons, for German Excel) or as JSON,
with names rather than ids; they are for keeping and reading, not for importing again, since they
only fit the plans they were logged against. Backups are a server concern:
`deploy/backup.sh` runs a nightly `pg_dump` on the Pi and test-restores every dump, and a Mac pulls
the dumps off the Pi hourly (`docs/DEPLOY-PI.md`).

### US-7.2 Start over (built)

> Emma wants a clean slate.

"Alle Daten löschen" in the Konto sheet (`ResetDataForm`, `POST /api/account/reset`) deletes at
once everything the account trained with: plans, logs, calendar, timers, own activities, block
kinds and library entries, and photos. The account stays signed in, and its calendar feed link
keeps working, empty. It asks for the password and a ticked checkbox, the same confirmation as
deleting the account (`PasswordConfirmForm`), and offers the data export first. Plans can still be
deleted one at a time too (US-4.4).

---

## Decisions

From the interview, these are settled and not up for re-litigation while implementing:

| Question | Decision |
|---|---|
| First run | A short welcome and a tour through the real screens; both skippable (replaced the setup wizard) |
| Starter templates | **Dropped.** No template library, no starter programs |
| Default plan | No plan is seeded for anyone; the pistol program is not offered at all |
| Recurrence | Real recurring rules: on chosen weekdays every N weeks, or every N days |
| Plan per date | Three modes: one fixed plan, one plan per weekday, or a rotating cycle |
| Missed date in a rotation | The user decides per case: let the plan lapse, or carry it to the next date |
| Editing an occurrence | Apple-Calendar prompt: "Nur dieser Termin" / "Alle künftigen Termine" |
| Series end | Open-ended allowed; optional end date; no retroactive edits to past sessions |
| Session fields | Date, time, type, note. **No** duration, **no** distance, **no** logged actuals |
| Plan ↔ type | A plan belongs permanently to one type; the type is editable from within the plan |
| Multiple plans per type | Required — several Gym plans, scheduled individually |
| Recurrence ↔ plan | A rule decides which plan each date gets: fixed, per weekday, or rotating |
| Plan tab scope | Days with something scheduled plus today, horizontally scrollable, within the month |
| Language | German; seeded English type labels get renamed |

## Competitive notes

What the neighbours do, and what this app should take from them.

- **Hevy / Strong** — routine-centric strength logging: reusable routines, folders, one-tap
  pre-made programs, and scheduling on top. Hevy added algorithmic programming that auto-progresses
  weights (Feb 2026). *Take:* routines (our plans) are reusable objects, scheduled repeatedly, not
  bound to a date. *Leave:* auto-progression, social feed.
- **Intervals.icu / TrainingPeaks** — calendar-first: drag a workout from a library onto a day,
  planned vs. completed side by side, weekly totals, plans applied in bulk. *Take:* the calendar as
  the primary surface, weekly planned-vs-done totals (US-6.2). *Leave:* training-load modelling,
  device sync.
- **Apple Calendar / Google Calendar** — the recurrence UX everyone already knows: flexible
  patterns, and a scope prompt on edit and delete. *Take:* verbatim, minus the "all events"
  (retroactive) option.
- **Fitbod and fitness onboarding generally** — progressive, skippable onboarding: ask the minimum
  that unlocks a useful first screen, teach the rest in place. *Take:* three short steps, all
  skippable, ending on a filled calendar.

## Built so far

1. **No seeded plan** (US-1.1, 7.2) — `defaultPlan()` gone, `emptyPlan()` in its place, `Plan.hip`
   optional, reset clears to empty.
2. **Recurring rules** (US-2.6, 2.7, 2.8) — V4: `recurring_rule`, `recurring_rule_exception`,
   `rule_id`/`occurrence_date` on `planned_session`; weekly-mask and every-N-days patterns;
   materialization on range read; scope-aware move/edit/delete with rule splitting;
   `POST /api/recurring-rules`; `scope` on the planned-session write endpoints, which answer 204 when
   a change hit the rest of a series.
3. **Onboarding** (US-1.2) — first a three-step wizard that wrote real rules, since replaced by a
   welcome and a spotlight tour.
4. **Schedule-driven Plan tab** (US-5.1) — log mode shows only scheduled days of the month with
   month steppers; edit mode still lists plans.
5. **Time on create** (US-2.2) and **German seed labels** (US-3.1, V5).
6. **Plan links survive a plan save** — `planned_session.day_id` was a FK to `day(id)`, which
   `PUT /api/state` deletes and recreates on every save, silently nulling the link. Now stored as
   `day_key`.
7. **Plan modes on a series** (US-2.6, 2.7) — V7: `plan_mode` + `rotation_offset` on
   `recurring_rule`, `recurring_rule_plan` for the per-weekday and per-cycle-step plans. The plan
   for a date is a pure function of the rule and the date, so re-materializing or skipping an
   occurrence never reshuffles the cycle; `rotation_offset` is what lets a split half carry on
   mid-cycle. `rotation=hold|shift` on skip and single-occurrence delete, and
   `GET`/`PUT /api/recurring-rules/{id}` for editing the series itself.
8. **Series are chains** (US-2.7) — V8: `series_id` on `recurring_rule`, and one invariant enforced
   in `splitAt`/`endSeriesAt`: at most one half of a series generates any given date. Halves that
   were already split apart before V8 stay separate series; nothing recorded what they belonged to.
9. **Plan ↔ type binding** (US-4.1, 4.2) — changeset `003`: `day.session_type_id` replaces
   `slot`, backfilled from how each plan was scheduled; type-first pickers; plans grouped by type.
10. **Auto-done on logging** (US-2.4) — the first logged value ticks the session off.
11. **Weekly planned-vs-done strip** (US-6.2) — per KW and type, under the month grid.
12. **Cleanup UI confirmed** (US-3.3, 4.4) — deleting custom types, plans and blocks was already
    wired; the backend now also refuses to delete a type a plan still belongs to.
13. **Statistics** (US-6.3) — per plan and exercise, with records, estimated max and left/right.
14. **Progression, plan import, interval timers** (US-4.8, 4.9, 5.8).
15. **Mail and account** (US-1.1, 1.4, 1.6) — reset codes, invitations and email change by mail;
    admin area instead of public registration.
16. **Calendar feed** (US-2.9) — changeset `015`.
17. **Offline logging** (US-5.9) — changeset `016`.
18. **Exercise library** (US-4.7) — changesets `018`, `020`, `021`.
19. **Warm-up sets** (US-5.7) — changeset `019`.
20. **Supersets and circuits** (US-4.10) — changeset `023`.
21. **Log out everywhere** (US-1.3) — from the logout dialog.
22. **Records while logging** (US-5.10) — message and PR badge on a record set.
23. **A different workout today** (US-2.10) — `rotation` on a single-occurrence plan change.
24. **Plans as PDF** (US-4.11) — built on the server with openhtmltopdf, from the user menu.
25. **Signed-in devices and deleting the account** (US-1.9, 1.10) — changeset `028`; deletion waits
    7 days, with a mailed restore link.
26. **History list** (US-6.1) — "Verlauf" in the user menu.
27. **Data export** (US-7.1) — plans in the import format, logs as CSV or JSON.
28. **Start over** (US-7.2) — "Alle Daten löschen" in the Konto sheet.

## Still open

1. **Calendar writes offline** (US-5.9) — planning or ticking off a session still needs a
   connection.
2. **Extra warm-up sets while logging** (US-5.7) — only the planned count can be logged.

## Resolved

- **Language:** German only. No i18n layer, no language switch — new copy is written in German like
  the rest of the app.
- **Month boundaries:** the strip stays inside one month. At the end of it, a small arrow button
  labelled "nächster Monat" moves on (and its mirror image for the previous month).
