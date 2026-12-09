# Next release

What the next release needs done on the Pi, as a to-do list in the order to work through it: new
settings in `deploy/.env`, one-off commands, checks that only work against production. A PR that
needs such a step adds it where it belongs in that order. After the release, delete the done items
and leave the empty headings.

Secrets and personal addresses never go in this file: name the variable and say where its value
comes from. Numbers to keep go in [`measurements/`](../measurements/README.md).

`COMPOSE` below stands for `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env`,
run from `~/training-tracking`.

## Before publishing the release

The Pi redeploys as soon as the release is published, so these come first.

- [ ] Create the `release` branch from `main` on GitHub: `gh api repos/EmmaBerdi/training-tracking/git/refs -f ref=refs/heads/release -f sha="$(gh api repos/EmmaBerdi/training-tracking/commits/main --jq .sha)"`.
  Once this release is deployed, the deploy script fails on every run while `release` is missing.
- [ ] Add the `release gate` ruleset from `docs/DEPLOY-PI.md` Step 7: target `release`, restrict
  deletions, block force pushes, require a pull request with merge commits only, and require the
  status checks `frontend`, `backend`, `e2e` and `telemetry-config`.
- [ ] Ship through `release`, not `main`: open the pull request `main` → `release` titled
  `chore: release vX.Y.Z`, check that all four checks ran and passed, and merge it with a merge
  commit. The merge drafts the release on `release`; check under Releases that the draft is there,
  write its notes, and publish it last. This release is still deployed by the old script; the one
  after it is the first that only deploys tags on `release`.
- [x] Create the Docker network the telemetry uses: `docker network create telemetry`, once, from
  any directory. Without it the app stack refuses to start and the deploy fails.
- [x] Note the running backend's startup time in `measurements/backend.md`:
  `$COMPOSE logs backend | grep "Started TrackingBackendApplication"`.
- [x] Note the running backend's memory in the same row. `docker stats` shows `0B` until the
  memory cgroup is on (next item), so read the process instead:
  `ps -o rss= -p "$(docker inspect -f '{{.State.Pid}}' training-backend-1)"` (KiB).
- [ ] Turn on the kernel's memory cgroup, or Docker enforces none of the `mem_limit`s (the new
  collector, log agent and observability containers) and `docker info` warns `No memory limit
  support`: `sudoedit /boot/firmware/cmdline.txt` and append ` cgroup_enable=memory cgroup_memory=1`
  to its one line, then `sudo reboot` (briefly stops everything on the Pi). Afterwards
  `docker info | grep -i "memory limit"` prints nothing and `docker stats --no-stream` shows real
  values.
- [ ] Open the app online on every device, so no offline edit is pending: the new version drops the
  device copy kept under the old numeric account id.

Nothing else to set. Until the observability stack runs (after the deploy), the backend logs one
export error a minute; to avoid that, set `OTEL_SDK_DISABLED=true` and `OTEL_METRICS_EXPORTER=none`
in `deploy/.env` and remove them once it runs. Browser telemetry is on by default;
`VITE_OTLP_ENDPOINT=` (empty) builds the app without it.

## After the deploy

### The app

- [ ] The backend log of the deploy shows changesets `018` to `028` ran, and
  `Exercise library: 876 added, 0 updated, 0 removed` with no `Exercise library import failed`.
  The next restart logs no `Exercise library:` line at all.
- [ ] `$COMPOSE ps` shows backend, otel-collector and log-agent `(healthy)`.
  `$COMPOSE exec backend id` prints `uid=100(app)`, and `$COMPOSE images` shows postgres
  `16.16-alpine` and cloudflared `2026.12.0`.
- [ ] The app loads through the tunnel, devices signed in before stay signed in, and your logged
  workouts are all there, with their sets and their numbers in the statistics.
- [ ] Plans, timers and series open and save. The calendar feed still shows each session under its
  type's name (its events are replaced once, since their UIDs changed).
- [ ] No note is longer than the new 2000-character limit, which would make it impossible to edit.
  Both counts are 0: `SELECT count(*) FROM planned_session WHERE length(notes) > 2000;` and
  `SELECT count(*) FROM recurring_rule WHERE length(notes) > 2000;`
- [ ] Exercise library: on the iPhone, in Plan mode, tap "+ Aus Bibliothek" in a block, search
  "plank" and pick it. It lands at the end of the block as "Plank" in Sek, with its instructions
  behind the i.
- [ ] Sharing: save one of your exercises with "In Bibliothek" and "Mit allen teilen", with a setup
  photo. As a second account it shows in the picker as "Geteilt", without your name, with no
  "Bearbeiten", and picking it copies the photo. As the admin it offers "Entfernen". Remove the
  photo from the exercise in your own plan: after the next save the library entry still shows it.
  Then delete the entry under "Bearbeiten".
