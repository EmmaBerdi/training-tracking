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
- [ ] #138 — Note the running backend's startup line (`docker compose … logs backend | grep
  "Started TrackingBackendApplication"`) and its memory (`docker stats --no-stream`), to compare
  after the deploy.
- [ ] #140 — Nothing to set: the Pi build turns browser telemetry on. It needs the collector from
  #134 with this PR's `otlp/browser` receiver; to ship the release without it, set
  `VITE_OTLP_ENDPOINT=` (empty) in `deploy/.env`.
- [ ] #141 — On the Pi, once, so the deploy can sync the dashboard:
  `sudo install -d -o berdi-websites -g berdi-websites -m 755 /srv/observability/dashboards`, then
  `sudo install -m 644 -o root -g grafana deploy/observability/grafana/provisioning/dashboards/training-tracking.yaml /etc/grafana/provisioning/dashboards/`
  (from a checkout of this PR's branch or the release tag) and `sudo systemctl restart grafana-server`.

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
  Once the backend exports (#121), its log must show no errors or delays while the collector is
  stopped.
- [ ] #135 — Start the observability backends once, from the checked-out release, as in
  `docs/DEPLOY-PI.md` Step 8 (the `telemetry` network already exists from #134); the 5 GB
  telemetry filesystem (`fallocate`, `mkfs.ext4`, the `/etc/fstab` line and `mount`, as listed
  there, then `df -h /srv/observability/data` shows it on a `/dev/loop` device);
  `sudo install -d -o 65534 -g 65534 /srv/observability/data/prometheus`;
  `sudo install -d -o 10001 -g 10001 /srv/observability/data/tempo /srv/observability/data/loki`;
  `docker compose -f deploy/observability/docker-compose.yml up -d`. `curl -s
  http://127.0.0.1:9090/-/ready`, `…:3200/ready` and `…:3100/ready` all answer ready, and
  `docker compose -f deploy/observability/docker-compose.yml ps` shows prometheus and node-exporter
  `(healthy)` with no restarts.
- [ ] #135 — Copy the datasources into Grafana and restart it:
  `sudo install -m 644 -o root -g grafana deploy/observability/grafana/provisioning/datasources/observability.yaml /etc/grafana/provisioning/datasources/`,
  then `sudo systemctl restart grafana-server`. In Grafana, Connections → Data sources:
  Prometheus, Tempo and Loki each pass "Save & test", the previous default datasource is still the
  default, and existing dashboards are unchanged.
- [ ] #135 — In Grafana Explore → Prometheus, `node_load1` and `node_hwmon_temp_celsius` (or
  `node_thermal_zone_temp`) show the Pi's own values. `ss -tln | grep -E ':(9090|3200|3100|9100)\b'`
  lists only `127.0.0.1` addresses (9100 not at all).
