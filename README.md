# Training Tracking

Personal training PWA, in German: a calendar for planning sessions and a diary for logging workouts. Installs on iPhone as a home-screen app, no App Store or Apple Developer account needed. Supports several accounts, each with its own data. Everything lives in a Postgres database behind a small Java backend. The app keeps a copy on the device, so it opens and logs workouts without signal and sends them once it has a connection again.

## What it does

- **Calendar** — plan sessions per day, once or as a series (weekly on chosen weekdays, or every N days, optionally ending). Move, skip or delete one occurrence or everything from there on, Apple-Calendar style. Under the month grid, a weekly strip shows planned against done per activity ("Kraft 2/3"). A secret subscription link shows the sessions in Apple, Google or Proton Calendar.
- **Activities** — seeded types (Laufen, Kraft, Bouldern, …) plus your own, each with a color.
- **Workout plans** — optional, for activities that have structure. A plan belongs to one activity and holds blocks of exercises: bilateral or left/right sets, eight units (kg, Band, Sek., kcal, …) or an interval timer with beeps, warm-up sets, notes, a description and setup photos. Exercises can be picked from a built-in library or shared with other accounts, and whole plans imported from JSON. An exercise can carry a planned progression (W1, W2, …, Taper), each step optionally changing sets and reps; while logging it is rated leicht / mittel / schwer, and in a new week the app offers to move up a step. Neighbouring exercises can be linked into a superset or circuit, done in turns with an optional rest timer after each round. A series can carry one fixed plan, one per weekday, or a rotation.
- **Logging** — open a scheduled session, tap a set, enter the value (and, for kg and band exercises, optionally the reps done); the previous value for that set is shown alongside. The first logged value marks the session as done. A working set that beats every earlier one — best set, estimated max, or best weight for a rep count done before — is celebrated with a message and a PR badge.
- **Statistics** — per plan and exercise: best set and average over time, volume and estimated max where reps were logged, personal records, left/right comparison; plus planned against done per week. Ranges from 4 weeks to everything; side by side on tablet and laptop.
- **Onboarding** — a fresh account opens on a short welcome (what the app is for, in three points) and a spotlight tour through the real screens; both are skippable and can be replayed from the user menu.
- **Accounts** — no public sign-up: an admin invites people by mail. Password reset and email change go through a code sent by mail.
- **Neuigkeiten** — after a release, the app opens once on what changed, taken from the GitHub release notes; the last few releases stay available in the user menu, next to the running version.

How the pieces relate: an **activity type** says *what kind* of session it is; a **planned session** (or a **series** generating them) says *when*; a **plan** says *which exercises*, and is only offered for sessions of its own type.

Status per user story, and what is still open, is tracked in [`docs/USER_STORIES.md`](docs/USER_STORIES.md).

## Stack

- Frontend: React 19 + TypeScript + SCSS modules, built with Vite; `vite-plugin-pwa` for the manifest and service worker.
- Backend: Java 21, Spring Boot 4 (Web, Data JPA, Security with JWT access + refresh tokens), Liquibase, Postgres 16.

## Layout