- [ ] Library photos: as the admin, tap "Bilder" on a built-in exercise (e.g. "Plank") and add a
  photo. A second account sees the preview in the picker, gets the photo when picking it, and has
  no "Bilder" button.
- [ ] Warm-up sets: give an exercise two warm-up sets, log them and a working set, then reload on
  another device. The warm-up chips keep their values, and the statistics show only the working
  set.
- [ ] Block kinds (changeset `026`): every block of every plan still shows its kind and colour,
  and editing a plan's block and saving works on a device that hasn't reloaded the app yet. Then,
  after reloading, make an own kind in a block's kind picker, give the block it and save: another
  device shows the block in the new colour, and the plan PDF names the kind.
- [ ] Rest timer: give an exercise "Pause nach jedem Satz" of 60 s and log its first set on the
  iPhone. The rest bar counts down and beeps; after its last set it does not start.
- [ ] Plan PDF: export every plan with all options once. In Explore → Tempo the
  `POST /api/plans/export` span shows how long the Pi took to render; note it and the backend's
  memory afterwards (`ps -o rss= …` as above) in `measurements/backend.md`. The backend log has no
  `com.openhtmltopdf` or `FileSystemFontProvider` line.
- [ ] Angemeldete Geräte: Konto → "Angemeldete Geräte" shows the iPhone as "Dieses Gerät". The
  other devices show their browser once they have opened the app after the deploy. "Abmelden" on
  the Mac: within 15 minutes it asks for the password.
- [ ] Konto löschen, with a second account made for it: delete it under Konto → "Konto löschen".
  The mail "Konto wird gelöscht" arrives, and logging in with the old password fails. The link in
  the mail opens "Konto wiederherstellen"; a new password signs in with the data still there. Delete
  it again and leave it: Benutzer verwalten shows "Löschung am …", and a week later the account is
  gone (or delete it there right away).

### Observability

- [ ] Start the observability stack as in `docs/DEPLOY-PI.md` Step 8: the 5 GB telemetry
  filesystem (`fallocate`, `mkfs.ext4`, the `/etc/fstab` line and `mount`; then
  `df -h /srv/observability/data` shows a `/dev/loop` device),
  `sudo install -d -o 65534 -g 65534 /srv/observability/data/prometheus`,
  `sudo install -d -o 10001 -g 10001 /srv/observability/data/tempo /srv/observability/data/loki`,
  `docker compose -f deploy/observability/docker-compose.yml up -d`. Then
  `curl -s http://127.0.0.1:9090/-/ready`, `…:3200/ready` and `…:3100/ready` all answer ready, and
  `docker compose -f deploy/observability/docker-compose.yml ps` shows prometheus and node-exporter
  `(healthy)` with no restarts.
- [ ] Copy the datasources into Grafana:
  `sudo install -m 644 -o root -g grafana deploy/observability/grafana/provisioning/datasources/observability.yaml /etc/grafana/provisioning/datasources/`,
  then `sudo systemctl restart grafana-server`. In Connections → Data sources, Prometheus, Tempo
  and Loki each pass "Save & test"; the previous default datasource and existing dashboards are
  unchanged.
- [ ] In Explore → Prometheus, `node_load1` and `node_hwmon_temp_celsius` (or
  `node_thermal_zone_temp`) show the Pi's own values. `ss -tln | grep -E ':(9090|3200|3100|9100)\b'`
  lists only `127.0.0.1` addresses (9100 not at all).
- [ ] The backend's log has no `Failed to export` or `Failed to publish metrics` line, and
  `$COMPOSE logs backend` shows JSON lines.
- [ ] Open the app once. In Explore → Tempo, `{resource.service.name="training-backend"}` has a
  `GET /api/state` trace with its `SELECT …` spans below it. In Prometheus,
  `target_info{job="training-backend"}` carries `service_version` with the release number.
- [ ] On the iPhone: in Tempo, `{resource.service.name="training-frontend" && name="GET /api/state"}`
  goes on into `training-backend` and its `SELECT …` spans. No span shows an email address, a UUID,
  the calendar-feed token, a query string or `#invite=`.
- [ ] Close the app (swipe it away) and wait a minute: Prometheus has
  `browser_web_vitals_lcp_seconds_count{job="training-frontend"}` and the other Web Vitals.
- [ ] Log in once with a wrong password, then correctly, and save a plan edit. A minute later
  Prometheus shows `auth_login_total` with `outcome` `invalid_credentials` and `success` increased,
  `state_save_seconds_count{outcome="success"}`, and `auth_refresh_total`,
  `auth_rate_limited_total`, `images_upload_total` and `token_cleanup_deleted_total` with a series
  per value (at 0 where nothing happened), with no labels beyond those in `docs/BACKEND.md` plus
  the resource labels.