- [ ] #135 — After the next deploy, `journalctl -u training-deploy` shows no `warning: … differs
  from the repo` line (if it does, the deploy user can't read `/etc/grafana/provisioning/datasources/`
  or the copy is stale), and `docker ps` shows the observability containers' uptime unchanged.
- [ ] #135 — A week later: `sudo du -sh /srv/observability/data/*` and `docker stats --no-stream`;
  note the numbers on #128.
- [ ] #137 — `docker info --format '{{.DockerRootDir}} {{.LoggingDriver}}'` prints
  `/var/lib/docker json-file` (the log agent mounts that directory), and
  `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env ps log-agent` shows
  `(healthy)`. `docker compose … logs backend` now shows JSON lines.
- [ ] #137 — In Grafana Explore → Loki, the `service_name` label lists `training-backend`,
  `training-nginx`, `training-postgres`, `training-tunnel` and `training-otel-collector`, and the
  only labels are `service_name` and `deployment_environment_name`.
- [ ] #137 — Let a calendar app fetch the feed (or open the feed link once):
  `{service_name="training-nginx"} |= "calendar"` shows `GET /api/calendar/{token}.ics 200`,
  never the token. `{service_name=~"training-.+"} |= "@"` shows no email address.
- [ ] #137 — A backend log line has a Tempo link to its trace, and that trace's "Logs for this
  span" finds the line again.
- [ ] #137 — A week later: `docker stats --no-stream training-log-agent-1` stays well under its
  150 MiB limit, and `docker compose … logs log-agent` shows no `Refusing data`.
- [ ] #138 — Compare the backend's startup line and memory with the ones noted before the
  release, and add both pairs to PR #138 (on the Mac it was about +0.65 s and +75 MiB).
- [ ] #138 — `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env ps` shows the
  backend `(healthy)`, and its log has no `Failed to export` or `Failed to publish metrics` line.
- [ ] #138 — Open the app once, then in Grafana's Explore with Tempo search
  `{resource.service.name="training-backend"}`: a `GET /api/state` trace has its `SELECT …` spans
  below it. No span shows an email address, a UUID from the URL or the calendar-feed token, and
  in Prometheus `target_info{job="training-backend"}` carries `service_version` with the release
  number (the request metrics themselves don't, see #135).
- [ ] #138 — Stop the collector (`docker compose … stop otel-collector`) and use the app for a
  minute: it answers as fast as before. The backend logs about one export error per minute and per
  span batch, nothing else. Start the collector again: new traces arrive without restarting the
  backend.
- [ ] #139 — Log in once with a wrong password, then correctly, and save a plan edit. A minute
  later Grafana's Explore with Prometheus shows `auth_login_total` with `outcome`
  `invalid_credentials` and `success` increased, `state_save_seconds_count{outcome="success"}`, and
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
- [ ] #141 — `journalctl -u training-deploy` for the deploy shows no `warning:` line about
  `/srv/observability/dashboards` or `dashboards/training-tracking.yaml`, and
  `ls -l /srv/observability/dashboards` lists `training-tracking.json` (mode `-rw-r--r--`).
- [ ] #141 — In Grafana, Dashboards → Training Tracking: every panel shows data after using the app
  once (Web Vitals need two app opens), the temperature line and the `/` bar under "Disk used"
  appear, and "Disk read-only" says `writable`. Click an exemplar dot on the latency panel: the
  trace opens in Tempo, and its "Logs for this span" finds the backend line. Add a screenshot to
  PR #141.
- [ ] #141 — With the first later release that changes the dashboard: the change shows in Grafana
  within a minute of the deploy, without restarting `grafana-server`.
- [ ] #142 — Set up the alerts as in `docs/DEPLOY-PI.md` "Grafana alerts", in this order: in the
  ntfy app, subscribe to a new `ntfy.sh` topic with a long random name
  (`echo "training-$(openssl rand -hex 16)"`); on healthchecks.io create a check (period 5 min,
  grace 10 min) with the ntfy integration on the same topic plus mail; on the Pi add
  `NTFY_URL=https://ntfy.sh/<topic>` and `HEALTHCHECK_URL=<the check's ping URL>` to
  `/etc/default/grafana-server` (`sudoedit`, then `sudo chmod 600`) — before the next step, or
  Grafana won't start; set `root_url` in `/etc/grafana/grafana.ini` to the address you open Grafana
  with, if it isn't already; then, from the release checkout,
  `sudo install -d -m 755 /etc/grafana/provisioning/alerting`,
  `sudo install -m 644 -o root -g grafana deploy/observability/grafana/provisioning/alerting/*.yaml /etc/grafana/provisioning/alerting/`
  and `sudo systemctl restart grafana-server`.
- [ ] #142 — Grafana, Alerting → Alert rules: folder *Training Tracking* lists 12 rules, all
  Normal except Watchdog (Firing). Alerting → Contact points → ntfy-critical → Test: a push with
  priority high arrives on the phone, ntfy-warning → Test one at default priority. The healthchecks.io
  check turns "up" and shows a ping every 5 minutes.
- [ ] #142 — `sudo systemctl stop grafana-server`: about 15 minutes later healthchecks.io's ntfy
  push and mail say the check is down. `sudo systemctl start grafana-server`: it reports "up" again.
- [ ] #142 — `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env stop backend`:
  about 6 minutes later a "FIRING: Backend down, critical" push arrives whose link opens the
  "Backend reporting" panel; `start backend` and the RESOLVED push follows within about 5 minutes.
  No other alert fires meanwhile.
- [ ] #142 — `node_filesystem_readonly{job="node", mountpoint="/"}` in Explore → Prometheus returns
  one series with `fstype="ext4"` at 0 (the read-only alert needs the SD card's root among the
  filesystems it watches; the Mac's VM has no `/` to check this on). After a week, tune any rule
  that fired without a reason in `rules.yaml`.