| Path | Purpose |
|---|---|
| `frontend/` | The React app (everything below `frontend/` in this table) |
| `frontend/index.html` | Vite entry point |
| `frontend/src/App.tsx` | Top-level component, wires state to the page |
| `frontend/src/components/` | One folder per UI component, each with its `.tsx` and a co-located `.module.scss` |
| `frontend/src/hooks/` | `useTrainingState` (plans + logs, saved as one document), `usePlannedSessions` (calendar, types, series), `useTimers` / `useIntervalTimer` (interval timers) |
| `frontend/src/state/` | Pure, unit-tested logic: plan edits (`planOps`), logs (`logOps`), weekly totals (`weekTotals`), statistics (`stats`), progression (`progression`), plan import (`planImport`), offline merge (`syncMerge`), timer schedule (`timerOps`) |
| `frontend/src/api/` | Typed calls against the backend; `base.ts` owns auth, refresh and error handling, `offlineStore.ts` keeps the device copy |
| `frontend/src/auth/` | Login state and token storage |
| `frontend/src/telemetry/` | Optional browser telemetry (API traces, Web Vitals, JS errors), loaded as its own chunk; `scrub.ts` keeps URLs to route templates |
| `frontend/src/styles/` | Design tokens as CSS custom properties (`global.scss`) + the primitives components compose from (`shared.module.scss`) |
| `frontend/public/` | Static assets served as-is: icons, and inputs to the PWA plugin |
| `frontend/vite.config.ts` | Build config, incl. the PWA plugin |
| `backend/` | Spring Boot REST API + Liquibase-managed Postgres schema — see [`docs/BACKEND.md`](docs/BACKEND.md) |
| `docker-compose.yml` | Local stack: Postgres + backend + frontend |
| `deploy/` | Raspberry Pi deployment: compose stack, nginx reverse proxy, Cloudflare tunnel, backup script, auto-deploy timer; `deploy/observability/` holds the telemetry backends (Prometheus, Tempo, Loki), Grafana datasources, the dashboard and the alert rules |
| `.github/workflows/ci.yml` | Lint, tests, build and telemetry config checks on pull requests into `main`; the same plus the e2e smoke test into `release` (tags on `release` auto-deploy to the Pi) |
| `docs/SETUP.md` | Feature-branch workflow, install on iPhone, backups (German) |
| `docs/BACKEND.md` | Running and configuring the backend + database |
| `docs/DEPLOY-PI.md` | Self-hosting the whole stack on a Raspberry Pi behind a Cloudflare tunnel |
| `docs/NEXT-RELEASE.md` | To-do list of the manual steps the next release needs on the Pi (new settings, checks); PRs add theirs |
| `measurements/` | Numbers measured on the Pi over time (startup, memory, disk use), one table per topic |
| `docs/USER_STORIES.md` | What the app should do, and how much of it is built |
| `docs/INTERVAL_TIMER.md` | Design record of the interval timer |
| `frontend/public/plan-import.md` | The JSON format for importing plans, written so an AI can produce it; downloadable in the import sheet next to `plan-import-example.json` |
| `docs/Trainingsplan_v6.md` | The training plan the app was originally built around (German) |
| `AGENTS.md` | Conventions and the verification checklist for AI coding agents |

## Setup

1. Start the backend: see [`docs/BACKEND.md`](docs/BACKEND.md) (quickest path is `docker compose up --build`).
2. Frontend, for local development:
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
   The dev server runs on `http://localhost:5500` (matches the backend's default CORS allowlist). `npm run build` produces a static `frontend/dist/` you can serve anywhere.
3. Deploying: [`docs/DEPLOY-PI.md`](docs/DEPLOY-PI.md) — the Pi rebuilds itself on every published release (`vX.Y.Z` tag). Installing on an iPhone: [`docs/SETUP.md`](docs/SETUP.md).

## Checks

```bash
cd frontend && npm run lint && npm test && npm run build   # frontend
cd backend && ./mvnw test                   # backend (needs Docker: starts its own Postgres)
cd frontend && npm run e2e:up && npm run test:e2e   # end-to-end smoke test against the Pi stack on :8095
```

`npm run e2e:up` starts a throwaway copy of the Pi stack (`deploy/docker-compose.e2e.yml`, project
`training-e2e`, database in a tmpfs) and recreates it on every run; `npm run e2e:down` stops it.
Before the first run, install the browser with `npx playwright install chromium`.

## Data and backups

Data lives in the Postgres database the backend is configured against — nothing personal is stored in this repo; the app keeps only a working copy on the device for offline use. The app has no export of its own, so back up the database: on the Pi, [`deploy/backup.sh`](deploy/backup.sh) runs a nightly `pg_dump`, test-restores it, and a Mac pulls new dumps off the Pi hourly (see [`docs/DEPLOY-PI.md`](docs/DEPLOY-PI.md)); anywhere else, schedule a `pg_dump` yourself.

Schema changes ship as Liquibase changesets that the backend applies on startup. Take a backup before deploying a new version against a database that holds real data.