- [ ] In Explore → Loki, `service_name` lists `training-backend`, `training-nginx`,
  `training-postgres`, `training-tunnel` and `training-otel-collector`, and the only labels are
  `service_name` and `deployment_environment_name`. A backend line links to its trace in Tempo,
  and the trace's "Logs for this span" finds the line again.
- [ ] Let a calendar app fetch the feed (or open the feed link once):
  `{service_name="training-nginx"} |= "calendar"` shows `GET /api/calendar/{token}.ics 200`, never
  the token, and `{service_name=~"training-.+"} |= "@"` shows no email address.
- [ ] From the Mac, through the tunnel, 40 quick
  `curl -s -o /dev/null -w '%{http_code}\n' -X POST -H 'Content-Type: application/json' -d '{"resourceSpans":[]}' https://<APP_HOSTNAME>/otlp/v1/traces`
  give about 21× `200`, then `429`; a `GET` gives `403`. The page's CSP is unchanged
  (`connect-src 'self'`).
- [ ] `$COMPOSE stop otel-collector` and use the app for a minute: it loads, logs in and saves a
  workout as fast as before, `/otlp/` uploads answer `204`, and the backend logs about one export
  error per minute and nothing else. `$COMPOSE start otel-collector`: new traces arrive without
  restarting the backend.
- [ ] `docker top training-otel-collector-1` shows user `10001`, and `docker stats --no-stream`
  shows the collector and log agent well under their 150 MiB limits.
- [ ] Add the new backend's startup time and memory as a row in `measurements/backend.md` (on the
  Mac, OpenTelemetry added about 0.65 s and 75 MiB).

### Grafana dashboard and alerts

- [ ] Import `deploy/observability/grafana/dashboards/training-tracking.json` (Dashboards → New →
  Import, folder *Training Tracking*), as in `docs/DEPLOY-PI.md`. After using the app once (Web
  Vitals need two app opens) every panel shows data, the temperature line and the `/` bar under
  "Disk used" appear, and "Disk read-only" says `writable`. An exemplar dot on the latency panel
  opens its trace in Tempo.
- [ ] Set up the alerts as in `docs/DEPLOY-PI.md` "Grafana alerts", in this order: in the ntfy app,
  subscribe to a new `ntfy.sh` topic with a long random name
  (`echo "training-$(openssl rand -hex 16)"`); on healthchecks.io create a check (period 5 min,
  grace 10 min) with the ntfy integration on the same topic plus mail; on the Pi add
  `NTFY_URL=https://ntfy.sh/<topic>` and `HEALTHCHECK_URL=<the check's ping URL>` to
  `/etc/default/grafana-server` (`sudoedit`, then `sudo chmod 600`), before the next step or
  Grafana won't start; set `root_url` in `/etc/grafana/grafana.ini` to the address you open Grafana
  with, if it isn't already; then, from the release checkout,
  `sudo install -d -m 755 /etc/grafana/provisioning/alerting`,
  `sudo install -m 644 -o root -g grafana deploy/observability/grafana/provisioning/alerting/*.yaml /etc/grafana/provisioning/alerting/`
  and `sudo systemctl restart grafana-server`.
- [ ] Alerting → Alert rules: folder *Training Tracking* lists 12 rules, all Normal except Watchdog
  (Firing). Contact points → ntfy-critical → Test: a push with priority high arrives on the phone;
  ntfy-warning → Test: one at default priority. The healthchecks.io check turns "up" and shows a
  ping every 5 minutes.
- [ ] `node_filesystem_readonly{job="node", mountpoint="/"}` in Explore → Prometheus returns one
  series with `fstype="ext4"` at 0.
- [ ] `sudo systemctl stop grafana-server`: about 15 minutes later healthchecks.io's push and mail
  say the check is down. `sudo systemctl start grafana-server`: it reports "up" again.
- [ ] `$COMPOSE stop backend`: about 6 minutes later a "FIRING: Backend down, critical" push
  arrives whose link opens the "Backend reporting" panel, and no other alert fires. `$COMPOSE start
  backend`: the RESOLVED push follows within about 5 minutes.

### With the deploy after this one

- [ ] The release after this one is tagged on `release` and deployed; `journalctl -u training-deploy`
  shows `deploying v…` for it and no `fatal: couldn't find remote ref release`.
- [ ] `journalctl -u training-deploy` shows no `warning: … differs from the repo` line (if it does,
  the deploy user can't read `/etc/grafana/provisioning/` or a copy is stale), and `docker ps` shows
  the observability containers' uptime unchanged.

### A week later

- [ ] Note telemetry disk use (`sudo du -sh /srv/observability/data/*`) and the containers' memory
  (`docker stats --no-stream`) in a new `measurements/telemetry.md`.
- [ ] The log agent's memory is still well under 150 MiB, and `$COMPOSE logs log-agent` shows no
  `Refusing data`.
- [ ] Tune any alert rule in `rules.yaml` that fired without a reason.
