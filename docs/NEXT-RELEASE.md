# Next release

Manual steps the next release needs on the Pi: new settings in `deploy/.env`, one-off commands,
checks that only work against production. Every PR that needs such a step adds it here, under the
PR number. After the release, delete the done items and leave the empty headings.

Secrets and personal addresses never go in this file: name the variable and say where its value
comes from.

## Before publishing the release

Settings the new version reads at startup. The Pi redeploys as soon as the release is published,
so set them in `deploy/.env` first.

- [ ] #134 — On the Pi, once: `docker network create telemetry`. The app stack's new
  `otel-collector` joins this network, and without it `docker compose up` refuses to start the
  whole stack, so the deploy would fail. The observability project (#120) doesn't need to run yet.
- [ ] #138 — Needs the collector from #134 and the backends from #120 on the Pi first; without
  them the backend logs an export error every minute. If this release comes earlier, set
  `OTEL_SDK_DISABLED=true` and `OTEL_METRICS_EXPORTER=none` in `deploy/.env`.
- [ ] #140 — Nothing to set: the Pi build turns browser telemetry on. It needs the collector from
  #134 with this PR's `otlp/browser` receiver; to ship the release without it, set
  `VITE_OTLP_ENDPOINT=` (empty) in `deploy/.env`.
- [ ] #138 — Note the running backend's startup line (`docker compose … logs backend | grep
  "Started TrackingBackendApplication"`) and its memory (`docker stats --no-stream`), to compare
  after the deploy.

## After the deploy

- [ ] #73 — The backend log of the deploy shows changeset `018-exercise-library` ran and
  `Exercise library: 876 added, 0 updated, 0 removed`, with no `Exercise library import failed`
  error. The next restart logs no `Exercise library:` line at all, since nothing changed.
- [ ] #73 — On the iPhone, in Plan mode, tap "+ Aus Bibliothek" in a block, search "plank" and
  pick it: it lands at the end of the block as "Plank" in Sek with its instructions behind the i.
- [ ] #74 — Save one of your exercises with "In Bibliothek" and "Mit allen teilen". Log in as a
  second account: it shows in the picker as "Geteilt", without your name, and has no
  "Bearbeiten". As the admin it offers "Entfernen". Then delete it from your own account under
  "Bearbeiten".
- [ ] #75 — The backend log of the deploy shows changeset `019-warmup-sets` ran, and a workout
  logged before the deploy still shows its sets and its numbers in the statistics.
- [ ] #75 — Give an exercise two warm-up sets, log them and a working set, then reload on another
  device: the warm-up chips keep their values, and the statistics show only the working set.
- [ ] #76 — The backend log of the deploy shows changeset `020-library-exercise-image` ran.
- [ ] #76 — Save an exercise with a setup photo via "In Bibliothek", shared. Pick it as a second
  account: the photo shows on its copy. Then remove the photo from the exercise in your own plan,
  and after the next save the library entry still shows it under "Bearbeiten".
- [ ] #78 — The backend log of the deploy shows changeset `021-library-photo` ran.
- [ ] #78 — As the admin, open "+ Aus Bibliothek", tap "Bilder" on a built-in exercise (e.g.
  "Plank") and add a photo. A second account sees the preview in the picker and gets the photo when
  picking it; it has no "Bilder" button.
- [ ] #84 — The backend log of the deploy shows changeset `022-refresh-token-family-start` ran, and
  devices that were signed in before stay signed in.
- [ ] #95 — No note is longer than the new 2000-character limit, which would make that session or
  series impossible to edit. Both counts should be 0:
  `SELECT count(*) FROM planned_session WHERE length(notes) > 2000;` and
  `SELECT count(*) FROM recurring_rule WHERE length(notes) > 2000;`
- [ ] #101 — `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env exec backend id`
  prints `uid=100(app)`, and `docker compose … images` shows postgres `16.16-alpine` and cloudflared
  `2026.12.0`. The app loads through the tunnel and your logged workouts are all there.
- [ ] #129 — Before publishing: every device has opened the app online, so no offline edit is
  pending. The new version drops the device copy kept under the old numeric account id.
- [ ] #129 — The backend log of the deploy shows changeset `024-external-ids` ran, and devices that
  were signed in before stay signed in.
- [ ] #129 — Plans, timers and series open and save; the calendar feed still shows each session
  under its type's name (its events are replaced once, since their UIDs changed).
- [ ] #132 — The backend log of the deploy shows changeset `025-exercise-rest` ran. Give an
  exercise "Pause nach jedem Satz" of 60 s, log its first set on the iPhone: the rest bar counts
  down and beeps; after its last set it does not start.
- [ ] #134 — `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env ps otel-collector`
  shows `(healthy)`, `docker top training-otel-collector-1` shows user `10001`, and
  `docker stats --no-stream training-otel-collector-1` stays well under its 150 MiB limit.
- [ ] #134 — `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env stop otel-collector`:
  the app still loads, logs in and saves a workout through the tunnel. Then `start otel-collector`.
- [ ] #138 — Compare the backend's startup line and memory with the ones noted before the
  release, and add both pairs to PR #138 (on the Mac it was about +0.65 s and +75 MiB).
- [ ] #138 — `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env ps` shows the
  backend `(healthy)`, and its log has no `Failed to export` or `Failed to publish metrics` line.
- [ ] #138 — Open the app once, then in Grafana's Explore with Tempo search
  `{resource.service.name="training-backend"}`: a `GET /api/state` trace has its `SELECT …` spans
  below it. No span shows an email address, a UUID from the URL or the calendar-feed token, and
  the Prometheus metric `http_server_request_duration_seconds_bucket` carries `service_version`
  with the release number.
- [ ] #138 — Stop the collector (`docker compose … stop otel-collector`) and use the app for a
  minute: it answers as fast as before. The backend logs about one export error per minute and per
  span batch, nothing else. Start the collector again: new traces arrive without restarting the
  backend.
- [ ] #139 — Log in once with a wrong password, then correctly, and save a plan edit. A minute
  later Grafana's Explore with Prometheus shows `auth_login_total` with `outcome`
  `invalid_credentials` and `success` increased, `state_save_seconds_count{outcome="ok"}`, and
  `auth_refresh_total`, `auth_rate_limited_total`, `images_upload_total` and
  `token_cleanup_deleted_total` with a series per value (at 0 where nothing happened). None of
  them has a label other than those listed in `docs/BACKEND.md` plus the resource labels.
- [ ] #140 — Open the app on the iPhone, then in Grafana's Explore with Tempo search
  `{resource.service.name="training-frontend" && name="GET /api/state"}`: the trace goes on into
  `training-backend` and its `SELECT …` spans. No span shows a UUID, the calendar-feed token, a
  query string or `#invite=`.
- [ ] #140 — Close the app (swipe it away), wait a minute: Prometheus has
  `browser_web_vitals_lcp_seconds_count{job="training-frontend"}` and the other Web Vitals.
- [ ] #140 — From the Mac, through the tunnel: 40 quick
  `curl -s -o /dev/null -w '%{http_code}\n' -X POST -H 'Content-Type: application/json' -d '{"resourceSpans":[]}' https://<APP_HOSTNAME>/otlp/v1/traces`
  give about 21× `200`, then `429`; a `GET` gives `403`. The page's CSP is unchanged
  (`connect-src 'self'`).
- [ ] #140 — `docker compose … stop otel-collector`: the app loads and logs in as before, and
  `/otlp/` uploads answer `204`. Then `start otel-collector`.
