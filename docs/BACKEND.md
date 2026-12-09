# Backend + Database

The frontend (the React app in `frontend/`) is a thin client: it reads and writes the whole app state — plan and logged workouts — through one REST API, `GET`/`PUT /api/state`, backed by Postgres. Postgres is the source of truth. The app keeps a copy per account in the browser's IndexedDB, so it opens and logs without a connection, and sends what was logged offline once it has one again — see [Saving and offline edits](#saving-and-offline-edits).

## Quick start (Docker)

```bash
docker compose up --build
```

This starts Postgres, the backend and the built frontend (served by nginx on `http://localhost:5500`). Liquibase applies the schema automatically on startup. The API is then at `http://localhost:8080/api`.

Telemetry is off in this stack. To see it in a local Grafana, start the `observability` profile as described in [`docs/SETUP.md`](SETUP.md#telemetrie-lokal-ansehen).

## Running without Docker

Requires Java 21 and a running Postgres instance.

```bash
cd backend
createdb training_tracking   # or point DB_* env vars at an existing instance
./mvnw spring-boot:run
```

### Configuration (environment variables)

| Variable | Default | Purpose |
|---|---|---|
| `DB_HOST` | `localhost` | Postgres host |
| `DB_PORT` | `5432` | Postgres port |
| `DB_NAME` | `training_tracking` | Database name |
| `DB_USER` | `training` | Database user |
| `DB_PASSWORD` | `training` | Database password |
| `SERVER_PORT` | `8080` | Port the API listens on |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5500,http://127.0.0.1:5500` | Comma-separated origins allowed to call the API from a browser |
| `JWT_SECRET` | a dev-only placeholder | Signs the access tokens. Must be set to a long random value in production; the Pi compose refuses to start without it |
| `JWT_ACCESS_TTL` | `PT15M` | How long an access token is valid (ISO-8601 duration) |
| `JWT_REFRESH_TTL` | `P30D` | How long a refresh token is valid after each refresh; see [Sessions](#sessions) |
| `REFRESH_COOKIE_SECURE` | `true` | `Secure` flag on the refresh cookie. Off only for a local stack on plain http: not every browser keeps a `Secure` cookie from `http://localhost` — `docker-compose.yml` turns it off |
| `JWT_MAX_SESSION` | `P90D` | Longest a login lasts (ISO-8601 duration), however often it refreshes; see [Sessions](#sessions). `deploy/docker-compose.pi.yml` doesn't pass it on, so the Pi uses the default |
| `MAIL_HOST` | *(empty)* | SMTP host for password reset codes, invitations, email-change codes and notices, and account-deletion notices; empty means no mail is sent |
| `MAIL_PORT` | `587` | SMTP port (STARTTLS) |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | *(empty)* | SMTP login |
| `MAIL_FROM` | *(empty)* | Sender address of every mail the app sends |
| `MAIL_FROM_NAME` | *(empty)* | Sender name shown in the inbox; empty sends from the bare address |
| `MAIL_CONTACT` | *(empty)* | Address for questions, named in every mail's footer; empty leaves the line out |
| `PASSWORD_RESET_LOG_CODE` | `false` | Logs the reset code when `MAIL_HOST` is empty. Local development only — `docker-compose.yml` turns it on |
| `INVITATION_LOG_LINK` | `false` | Logs the invitation link when `MAIL_HOST` is empty. Local development only — `docker-compose.yml` turns it on |
| `EMAIL_CHANGE_LOG_CODE` | `false` | Logs the code confirming a new email address when `MAIL_HOST` is empty. Local development only — `docker-compose.yml` turns it on |
| `ACCOUNT_DELETION_LOG_LINK` | `false` | Logs the link restoring a deleted account when `MAIL_HOST` is empty. Local development only — `docker-compose.yml` turns it on |
| `APP_PUBLIC_URL` | `http://localhost:5500` | Where the app is opened in a browser; invitation links and calendar-feed links (`APP_PUBLIC_URL/api/calendar/<token>.ics`) point here |
| `ADMIN_EMAILS` | *(empty)* | Comma-separated addresses made admins on startup — see [Accounts and admins](#accounts-and-admins) |
| `RATE_LIMIT_CLIENT_IP_HEADER` | *(empty)* | Header holding the real client address for the auth rate limit; empty uses the socket address. Set only behind a proxy that always overwrites it — the Pi deploy uses `CF-Connecting-IP` |
| `IMAGES_MAX_COUNT` | `200` | Exercise photos one user may store |
| `IMAGES_MAX_TOTAL_SIZE` | `100MB` | Total size of the exercise photos one user may store |
| `MANAGEMENT_PORT` | `8081` | Port of the health endpoints, see [Telemetry and health](#telemetry-and-health) |
| `OTEL_SDK_DISABLED` | `true` (off) | `false` exports traces over OTLP |
| `OTEL_METRICS_EXPORTER` | `none` (off) | `otlp` exports metrics over OTLP |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | *(unset)* | OTLP/HTTP endpoint for both, without `/v1/…`, e.g. `http://otel-collector:4318` |
| `OTEL_METRIC_EXPORT_INTERVAL` | `60000` | Milliseconds between metric exports |
| `OTEL_RESOURCE_ATTRIBUTES` | *(empty)* | Extra resource attributes, e.g. `deployment.environment.name=production` |
| `APP_VERSION` | `dev` | `service.version` on every span and metric; `deploy/auto-deploy.sh` sets it from the release tag |

## Pointing the frontend at the backend

The frontend calls `window.API_BASE` if it's set before the app loads, otherwise `VITE_API_BASE` at build time, otherwise it defaults to `http://localhost:8080/api`. For a deployed build, set `window.API_BASE` in `frontend/index.html` — it just needs to run before `main.tsx`, so anywhere in `<head>` works:

```html
<script>window.API_BASE = 'https://your-backend-host/api';</script>
```

The Pi deploy doesn't need this: nginx serves the app and the API from one origin and the build
sets `VITE_API_BASE=/api`. Its Content-Security-Policy (`deploy/security-headers.conf`) blocks
inline scripts, so this snippet would not run there.

And add the frontend's origin to `CORS_ALLOWED_ORIGINS` on the backend. The local dev server (`npm run dev`) runs on `http://localhost:5500`, which is already in the default allowlist (see the table above).

## Schema

Migrations are managed by [Liquibase](https://docs.liquibase.com/), which Spring Boot runs on
startup (`spring.liquibase` in `application.yml`):

| Path | Purpose |
|---|---|
| `db/changelog/db.changelog-master.xml` | Root changelog — no changesets of its own, just the ordered `<include>` list |
| `db/changelog/changes/001-init-schema.sql` | The whole schema in one changeset |
| `db/changelog/changes/002-exercise-image.sql` | Setup photos: the `exercise_image` table and `exercise.image_id` |
| `db/changelog/changes/003-day-session-type.sql` | Plans belong to a session type: `day.session_type_id` (backfilled), `day.slot` dropped |
| `db/changelog/changes/004-password-reset-token.sql` | Hashed one-time codes for "Passwort vergessen?" — see [Passwords](#passwords) |
| `db/changelog/changes/005-exercise-image-list.sql` | Several ordered photos per exercise: `exercise_image_link`, backfilled from `exercise.image_id` |
| `db/changelog/changes/006-session-value-reps.sql` | Optional reps per logged set: `session_value.reps` (1–999) |
| `db/changelog/changes/007-intervals.sql` | `kcal` as an exercise type, progression steps (`exercise_step`, `exercise.current_step`), effort ratings (`session_rating`) |
| `db/changelog/changes/008-step-target.sql` | Optional target value per progression step (`exercise_step.target`) |
| `db/changelog/changes/009-interval-timer.sql` | Interval timers per user (`interval_timer`), `interval` as an exercise type, `exercise.timer_id` — see [`INTERVAL_TIMER.md`](INTERVAL_TIMER.md) |
| `db/changelog/changes/010-interval-timer-steps.sql` | Several work/rest intervals per round (`interval_timer_step`); drops `interval_timer.work_sec` / `rest_sec` |
| `db/changelog/changes/011-interval-timer-step-name.sql` | Optional exercise name per interval (`interval_timer_step.name`) |
| `db/changelog/changes/012-user-email-lower-unique.sql` | Email addresses unique regardless of case (`uq_user_email_lower`) |
| `db/changelog/changes/013-admin-invitation.sql` | `user.is_admin`, `user.status`, `user.last_login_at`, and the `invitation` table — see [Accounts and admins](#accounts-and-admins) |
| `db/changelog/changes/014-email-change-request.sql` | Hashed one-time codes confirming a new email address — see [Email address](#email-address) |
| `db/changelog/changes/015-calendar-feed.sql` | Hashed token of each account's calendar feed link — see [Calendar feed](#calendar-feed) |
| `db/changelog/changes/016-user-state-revision.sql` | Save counter per user (`user.state_revision`) — see [Saving and offline edits](#saving-and-offline-edits) |
| `db/changelog/changes/017-refresh-token-family.sql` | `refresh_token.family_id` and `rotated_at`, for reuse detection — see [Sessions](#sessions) |
| `db/changelog/changes/018-exercise-library.sql` | Built-in and user-created exercises to copy into a plan (`library_exercise`) — see [Exercise library](#exercise-library) |
| `db/changelog/changes/019-warmup-sets.sql` | Warm-up sets: planned count `exercise.warmup_sets` (0–10), `session_value.kind` (`work` / `warmup`) in the primary key |
| `db/changelog/changes/020-library-exercise-image.sql` | Ordered setup photos of an own library entry (`library_exercise_image`) — see [Exercise library](#exercise-library) |
| `db/changelog/changes/021-library-photo.sql` | `exercise_image.user_id` nullable: `NULL` is a library photo of a built-in entry — see [Exercise library](#exercise-library) |
| `db/changelog/changes/022-refresh-token-family-start.sql` | `refresh_token.family_started_at`, backfilled from each family's oldest token, so `JWT_MAX_SESSION` can cap a login — see [Sessions](#sessions) |
| `db/changelog/changes/023-exercise-group.sql` | Supersets and circuits: `exercise_group` per block (client key, rest after each round), `exercise.group_key` pointing at it within the same block |
| `db/changelog/changes/024-external-ids.sql` | A random `external_id` UUID on `user`, `session_type`, `planned_session`, `recurring_rule`, `interval_timer` and `library_exercise` — see [External ids](#external-ids) |
| `db/changelog/changes/025-exercise-rest.sql` | Rest after each set of an exercise on its own: `exercise.rest_sec` (0–600, 0 = none) |
| `db/changelog/changes/026-block-kind.sql` | Block kinds as rows (`block_kind`): the six defaults plus each account's own; `block.kind` becomes `block.block_kind_id`, backfilled — see [Block kinds](#block-kinds) |
| `db/changelog/changes/027-recurring-rule-interval-weeks.sql` | Weekly series every N weeks: `recurring_rule.interval_weeks` (1–52) and `week_anchor`, the Monday of a week the series trains in, so a split never flips the rhythm; backfilled from `start_date` |
| `db/changelog/changes/028-account-sessions-deletion.sql` | `refresh_token.user_agent` for the session list; status `deletion_pending` with `user.deletion_due_at`, and the hashed restore links in `account_restore_token` — see [Deleting your own account](#deleting-your-own-account) |
| `liquibase.properties` | Datasource for the `liquibase-maven-plugin` only; the app itself uses `application.yml` |

`001-init-schema.sql` is the flattened end state of the eight incremental Flyway migrations that
came before it, verified by diffing a database built from it against one built by replaying
V1–V8 — same tables, columns, constraints, indexes and seeded `session_type` ids. It's a
[formatted SQL changelog](https://docs.liquibase.com/concepts/changelogs/sql-format.html): plain
SQL apart from the `--changeset` marker comments, so it also runs on its own against an empty
database, without Liquibase in the picture at all:

```bash
psql -d training_tracking -f backend/src/main/resources/db/changelog/changes/001-init-schema.sql
```

What it creates, with the tables later changesets hang off it:

Table and column names are singular throughout — one row is one user, one day, one exercise — so a
table is named after the thing a row holds. `"user"` is a reserved word in PostgreSQL and is always
double-quoted; its entity carries a backtick-quoted `@Table` name that Hibernate rewrites into the
dialect's quote character.

- `"user"`, `refresh_token` — accounts; refresh tokens are stored hashed so they stay revocable, grouped into the family of the login they came from, and deleted by the nightly cleanup once expired (see [Sessions](#sessions)).
- `day`, `block`, `exercise`, `warmup_item` — the training plan; every block belongs to exactly one day, and every day (a plan) to one `session_type`. Later: progression steps (`exercise_step`, 007), photos (`exercise_image`, `exercise_image_link`, 002/005) interval timers (`interval_timer`, `interval_timer_step`, 009/010) and supersets/circuits (`exercise_group`, 023).
- `session`, `session_warmup`, `session_value` — logged workouts: one `session` row per date+day, with checked-off warmup items and per-set logged values hanging off it. Later: per-exercise effort ratings (`session_rating`, 007) and warm-up sets told apart from working sets by `session_value.kind` (019).
- `session_type`, `recurring_rule`, `recurring_rule_plan`, `recurring_rule_exception`, `planned_session` — the calendar: activity kinds, repeating series and the sessions they generate.
- Added later: `password_reset_token` (004), `invitation` (013), `email_change_request` (014), `calendar_feed` (015), `library_exercise` and `library_exercise_image` (018/020), `block_kind` (026), `account_restore_token` (028).

### Adding a change

Add a file under `db/changelog/changes/` and one `<include>` line to the master changelog. Do not
edit a changeset that has already been deployed — Liquibase stores a checksum per changeset in
`DATABASECHANGELOG` and refuses to start when a deployed one no longer matches.

Useful commands (they need `liquibase.properties` to point at the right database):

```bash
cd backend
./mvnw liquibase:status         # what would be applied
./mvnw liquibase:updateSQL      # print the DDL instead of running it
./mvnw liquibase:rollback -Dliquibase.rollbackCount=1
```

### Adopting it on a database that already has the schema

The baseline changeset carries a
[precondition](https://docs.liquibase.com/concepts/changelogs/preconditions.html) — "run only if
there is no `"user"` table" — with `onFail:MARK_RAN`. A database that was already migrated by Flyway
therefore records the changeset as run without re-executing it, and starting the backend is all it
takes. The leftover `flyway_schema_history` table is unused after that and can be dropped.

If you'd rather be explicit, `./mvnw liquibase:changelogSync` does the same marking without
starting the application.

Every `PUT /api/state` call replaces the user's plan and logs — `day`, `block` with its `exercise_group`s, `exercise` with its steps and photo links, `warmup_item`, `session`, `session_warmup`, `session_value`, `session_rating` — in one transaction; accounts, session types, the calendar tables and timers are untouched (the app always saves the whole state at once, so there's no partial-update path to reconcile). Deleting an exercise from the plan also deletes its historical logged values, since they no longer have anything valid to reference.

### Saving and offline edits

| Call | Answer |
|---|---|
| `GET /api/state` | `200 {plan, logs, revision}` |
| `PUT /api/state {plan, logs, revision}` | `200 {revision}`, the revision the next save is based on; `409` when `revision` differs from the stored one |

`revision` counts the user's saves (`user.state_revision`). A save names the revision it was read at, and a device that was offline while another one saved gets `409` instead of overwriting that save. The app then reads the newer state, puts its own edits on top — per workout (date and plan) and per plan, its own version where it changed one — and saves again. A save without `revision` skips the check, for an installed app still running code from before it. Saves of one user run one after another, since each locks the user's row first.

Each plan in the payload names its `sessionTypeId`. A type that is neither a seeded global nor one of the caller's own is rejected with `404`, the same answer the planned-session endpoints give, and `DELETE /api/session-types/{id}` answers `409` while a plan, a planned session or a series still uses the type. An exercise's `timerId` must name one of the caller's own timers, or the save is rejected with `400`. A block names its kind by `kindId`, a default or one of the caller's own; anything else is rejected with `400` (see [Block kinds](#block-kinds)).

### External ids

Every id the API hands out or takes — in a body, in a path, and the access token's `sub` — is the
row's `external_id`, a random UUID. The `BIGSERIAL` keys count up, so they would tell a client how
many users or rows exist and invite guessing; they stay inside the backend, as do foreign keys such
as `day.session_type_id`, which `StateService` translates in both directions. Each request looks up
the account behind the token's `sub`. An id that isn't a UUID answers `400`; one that belongs to
someone else answers `404`, like one that doesn't exist.

### Block kinds

A block's kind (Hüfte, Kraft, …) works like an activity: the six defaults are everyone's and can't
be changed, and every account can add up to 50 kinds of its own, each with a label and a colour.

| Call | Answer |
|---|---|
| `GET /api/block-kinds` | `200 [{id, key, label, color, custom}]`, the defaults first |
| `POST /api/block-kinds {label, color}` | `201`; `409` for a label already in the list, a default's included (any case); `422` past 50 own kinds |
| `PUT /api/block-kinds/{id} {label, color}` | `200`, renames and recolours an own kind; `404` for a default or someone else's |
| `DELETE /api/block-kinds/{id}` | `204`; `409` while a block uses it; `404` for a default or someone else's |

`color` is `#rrggbb` (stored lower-case), since the app and the plan PDF put it into a style.
`key` is set only on the defaults (`huefte`, `skill`, `kraft`, `explosiv`, `core`, `ausdauer`): a
block in `/api/state` carries `kindId` and, for a default, also that `key` as `kind`. That keeps an
installed app running code from before kind ids working: it reads and sends `kind`, and a save that
names a block's kind only by `kind` is taken as that default. The exercise library's `blockKind`
suggestion stays one of the six keys, since a shared entry can't point at one account's own kind.

The calendar (`/api/session-types`, `/api/planned-sessions`, `/api/recurring-rules`) and the interval timers (`/api/timers`, see [`INTERVAL_TIMER.md`](INTERVAL_TIMER.md)) have their own endpoints; [`USER_STORIES.md`](USER_STORIES.md) (E2) describes how series, scopes and rotations behave.

## Passwords

| Call | Answer |
|---|---|
| `POST /api/auth/password-reset/request {email}` | `202`, always |
| `POST /api/auth/password-reset/confirm {email, code, newPassword}` | `204`, or `400` for any bad, used, expired or locked code |
| `POST /api/account/password {currentPassword, newPassword}` (bearer token) | `204`, or `400` for a wrong current password |

A reset request for a known address stores a 6-digit code — BCrypt-hashed, valid 15 minutes —
in `password_reset_token` and mails it; an unknown address gets the same `202` and nothing else,
so the endpoint can't be used to probe which addresses are registered. The answer also takes about
as long either way: a code is hashed on every path, and the mail goes out only after the commit, on
another thread (`PasswordResetMailer`), with 10-second SMTP timeouts. Only a user's newest code
counts, it locks after 5 wrong guesses, and at most 3 codes are issued per account and hour.

Both a reset and a change revoke every refresh token of the account, so each device has to log in
again with the new password; an access token already issued stays valid until it expires (15
minutes by default). `/api/account` sits outside `/api/auth/**` on purpose: the latter is open to
anonymous callers.

### Sessions

| Call | Answer |
|---|---|
| `POST /api/auth/login {email, password}` | `200` with the access token, and the refresh token as a cookie |
| `POST /api/auth/refresh` (refresh cookie) | `200` with a new access token and a rotated cookie, or `401` |
| `POST /api/auth/logout` (refresh cookie) | `204`, revokes the token and clears the cookie |
| `POST /api/account/logout-all` (bearer token) | `204` |
| `GET /api/account/sessions` (bearer token) | `200 [{id, userAgent, startedAt, lastActiveAt, current}]`, newest activity first |
| `DELETE /api/account/sessions/{id}` (bearer token) | `204`; `404` for a session that isn't the caller's or has ended, `409` for the caller's own |

The refresh token never appears in a response body: it is the `refreshToken` cookie,
`HttpOnly; Secure; SameSite=Strict; Path=/api/auth`, so no script on the page can read it and only
the auth calls carry it. Accepting an invitation sets it too, and revokes the session the browser
was still signed in with. The frontend sends its auth calls with `credentials: 'include'`, which
lets the dev server on another origin receive the cookie (CORS allows credentials for the listed
origins).

Logging out everywhere revokes every refresh token of the account, the calling device's included;
as after a password change, an access token already issued stays valid until it expires.

A session is a token family, listed by its one live token: `id` is the family id, `startedAt` the
login, `lastActiveAt` the last refresh. `userAgent` is the request's `User-Agent` header, stored
with every issued token (`refresh_token.user_agent`, trimmed and cut to 256 characters) for display
only; sessions from before changeset 028 get theirs at their next refresh. Calls outside
`/api/auth` never see the refresh cookie, so the access token names its family in a `sid` claim,
which marks the caller's own session as `current`. An access token from before that claim marks
none. Ending a session revokes its family, so that device is signed out at its next refresh; the
caller's own session ends by logging out, which also clears the cookie.

Each refresh swaps the token for a new one of the same family — the chain one login rotates
through. A rotated token that comes back means a copy exists, so the refresh is refused and the
whole family revoked (RFC 9700 §4.14.2): that one session ends, on whichever side holds the newer
token, and the account's other devices stay signed in. The backend logs a warning with the user's
external id and the family id. A logged-out token coming back is only refused. Rotation claims the token with a
single conditional `UPDATE`, so of two refreshes racing with one token only one succeeds — and the
other then counts as reuse. Tabs of one browser therefore take turns (`navigator.locks` in
`authClient.refresh`), so each refreshes with the cookie the one before it received.

Each refreshed token is valid for another 30 days (`app.jwt.refresh-token-ttl`), but never past
`family_started_at` + `JWT_MAX_SESSION` (90 days by default): a login ends then however often it
refreshes, so a copied token can't be kept alive forever by refreshing it before the real device
does — the case reuse detection never sees. The device then gets a `401` and asks for the
password again.

`TokenCleanup` runs daily at 04:15 Europe/Zurich (`app.token-cleanup.cron` and `.zone`). It deletes
refresh tokens past their expiry, reset codes and email-change requests older than a day, and the
accounts whose [deletion](#deleting-your-own-account) grace period is over. A
revoked refresh token is kept until it expires, so a rotated token presented again is still recognised;
a code is kept well past the hour the per-account request limit counts. Invitations aren't touched: the admin list shows
each account's newest one, expired or not.

### Rate limits

Because `/api/auth/**` is open to anyone, its endpoints are throttled per client IP, before any
password or code is hashed. Over the limit the answer is `429` with a `Retry-After` header.

| Endpoints | Attempts per client |
|---|---|
| `POST /api/auth/login` | 10 per 15 minutes |
| `POST /api/auth/password-reset/request` and `/confirm` | 10 per hour, together |
| `POST /api/auth/invitation/lookup` and `/accept` | 10 per hour, together |
| `POST /api/auth/account-restore/lookup` and `/confirm` | 10 per hour, together |

Every attempt counts, successful or not. Refresh and logout aren't limited, so an ordinary session
is never locked out. The counts live in memory, so a restart resets them. The limits are under
`app.rate-limit` in `application.yml`; see `RATE_LIMIT_CLIENT_IP_HEADER` above for running behind a
proxy.

## Email address

| Call (bearer token) | Answer |
|---|---|
| `POST /api/account/email/request {newEmail, currentPassword}` | `202`; `400` for a wrong current password, `409` for an address that belongs to any account (your own too), `429` after 3 requests in an hour |
| `POST /api/account/email/confirm {code}` | `200 {email}`; `400` for any bad, used, expired or locked code, `409` if the address was taken in the meantime |

A request stores a 6-digit code in `email_change_request` under the same rules as a reset code —
BCrypt-hashed, valid 15 minutes, only the newest counts, locked after 5 wrong guesses — and mails it
to the **new** address after the commit (`EmailChangeMailer`). The new address is normalised like a
login, and checked again on confirm, since an admin may have invited it in between. Unlike the
anonymous reset request, these answers say what went wrong: only the logged-in owner sees them.

## Display name

| Call (bearer token) | Answer |
|---|---|
| `PUT /api/account/display-name {displayName}` | `200 {displayName}`; `400` for more than 255 characters |

The name is trimmed, and a blank or missing one is stored as `null`, so the app shows the address
instead. Other devices get the new name with their next refresh, whose answer carries it.

Confirming changes `user.email`, then mails a notice to the **old** address naming the new one, so a
change made from a hijacked session doesn't go unnoticed. The session stays open: refresh tokens are
kept, and the next refresh hands out an access token with the new address.

## Calendar feed

A read-only `.ics` feed of the account's planned sessions, for subscribing in any calendar app —
Proton, Google, Apple ("Kalender abonnieren" in the user menu).

| Call | Answer |
|---|---|
| `GET /api/account/calendar-feed` (bearer token) | `200 {url: null, createdAt}`, or `204` when the account has no feed |
| `POST /api/account/calendar-feed` (bearer token) | `200 {url, createdAt}`; any earlier link stops working |
| `DELETE /api/account/calendar-feed` (bearer token) | `204`; the link stops working |
| `GET /api/calendar/{token}.ics` (no login) | `200 text/calendar`, `Cache-Control: no-store`; `404` for an unknown, replaced or revoked link, or a deactivated account |

The calendars fetch the feed from their own servers and can't log in, so the link itself is the
credential: a 32-byte random token, stored only as a SHA-256 hash in `calendar_feed` (one row per
account), never the JWT. The URL is therefore shown once, right after it's made; after that the app
can only offer a new one. Unlike an invitation link the token sits in the path, since the calendar's
server has to send it, so it does show up in Cloudflare's logs — acceptable for a link that only
reads and is replaced in one tap. The Pi's nginx logs it as `/api/calendar/{token}.ics`, and the
telemetry collector masks it in any other log line, so it never reaches Loki.

The feed covers 30 days back to 180 days ahead and leaves out skipped sessions. Reading it
materializes series occurrences like any calendar read. Times are stored without a zone; the feed
reads them in `app.calendar-feed.zone` (Europe/Zurich) and writes them as UTC, so no `VTIMEZONE`
block is needed. A session with a time lasts an hour, one without is an all-day event. Proton is the
strictest reader, so `IcsWriter` keeps to RFC 5545: CRLF line endings, lines folded at 75 octets
without splitting a character, and escaped text values.

## Plan PDF export

Chosen plans as one PDF file to print or share ("Pläne als PDF" in the user menu). The backend
renders it so the app gets a real download: an installed iOS PWA handles the print dialog badly.

| Call | Answer |
|---|---|
| `POST /api/plans/export {dayKeys, warmup, notes, logColumns}` (bearer token) | `200 application/pdf`, `Content-Disposition: attachment; filename="Trainingsplaene-<date>.pdf"`, `Cache-Control: no-store`; `400` for an empty list, more than 50 keys, or any key that isn't one of the caller's plans |

Plans are named by the client's `day_key`, since `PUT /api/state` recreates their rows on every
save. Someone else's key reads like an unknown one, and either refuses the whole request. The options
add the warm-up list to every plan, notes with descriptions and step texts, and empty boxes per set
for logging by hand; all are off unless sent. Photos are left out.

`PlanPdfRows` words each exercise the way the app shows it (sets per side, warm-up sets, the current
progression step and the next, groups lettered A1/A2 with the group's rest, the timer of an
interval). Each block is headed by its kind's label and marked with its colour from `block_kind`,
own kinds included. `PlanPdfLayout` writes XHTML from `pdf/plans.html` like the mails, with every user
string escaped and characters XML can't hold dropped. `PlanPdfRenderer` renders it with
openhtmltopdf (LGPL, the maintained `io.github.openhtmltopdf` fork) and embeds Inter (SIL OFL,
`pdf/fonts/LICENSE.txt`) subset to the characters used. It has no other font, so a character Inter
lacks (an emoji, CJK) can't print, but the export still succeeds; in exchange PDFBox never scans
the system's fonts. The document is read in one short transaction and rendered after it, so
rendering holds no database connection. The date on it and in the file name is today in
`app.plan-export.zone` (Europe/Zurich).

## Accounts and admins

An account is `invited`, `active`, `deactivated` or `deletion_pending` (`user.status`). Only an
`active` one can log in, refresh or ask for a reset code; the others get the same `401` as a wrong
password.

There is no public registration: admins (`user.is_admin`) create accounts by email, in the app
under "Benutzer verwalten" in the user menu. The accounts in `ADMIN_EMAILS` become admins on
startup; an address there without an account yet is created as an invited admin and mailed an
invitation. Until it is accepted, a start sends a new one only when the last link expired or
couldn't be mailed, so a restart never retires a link that is still in the inbox. Taking an
address off the list doesn't take the flag away. An admin who changes their own address has to
change it in `ADMIN_EMAILS` too, or the next start creates a new invited admin for the old one.

| Call (admin bearer token) | Answer |
|---|---|
| `GET /api/admin/users` | every account: email, display name, status, admin, created, last login, invitation expiry, deletion date |
| `POST /api/admin/users {email, displayName?}` | `201 {user, invitationUrl}`, or `409` for a known address |
| `POST /api/admin/users/{id}/invitation` | a fresh invitation, `409` unless the account is invited |
| `POST /api/admin/users/{id}/deactivate` / `reactivate` | the account, `409` from the wrong state or on your own account |
| `DELETE /api/admin/users/{id} {confirmEmail}` | `204`; `400` unless `confirmEmail` repeats the address, `409` on your own account. Also removes a `deletion_pending` account at once |

`/api/admin/**` is checked against the database on every call (`AdminAccess`), not against the
access token, so taking the flag away or deactivating an admin takes effect at once: anonymous
callers get `401`, everyone else who isn't an active admin `403`. The answers carry account metadata
only — never plans, logs or pictures. Deactivating revokes the account's refresh tokens (an access
token already issued stays valid until it expires); deleting removes the account and all its data,
child tables first rather than by `ON DELETE CASCADE`, which in Postgres can reach `session_type`
before the rows that `RESTRICT` it. The address to confirm a delete goes in the body, so it stays
out of access logs.

An invitation is a 32-byte random token, stored as a SHA-256 hash in `invitation` and valid for 7
days. Only an account's newest invitation is honoured, so sending another retires the earlier
link. The link is `APP_PUBLIC_URL/#invite=<token>`: a fragment, which the browser never sends to
the server, so opening it leaves no token in the nginx or Cloudflare logs. The invitation is
committed before it is mailed, so a mailed link always works. `invitationUrl` is in the answer only
when the mail couldn't be sent: the hash can't be turned back into a link, so that is the one moment
it can be shown. Locally, with `INVITATION_LOG_LINK` on and no mail host, the link is in the backend
log instead.

| Call (anonymous) | Answer |
|---|---|
| `POST /api/auth/invitation/lookup {token}` | `{email, displayName}` for the accept screen |
| `POST /api/auth/invitation/accept {token, password, displayName?}` | `200` with tokens like a login; the account is `active` |

Both answer `400` for any unknown, used, expired or retired link. The token goes in the body, not
the path, so it stays out of access logs.

### Starting over

| Call | Answer |
|---|---|
| `POST /api/account/reset {password}` (bearer token) | `204`; `400` for a wrong password, `409` for an account being deleted |

Deletes, at once and for good, everything the account trained with: plans and logs, planned
sessions and series, timers, its own activities, block kinds and library entries, and every photo
(`AccountDataService.deleteTrainingData`, the training half of what deleting an account removes).
The account, its sessions and its calendar feed link stay. It runs under the user's row lock like
a plan save and moves `state_revision` on, so another device's next save gets `409` and reads the
empty state before merging its own edits in.

### Deleting your own account

| Call | Answer |
|---|---|
| `DELETE /api/account {password}` (bearer token) | `204`, clears the refresh cookie; `400` for a wrong password, `409` for the last active admin or an account already being deleted |
| `POST /api/auth/account-restore/lookup {token}` | `{email, deletionDueAt}` for the restore screen |
| `POST /api/auth/account-restore/confirm {token, newPassword}` | `200` with tokens like a login; the account is `active` again |

Deleting doesn't remove anything yet: the account turns `deletion_pending`, `deletion_due_at` is set
7 days ahead (`app.account-deletion.grace`), and every refresh token is revoked, so the account can't
log in and every device is signed out at its next refresh. The nightly `TokenCleanup` then removes
it with all its data, the same way an admin's delete does (`AccountDataService`, where a new table
holding a user's rows has to be added: to `deleteTrainingData` if starting over should empty it
too, else to `deleteSignInData`), each account in a transaction of its own.

Until then a link mailed to the account's address (`AccountDeletionMailer`, after the commit)
restores it — in case whoever deleted it only knew the password. That is also why restoring takes a
new password. The link is `APP_PUBLIC_URL/#restore=<token>`, a 32-byte token stored as a SHA-256
hash in `account_restore_token` like an invitation, valid until `deletion_due_at` and used up by the
restore. It is never in an answer; without a mail host nobody can restore the account, so an admin
can still delete it at once. Locally, with `ACCOUNT_DELETION_LOG_LINK` on and no mail host, the link
is in the backend log. The last active admin can't delete their account: nobody would be left to
manage accounts.

## Exercise setup photos

Up to ten pictures per exercise, in the order the user added them, on their own endpoints because
JSON is the wrong envelope for image bytes:

| Call | Answer |
|---|---|
| `POST /api/exercise-images` (multipart, field `file`) | `201 {"id","width","height"}` |
| `GET /api/exercise-images/{id}` | the bytes, `Cache-Control: private, immutable` |

Both require the bearer token, and every query is scoped by owner — another user's id answers `404`,
not `403`, so the endpoint doesn't confirm that the id exists. The one exception is a library photo
(`user_id IS NULL`, see [Exercise library](#exercise-library)), which every logged-in user may
read. A plan naming an id its owner doesn't
hold is rejected by `PUT /api/state` with `400`; without that check, pasting a stranger's id into
your own plan would read their picture back out of your own `GET /api/state`.

The bytes are a `bytea` column rather than a file on disk: no volume to provision, and the picture
is inside the same backup as everything else. Uploads are capped at 2 MB (`413` above it, like a
body over the 3 MB multipart limit), and the stored content
type comes from what an `ImageIO` reader recognises in the bytes rather than from the client's
header, so a renamed non-image is rejected outright.

Each user may keep at most 200 pictures and 100 MB in total (`IMAGES_MAX_COUNT`,
`IMAGES_MAX_TOTAL_SIZE`); an upload beyond that answers `409`. Pictures not referenced by the plan
count too — otherwise a client that uploads and never saves could fill the disk — but before
refusing, the upload sweeps the orphans the same way a plan save does.

**Why images live in their own table.** `PUT /api/state` deletes and recreates every exercise row of
a user on each save, and the frontend saves on every plan edit. Anything held on that row has to be
re-sent by the client every time — cheap for a UUID, absurd for a few hundred KB of JPEG. So the
plan carries the ids — `imageIds` in the JSON, rows of `exercise_image_link` in the database — and
each picture keeps its own identity across the wipe. A client predating the list still sends and
reads a single `imageId`; the backend accepts it and answers with the first picture in it, so an
installed app running old code doesn't drop pictures on its next save. `exercise.image_id` is no
longer written and empties itself on each user's next save. The other
side of that is orphans: a save also deletes this user's images that no exercise points at any more,
skipping any uploaded within the last hour, since the upload necessarily answers before the plan
that will reference it has been saved.

## Exercise library

Exercises to pick from in the plan editor instead of typing each one in:

| Call | Answer |
|---|---|
| `GET /api/library?q=&type=&blockKind=` | up to 50 matches, names starting with `q` first; every filter is optional |
| `POST /api/library {name, type, uni, blockKind?, sets?, reps?, description?, shared, imageIds?}` | `201` with the new own entry; `409` if the caller already has one by that name (any case), or if it is shared under a name everyone already sees; `422` at 500 entries, `400` for a photo that isn't the caller's |
| `PUT /api/library/{id}` (same body) | `200` with the entry; `404` unless it is the caller's own, `409` and `400` as above; without `imageIds` the photos stay as they are |
| `POST /api/library/{id}/pick` | `200 {imageIds}`: the entry's photos as the caller's own; `404` for an entry the caller can't see, `409` when their photo quota is full |
| `POST /api/admin/library/images` (multipart, field `file`; admins) | `201 {"id","width","height"}`: a library photo, owned by no account |
| `PUT /api/admin/library/{id}/images {imageIds}` (admins) | `200` with the entry; `404` unless it is built in, `400` for an id that isn't a library photo |
| `DELETE /api/library/{id}` | `204`; `404` unless the caller may remove it (see below) |

All need the bearer token. `q` matches anywhere in the name, case-insensitively; `%` and `_` in it
are searched for literally. An unknown `type` or `blockKind` matches nothing. Every entry carries
`own`, `shared` and `removable`, so the picker knows what to offer without knowing who the caller
is. A shared entry never says whose it is.

The body uses `ExerciseDto`'s limits, so an entry always fits into a plan once picked, but `type`
can't be `interval`: an interval exercise runs one user's timer. A built-in entry's name is free
for a private own entry, and two users may each have a private entry of the same name. Sharing is
stricter. An entry can't be shared under a name everyone already sees, in any case: a built-in
entry's, or one another user shares. Otherwise a copy picked from the library and shared back
unchanged would show everyone the same exercise twice. Renaming it is what makes it an exercise of
its own. Two users sharing the same new name at the same moment can still both get through; there
is no database constraint behind the check.

Picking an entry copies it into the plan as an ordinary exercise with a fresh client id, so the
plan never refers to `library_exercise`: `PUT /api/state` recreates every exercise row on each
save, and an entry changed or removed later must not change anyone's plan or history.

Rows are scoped like `session_type`: `user_id IS NULL` is built-in and seen by everyone. A row
with a `user_id` belongs to that user and is seen by others only with `visibility = 'shared'`.
Only the owner edits an entry. The owner can also delete it. An active admin can delete an entry
someone else shared, but never a private or built-in one; like `AdminAccess`, that is checked
against the database on every call. Another user's entry answers `404`, not `403`, as for images.
Deleting an account deletes its entries with it, and plans that copied one keep their copy.

**Photos.** An own entry can carry up to ten setup photos, which must be the owner's own uploads
(`library_exercise_image`, changeset 020). Saving an exercise from the plan reuses its photos
instead of storing them twice. Photo reads stay scoped to their owner (see
[Exercise setup photos](#exercise-setup-photos)), so nobody else ever reads them. Instead,
`/pick` copies the bytes into the picker's own `exercise_image` rows and returns the copies' ids
for the plan. Each copy counts against the picker's quota like an upload, and the sweep leaves it
alone for an hour, until the plan that uses it is saved. Picking an own entry returns its photos
as they are. An entry lists its `imageIds` only to its owner; everyone else sees `imageCount`.
The orphan sweep counts a reference from an entry like one from the plan, so a photo stays as long
as either still shows it. Deleting or changing an entry sweeps right away.

**Library photos.** A built-in entry can have up to ten photos too, which admins add through
`/api/admin/library/**`. Name and text can't be changed there, since the next import would put
them back. These photos belong to the library, not to the admin who uploaded them
(`exercise_image.user_id IS NULL`, changeset 021):
- They count against no one's quota.
- They stay when the admin's account is deleted.
- Any active admin can manage them.
- Every logged-in user may read them, so a built-in entry lists its `imageIds`, and the picker shows the first one as a preview.

Picking still copies them like any other entry's photos. A plan and a user's own entry accept only
the user's own photos, never a library photo directly, and a built-in entry accepts only library
photos. A library photo is deleted once no built-in entry shows it, after an admin's change or when
the import drops an entry. An upload never assigned to an entry goes the same way after an hour.

The built-in entries are the [free-exercise-db](https://github.com/yuhonas/free-exercise-db)
dataset (public domain), kept as a pinned snapshot in
`src/main/resources/library/free-exercise-db/`. `LibraryImporter` syncs it on every start by its
ids (`source`, `source_ref`): it inserts new entries, updates changed ones and deletes the ones
the snapshot dropped. A failed import is logged and leaves the library as it was instead of
stopping the start. The dataset has no sets or reps, and its type and block kind are a best guess
from its category and equipment; the user adjusts both in the plan. The names stay English.
The dataset's images are not included: their origin is unknown and they are not royalty free
(yuhonas/free-exercise-db#2, wrkout/exercises.json#305). Admins add their own instead, as library
photos.

To update the dataset, replace the snapshot as its `README.md` there describes; the next start
applies the difference.

## Telemetry and health

The backend exports traces and metrics over OTLP/HTTP with Spring Boot's OpenTelemetry starter
(no Java agent). Both are off unless switched on: `OTEL_SDK_DISABLED=false` for traces,
`OTEL_METRICS_EXPORTER=otlp` for metrics. They are two switches because Micrometer's metrics
registry isn't part of the OpenTelemetry SDK. The Pi turns both on and sends to the collector
(`deploy/docker-compose.pi.yml`); locally the `observability` profile does
([`docs/SETUP.md`](SETUP.md#telemetrie-lokal-ansehen)). Resource attributes are
`service.name=training-backend` (set in `application.yml`, not taken from
`spring.application.name`), `service.version` from `APP_VERSION`, and
`deployment.environment.name` from `OTEL_RESOURCE_ATTRIBUTES`.

**Traces.** Every trace is kept (`always_on`, so a caller's `traceparent` can't switch sampling
off), and a W3C `traceparent` header from the browser continues its trace. A request's span is named after its route template, e.g.
`GET /api/calendar/{token}.ics`, and carries `http.route` but no path: the raw path holds the
calendar-feed token and the external ids (`RouteOnlyServerRequestObservationConvention`;
`TelemetryFlowTest` checks it). Below it are the JDBC spans from datasource-micrometer, named
like `SELECT planned_session`, with `db.query.text` holding the statement with every literal
replaced by `?`; bind values are never recorded. JDBC outside a request or job (Liquibase and the
importers at startup) isn't traced at all. A sent mail is a `mail.send` span, in the trace of the
request that sent it even when it goes out on another thread. The nightly `TokenCleanup` is a
trace of its own with its deletes below it. Spring Security's filter-chain spans are turned off.

**Metrics** use OpenTelemetry semantic-convention names and are exported every 60 s. As
Prometheus names them:

| Metric | What |
|---|---|
| `http_server_request_duration_seconds_{bucket,count,sum}` | Requests by `http_route`, `http_request_method`, `http_response_status_code`; 14 explicit buckets from 5 ms to 10 s (the semantic conventions' advice), with exemplars linking to the trace |
| `jdbc_query_seconds_{count,sum}`, `jdbc_query_max_seconds` | Statements by `db_collection_name` and `db_operation_name` |
| `hikaricp_connections*` | Connection pool |
| `jvm_*`, `process_*`, `system_*`, `logback_events_total` | Memory, GC, threads, CPU, log events by level |

**Domain metrics** say whether the features work. Each label takes only the values listed, named
constants next to the code that records them. `outcome` reads the same on every metric: `success`,
`error` when something broke on our side, or a reason of its own why the request was refused
(`Outcomes`). The counters and timers start at 0 for every value, so the first event shows up in
`increase()` and in alerts.

| Metric | Labels | What |
|---|---|---|
| `auth_login_total` | `outcome`: `success`, `invalid_credentials`, `inactive_account` | Logins that reached the password check. `inactive_account` is a correct password for an invited or deactivated account; the caller still gets the same `401`, after the same single bcrypt check, as for a wrong password or an unknown address. A throttled login isn't counted here. |
| `auth_refresh_total` | `outcome`: `success`, `invalid_token`, `reuse_detected`, `inactive_account` | Refresh-token exchanges. `invalid_token` covers a missing, unknown, revoked or expired token alike (one conditional `UPDATE` can't tell them apart). `reuse_detected` is a rotated token presented again, which revokes its family: a stolen token, or a client bug. |
| `auth_rate_limited_total` | `limit`: `login`, `password-reset`, `invitation`, `account-restore` | Requests refused with `429` by [the rate limits](#rate-limits) |
| `mail_send_seconds_{count,sum}`, `mail_send_max_seconds` | `kind`: `reset`, `invitation`, `email_change`, `email_change_notice`, `account_deletion`; `outcome`: `success`, `error` | SMTP round trips. Without a mail host nothing is sent and nothing is counted. |
| `state_save_seconds_{count,sum}`, `state_save_max_seconds` | `outcome`: `success`, `conflict`, `invalid`, `error` | `PUT /api/state`. `conflict` is the `409` of a save another device beat; `invalid` is any other `4xx`, including a body refused by `@Valid` before the controller runs; `error` is a `5xx`. A span of the same name holds the save's JDBC spans. |
| `images_upload_total` | `outcome`: `success`, `too_large`, `invalid`, `quota`, `error` | Photo uploads, own and library ones. `too_large` is `413`, from the service's 2 MB check or from the 3 MB multipart limit. |
| `token_cleanup_deleted_total` | `kind`: `refresh_token`, `reset_code`, `email_change`, `account` | Rows the nightly `TokenCleanup` deleted; `account` counts accounts removed after their deletion grace period |

Micrometer's `error` label is dropped from every timer with an `outcome`, which already says it;
the spans keep the exception.

No metric label or span attribute holds an email address, user id (internal or external), token
or request body.

**Health.** The actuator listens on its own port, `MANAGEMENT_PORT` (8081), and exposes only
`/actuator/health` with `/actuator/health/liveness` and `/actuator/health/readiness`, without a
token. nginx doesn't proxy that port and neither compose file publishes it, so it is reachable
only inside the compose network; the containers' healthcheck asks readiness. Requests to it are
not traced.

## Deploying for real use

This only covers local development. To self-host the whole stack on a Raspberry Pi, see
[`docs/DEPLOY-PI.md`](DEPLOY-PI.md) — it covers all three points below. Otherwise:
- Run Postgres somewhere durable (a managed instance is simplest) and set the `DB_*` variables accordingly.
- Build and run the backend as a normal Spring Boot jar (`./mvnw package` → `java -jar backend/target/tracking-backend-*.jar`) or the provided `backend/Dockerfile`, on a host reachable from wherever the frontend is served.
- Serve it over HTTPS if the frontend is served over HTTPS — browsers block mixed-content `fetch` calls from an HTTPS page to a plain `http://` API.
