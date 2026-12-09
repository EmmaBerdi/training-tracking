# Deploying to a Raspberry Pi

Runs the whole app — Postgres, the backend, and the frontend — on a Pi at home, published to the
internet over HTTPS through a Cloudflare tunnel. No port forwarding, no static IP, no certificate
to renew, and nothing new listening on the Pi's own ports.

The pieces, all in `deploy/`:

| Path | Purpose |
|---|---|
| `deploy/docker-compose.pi.yml` | The four services: Postgres, backend, nginx, tunnel |
| `deploy/nginx.pi.conf` | Serves the built frontend, proxies `/api` to the backend |
| `deploy/security-headers.conf` | CSP and other security headers for the static files, included by `nginx.pi.conf` |
| `deploy/.env.example` | Template for the secrets and hostname; copy to `deploy/.env` |
| `deploy/backup.sh` | `pg_dump` (nightly and before every deploy), checked by a test restore, keeps the last 14 |
| `deploy/restore-check.sh` | Restores a dump into a throwaway Postgres and counts its rows |
| `deploy/mac/` | Script and launchd job that copy new dumps to your Mac every hour |
| `deploy/auto-deploy.sh` | Checks out the newest release tag and rebuilds when there is a new one |
| `deploy/training-deploy.service`, `.timer` | systemd units that run `auto-deploy.sh` every 2 minutes |
| `deploy/observability/` | Telemetry backends (Prometheus, Tempo, Loki, node-exporter) as their own compose project, and the Grafana datasources, dashboard and alerts; see [Step 8](#step-8--observability-backends) |

Everything is on one origin, so there is no CORS to configure and no mixed content to worry about:
the browser loads `https://training.example.com` and calls `https://training.example.com/api/...`.

---

## Do you need to buy a domain?

Not if you already own one in Cloudflare. A named tunnel needs a hostname in a zone on your
account, but a subdomain of a domain you already have — `training.example.com` — costs nothing and
takes one DNS record, which the tunnel creates for you.

---

## Step 1 — Prepare the Pi

Raspberry Pi OS **64-bit** (Bookworm or later). Check:

```bash
uname -m       # must print aarch64 — the 32-bit OS can't run these images
free -h
```

Install Docker:

```bash
curl -fsSL https://get.docker.com | sh
sudo usermod -aG docker "$USER"      # log out and back in for this to take effect
```

Two things worth doing before you put real data on it:

- **Boot from a USB SSD, not the SD card.** Postgres writes constantly and SD cards wear out under
  that; a dying card usually takes the database with it silently.
- **Check swap** if the Pi has 2 GB of RAM or less. The Maven build in step 4 is the heaviest thing
  that will ever run here and can run out of memory. `sudo dphys-swapfile swapoff`, raise
  `CONF_SWAPSIZE` to `2048` in `/etc/dphys-swapfile`, then `sudo dphys-swapfile setup && sudo
  dphys-swapfile swapon`.

## Step 2 — Get the code onto the Pi

```bash
git clone https://github.com/EmmaBerdi/training-tracking.git ~/training-tracking
cd ~/training-tracking
```

## Step 3 — Create the tunnel

In the Cloudflare dashboard: **Zero Trust → Networks → Tunnels → Create a tunnel → Cloudflared**.
Name it (`training`), and on the install screen **copy the token** out of the `docker run` command
it shows — you want the token, not the command; `docker-compose.pi.yml` already runs cloudflared
for you.

Then add a public hostname on the tunnel:

| Field | Value |
|---|---|
| Subdomain | `training` |
| Domain | your domain |
| Service type | `HTTP` |
| URL | `frontend:80` |

`frontend:80` is the service name on the compose network — cloudflared runs beside it in the same
stack, so that resolves. Cloudflare creates the DNS record itself.

The backend already throttles login, invitations and password reset per client IP (see
[`BACKEND.md`](BACKEND.md#rate-limits)); it reads that IP from the `CF-Connecting-IP` header
Cloudflare sets. Optionally, a rate-limiting rule in the Cloudflare dashboard (**Security → WAF →
Rate limiting rules**, matching URI path starting with `/api/auth/`) stops a flood at the edge,
before it ever reaches the Pi.

## Step 4 — Configure and start

```bash
cp deploy/.env.example deploy/.env
openssl rand -base64 48        # JWT_SECRET
openssl rand -base64 24        # DB_PASSWORD
nano deploy/.env               # fill in APP_HOSTNAME, TUNNEL_TOKEN, JWT_SECRET, DB_PASSWORD, ADMIN_EMAILS
```

`JWT_SECRET` is the one that matters most. The default in `application.yml` is a published
dev-only string; leaving it in place on a host reachable from the internet would let anyone forge
a token for any account.

`ADMIN_EMAILS` is how the first account comes into being: there is no public registration, so the
addresses listed there are made admins on startup and invited by mail (see
[`BACKEND.md`](BACKEND.md#accounts-and-admins)). Further accounts are invited from the app.

`APP_HOSTNAME` also sets the backend's `APP_PUBLIC_URL`, which invitation links and calendar-feed
links point at — changing the hostname later breaks links already sent out.

`MAIL_*` is the SMTP account that sends password reset codes, invitations and email-change codes.
Without it the app runs, but none of these mails arrive. See [Outgoing mail](#outgoing-mail) for
setting it up.

Only the variables `docker-compose.pi.yml` lists reach the backend; anything else in
[`BACKEND.md`](BACKEND.md#configuration-environment-variables) (token lifetimes, image quotas)
keeps its default unless you add it there.

```bash
docker network create telemetry   # once; see Telemetry below
docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env up -d --build
```

The first build compiles the backend with Maven and the frontend with Vite on the Pi itself —
expect roughly 10–20 minutes on a Pi 4, a few minutes on a Pi 5. Later rebuilds are much faster.
Liquibase applies the schema on the backend's first start.

```bash
docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env ps
docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env logs -f backend
```

`restart: unless-stopped` means the stack comes back on its own after a power cut or reboot.

## Step 5 — Check it

- On the Pi itself: `curl -I http://127.0.0.1:8090`
- From anywhere: `https://training.example.com`

Then install it on the iPhone from the new address exactly as `docs/SETUP.md` describes — open it
**in Safari**, share sheet, *Zum Home-Bildschirm*.

## Step 6 — Backups

The Pi dumps the database every night and before every deploy; your Mac checks every hour for new
dumps and copies them off the Pi. A backup that only exists on the machine it backs up dies with its SD card.

### On the Pi

```bash
crontab -e
30 3 * * * /home/berdi-websites/training-tracking/deploy/backup.sh >> /home/berdi-websites/backup.log 2>&1
```

Dumps land in `~/training-backups`, the last 14 are kept. Before a dump is kept,
`deploy/restore-check.sh` restores it into a throwaway Postgres container and counts users,
days, exercises, sessions and images; `backup.log` shows the counts. A dump that doesn't restore,
lacks the app's tables or holds no users is thrown away
and the run fails, leaving the older dumps untouched. Before a deploy that also stops the deploy:
`auto-deploy.sh` retries on its next run, and nothing goes live without a backup that restores.

### Copies on the Mac

The Mac fetches the dumps over SSH with a key that can only *read* `~/training-backups`: it can't
open a shell on the Pi or change or delete anything there, so whoever gets into the Pi can't reach
the copies either way. The copies sit in `~/training-backups` on the Mac, encrypted by FileVault,
for 30 days.

The job only reaches the Pi on the home network. Away from home it fails quietly, and the first
run back home fetches every dump it missed — the Pi keeps 14 days of them. If no copy succeeds for
3 days, a "Training backup" notification says so.

1. On the Mac, a key just for this. No passphrase, since launchd has nobody to type it; step 2 is
   what keeps it harmless:

   ```bash
   ssh-keygen -t ed25519 -N '' -C training-backup -f ~/.ssh/training-backup
   cat ~/.ssh/training-backup.pub
   ```

2. On the Pi, append one line to `~/.ssh/authorized_keys`, with the public key from step 1.
   `restrict` takes away the shell and forwarding, `rrsync -ro` allows reading this one directory
   only. `rrsync` comes with the `rsync` package (`sudo apt install rsync` if it's missing).

   ```text
   restrict,command="rrsync -ro /home/berdi-websites/training-backups" ssh-ed25519 AAAA… training-backup
   ```

3. On the Mac, in `~/.ssh/config`, with the Pi's name or address on your home network:

   ```text
   Host training-pi
     HostName raspberrypi.local
     User berdi-websites
     IdentityFile ~/.ssh/training-backup
     IdentitiesOnly yes
   ```

   Connect once by hand to accept the Pi's host key — the job runs in batch mode and won't ask.
   The answer `rrsync error: SSH_ORIGINAL_COMMAND does not run rsync` is correct: it shows the
   key gets no shell.

   ```bash
   ssh training-pi
   ```

4. Install the launchd job. It runs `deploy/mac/pull-backups.sh` from the repo checkout at
   `~/IdeaProjects/Training_tracking`; edit the path in the plist first if yours is elsewhere, and
   keep that checkout on `main`.

   ```bash
   sed "s|/Users/YOU|$HOME|g" deploy/mac/local.training-tracking.pull-backups.plist \
     > ~/Library/LaunchAgents/local.training-tracking.pull-backups.plist
   launchctl bootstrap gui/$(id -u) ~/Library/LaunchAgents/local.training-tracking.pull-backups.plist
   ```

   It runs at once, then every hour and at every login; a run missed while the Mac sleeps happens
   on wake. A run with nothing new copies nothing, so the night's dump arrives with the first run
   in the morning, and within an hour of coming home after a trip. Check the first one:

   ```bash
   tail ~/Library/Logs/training-backup.log      # "pulled from training-pi"
   ls -l ~/training-backups
   ```

   Run it by hand: `launchctl kickstart gui/$(id -u)/local.training-tracking.pull-backups`. After
   the plist changes in the repo, `launchctl bootout gui/$(id -u)/local.training-tracking.pull-backups`,
   then the two commands above again.

### Restoring from a backup

1. Pick the dump on the Mac: the newest one in `~/training-backups` from before the problem.
2. Copy it to the Pi with your normal login — not `training-pi`, whose key can only read:

   ```bash
   scp ~/training-backups/training-2026-09-09-0330.sql.gz berdi-websites@raspberrypi.local:
   ```

3. On the Pi, check it restores, without touching the live database:

   ```bash
   cd ~/training-tracking
   deploy/restore-check.sh ~/training-2026-09-09-0330.sql.gz
   ```

4. Replace the live database. A plain dump can't be loaded over existing tables, so the database
   is dropped and recreated first: **everything since the dump is lost**. If the database still
   runs, keep its current state as one more dump first.

   ```bash
   deploy/backup.sh   # skip if the database no longer runs
   COMPOSE="docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env"
   $COMPOSE stop backend
   $COMPOSE exec -T postgres dropdb -U training training_tracking
   $COMPOSE exec -T postgres createdb -U training training_tracking
   gunzip -c ~/training-2026-09-09-0330.sql.gz | \
     $COMPOSE exec -T postgres psql -q -v ON_ERROR_STOP=1 --single-transaction -U training -d training_tracking
   $COMPOSE start backend
   ```

   If the dump is from an older release, Liquibase applies the newer changesets as the backend
   starts.

---

## Ports

Nothing binds 8080 or 8081. The backend listens on 8080 *inside its own container*, which is a
separate network namespace and does not collide with anything on the Pi; nginx reaches it over the
compose network. Its health endpoints are on 8081, likewise inside the container only, for the
container's healthcheck (`docker compose … ps` shows the backend as `(healthy)`). The only host
port in use is `HOST_PORT` (8090 by default), bound to 127.0.0.1 so it's reachable from the Pi
itself only — the tunnel doesn't need it, and on all interfaces it would serve the app over plain
HTTP to the LAN and, through Docker's own firewall rules, to the Pi's public IPv6 address. Change
it in `deploy/.env` if 8090 is taken too.

The OpenTelemetry Collector's OTLP ports (4317, 4318, and 4319 for the browser) and its health
check (13133) aren't published either: the backend and nginx reach the collector over the compose
network, and the health check answers on the container's own loopback only. The log agent listens
on nothing but that loopback health check.

## Telemetry

The app sends its metrics, traces and logs over OTLP to one place: the `otel-collector` service in
`docker-compose.pi.yml`, configured by `deploy/otel-collector.yaml`. That file is built into the
collector's image, so a change to it takes effect with the next deploy. The collector batches the signals,
strips what must never be stored and forwards metrics to Prometheus, traces to Tempo and logs to
Loki. Those three run in their own compose project, `deploy/observability/`, so an app redeploy
never restarts them; the native Grafana reads from them.

```
backend ──OTLP──────► otel-collector ──┬─► prometheus:9090/api/v1/otlp   metrics
log-agent ──OTLP────►  (app stack)     ├─► tempo:4317                    traces
 (container logs)                      └─► loki:3100/otlp                logs
                         ▲ `telemetry` network (shared with the observability project)
```

**The `telemetry` network.** The collector reaches the backends over a Docker network both
projects join as `external`, so neither project owns it and `down` on one never pulls it out from
under the other. [Step 4](#step-4--configure-and-start) creates it once
(`docker network create telemetry`), before the first `up` of either stack.

Without it `docker compose up` refuses to start the app stack at all (`network telemetry declared
as external, but could not be found`). With it, the app starts whether or not the observability
project is running: the collector stays healthy, retries each export for up to 5 minutes from a
queue of at most 10 MiB per backend, then drops it.

**Failing open.** Nothing in the app stack `depends_on` the collector, and the SDKs drop telemetry
rather than wait for it, so the app runs the same with the collector stopped or broken. The
collector refuses new data (`memory_limiter`, hard limit 100 MiB of heap) before it reaches its 150 MB
`mem_limit`; it uses around 50 MB when idle.

**What it removes.** Concrete URLs and paths (`url.full`, `url.path`, `url.query`, `http.url`,
`http.target`) are deleted from spans and logs, since they carry UUIDs, the calendar-feed token
and query strings; the route templates (`http.route`, `url.template`) stay. Captured HTTP headers
are deleted except `content-type` and `content-length`. Spans for `/actuator/…` and for the
browser's own `/otlp/` uploads are dropped. In log lines it masks email addresses, bearer tokens,
JWTs and calendar-feed paths (`/api/calendar/{token}.ics`); in spans it masks email addresses,
including the status message and exception of a failed mail, whose SMTP reply can name the
recipient. This is a safety net: each SDK and
log line still must not record personal data or secrets in the first place.

**Logs.** Every app container logs to stdout as before, so `docker compose logs` works as it always
did. Docker writes those lines to its json-file logs, rotated at 3 × 10 MB per container, and the
`log-agent` service (`deploy/log-agent.yaml`) reads them and sends them to the collector, which
forwards them to Loki:

- The backend logs JSON (Spring Boot's ECS format, switched on by `LOGGING_STRUCTURED_FORMAT_CONSOLE`
  in the compose file; a local `spring-boot:run` keeps plain text). Each line written during a
  request carries its `trace_id` and `span_id`, and Grafana links it to that trace in Tempo.
- nginx logs each request as JSON with method, status, size and duration, and the path with the
  calendar-feed token and UUIDs masked (`/api/calendar/{token}.ics`, `/api/planned-sessions/{id}`).
  No client address, query string, referrer or user agent. Of the browser's `/otlp/` uploads only
  the refused ones (403, 413, 429) are logged, not the accepted ones every few seconds.
- Postgres, cloudflared and the collector are shipped as plain text.

In Loki, `service_name` is `training-backend`, `training-nginx`, `training-postgres`,
`training-tunnel` or `training-otel-collector`. It and `deployment_environment_name` are the only
labels; the level, `trace_id` and everything else are structured metadata, filtered after a `|`.

The agent is the one container that runs as root: Docker's log files under
`/var/lib/docker/containers` are readable only by root. It mounts them read-only, has a read-only
filesystem, no capabilities except `DAC_READ_SEARCH`, no ports and no Docker socket. It knows a
container by the compose service name that the json-file `labels` option writes into each line,
and drops lines without it, so other containers on the Pi, the observability project's included,
are never shipped. It remembers its read position in the `log-agent-data` volume, so a restart
neither loses nor repeats lines; when it first starts it begins at the end of the existing files.
When the collector refuses lines, the agent pauses and retries them for up to 5 minutes rather
than skipping ahead. Like the collector, it is built from `deploy/otel-collector/Dockerfile` with
its config inside the image, and sends its own metrics to Prometheus through the collector, as
`job="training-log-agent"`.

**Its own metrics** (accepted, refused and dropped items, exporter queue size) go to the same
Prometheus every 60 s as `otelcol_*`, so a backend being down shows up as a growing
`otelcol_exporter_queue_size` and then `otelcol_exporter_send_failed_*`.

Check it:

```bash
COMPOSE="docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env"
$COMPOSE ps otel-collector            # "(healthy)"
$COMPOSE logs --tail 50 otel-collector # "Everything is ready"; "Exporting failed" means a backend is unreachable
docker inspect --format '{{.Config.User}}' training-otel-collector-1   # 10001:10001, not root
$COMPOSE ps log-agent                 # "(healthy)"
```

The image is the upstream `otel/opentelemetry-collector-contrib`, which holds nothing but the
collector binary, plus a static busybox `wget` (`deploy/otel-collector/Dockerfile`) so the compose
healthcheck can call the health endpoint. Both are pinned by version and digest and updated by
Dependabot.

### Browser telemetry

The app in the browser (`frontend/src/telemetry/`) sends traces of its API calls and of the page
load, Web Vitals and uncaught JS errors to `/otlp/` on its own origin, so the CSP's
`connect-src 'self'` covers it and no third party is involved:

```
browser ──OTLP/HTTP──► nginx /otlp/v1/{traces,metrics,logs} ──► otel-collector:4319 (otlp/browser)
```

- **Joined traces.** Each fetch to `/api` carries a `traceparent`, so the browser's span is the
  root of the backend's request span and its SQL spans: one trace per call in Tempo
  (`{resource.service.name="training-frontend"}`).
- **Web Vitals** are histograms in seconds (CLS without a unit): `browser_web_vitals_lcp_seconds`,
  `…_fcp_seconds`, `…_ttfb_seconds`, `…_inp_seconds` and `browser_web_vitals_cls`, with
  `job="training-frontend"`. p75 of LCP over a day:
  `histogram_quantile(0.75, sum by (le) (increase(browser_web_vitals_lcp_seconds_bucket[1d])))`.
  The PWA has one route (its views aren't URLs), so there is no route label.
- **JS errors** are logs in Loki, `{service_name="training-frontend"}`, with `exception.type` and
  the stack frames, never the message (it can quote what the user typed).
- **Privacy.** Paths only as templates (`url.template`, span names like
  `PUT /api/planned-sessions/{id}` and `GET /api/calendar/{token}.ics`), never a raw URL, query
  string, the `#invite=` token, the user agent, a user id or an email. The browser keeps an
  allow-list of span attributes, and the collector applies its own to everything from `/otlp/`.
- **Abuse.** The route is public. nginx accepts only `POST` to the three OTLP paths (anything else
  under `/otlp/` is 404, other methods 403), bodies up to 256 KB (413 above) and 30 uploads a
  minute per `CF-Connecting-IP` with a burst of 20 (429 above). The collector's `otlp/browser`
  receiver is separate from the backend's: its pipelines drop anything that isn't
  `service.name=training-frontend`, any metric other than the five Web Vitals histograms (with
  the bucket bounds the SDK uses, which the collector sets itself), span event attributes, and
  attributes outside an allow-list, so nobody can write as the backend or add Prometheus series.
  The browsers send delta histograms, which `delta_to_cumulative` adds up into one series per Web
  Vital.
- **Fail open.** The SDK is a separate chunk loaded after the first render, and it drops a batch
  when the device is offline or the upload fails. The service worker doesn't touch `/otlp/`: it
  only answers navigations and precached files.
- **Off switch:** `VITE_OTLP_ENDPOINT=` (empty) in `deploy/.env` builds the app without any of it
  on the next deploy.

## Step 7 — Automatic deploys

Every published release goes live on its own; merges to `main` alone don't. Code passes two gates
in `.github/workflows/ci.yml`:

- **Into `main`:** work happens on feature branches, and a pull request into `main` has to pass
  `frontend` (lint, unit tests, build) and `backend` (backend tests). `telemetry-config` runs too
  but doesn't block the merge; the slower `e2e` job is skipped.
- **Into `release`:** when a release is due, a pull request from `main` into `release` has to pass
  every job, the end-to-end smoke test included. Release tags are cut from `release` only.

The gates only hold with a ruleset on each branch (**Settings → Rules → Rulesets → New branch
ruleset**):

| Ruleset | Target | Rules |
|---|---|---|
| `require PR` | `main` | *Restrict deletions*, *Require a pull request before merging*, *Require status checks to pass* (`frontend`, `backend`), *Block force pushes* |
| `release gate` | `release` | the same, but status checks `frontend`, `backend`, `e2e` and `telemetry-config`, and *Allowed merge methods* set to *Merge* only |

`release` takes merge commits only: a squashed or rebased merge would put commits on `release`
that `main` doesn't have, and the next release pull request would conflict with them. For the same
reason nothing is committed to `release` directly. A hotfix goes into `main` like any other change
and then reaches `release` with the next release pull request, which then ships whatever else is
on `main` too.

Shipping is a release pull request followed by a GitHub release with a semantic version tag on
`release`:

| Bump | When | Example |
|---|---|---|
| Major | A big new feature | `v1.4.2` → `v2.0.0` |
| Minor | New functionality in an existing feature | `v1.4.2` → `v1.5.0` |
| Patch | Bug fixes and very small changes | `v1.4.2` → `v1.4.3` |

```bash
gh pr create --base release --head main --title "chore: release v1.5.0" --body ""
# wait for every check, then merge it with a merge commit
```

The merge runs `.github/workflows/release-draft.yml`, which drafts the release `v1.5.0` (the
version the pull request's title ends in) on the merge commit, with notes generated from the merged pull
requests. A draft has no tag yet, so nothing deploys: write the "Neuigkeiten" above the generated
notes, finish the "Before publishing" steps in `docs/NEXT-RELEASE.md`, then publish the draft under
Releases. It drafts nothing unless every check on the pull request passed, and `frontend`, `backend`, `e2e` and
`telemetry-config` all ran. If the title doesn't end in a plain `vX.Y.Z` or the version already exists,
the workflow fails and names the command to draft it by hand.

On the Pi, a systemd timer runs `deploy/auto-deploy.sh` every 2 minutes. It does one `git fetch`;
only when the newest `vX.Y.Z` tag on `release` differs from the one in `deploy/.deployed-version`
does it back
up the database, check out the tag and rebuild, passing the version into the frontend build (shown
at the bottom of the user menu). Before the build it also saves the GitHub release notes (public
API, no token) as `frontend/public/whats-new.json`, which the app shows as "Neuigkeiten"; if
GitHub is unreachable the deploy goes ahead without them. Pre-release tags like `v2.0.0-rc1` are
ignored, and so are tags that aren't on `release` (one set on `main` by mistake): delete such a
tag and tag the release again on `release`. The units assume
user `berdi-websites` and the repo at `/home/berdi-websites/training-tracking` — edit
`deploy/training-deploy.service` first if yours differ.

```bash
cd ~/training-tracking
git status                               # must be a clean working tree
sudo cp deploy/training-deploy.service deploy/training-deploy.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now training-deploy.timer
```

Watch it:

```bash
systemctl list-timers training-deploy.timer   # next and last run
journalctl -u training-deploy -f              # deploy output, incl. build errors
sudo systemctl start training-deploy           # check now instead of waiting
```

If a build fails, the old containers keep running and the tag is already recorded as deployed, so
the timer won't retry it — fix forward with a patch release, or rerun the `up -d --build` below by
hand. The script refuses to deploy at all if someone edited files on the Pi; `git status` there
shows what.

To roll back, publish the fix as a new patch release; the timer only ever moves to the newest tag.

The service worker picks up the new frontend the next time you fully close and reopen the app.

After a deploy the script runs `docker image prune -f`, since every rebuild leaves the previous
images dangling.

### Image and dependency updates

`up --build` never pulls a newer image by itself, so every image (Postgres, cloudflared and the
base images in the backend, frontend and collector Dockerfiles) is pinned by version and digest, and the actions in
`ci.yml` by commit SHA. Updates come as weekly Dependabot PRs (`.github/dependabot.yml`), one per
ecosystem, for npm, Maven, the images and the actions. Merge them like any other PR; they reach the
Pi with the next release. New majors of Postgres, Java and Node are left out: a Postgres major
can't open the existing data volume without a dump and restore, so it gets its own issue.

The backend container runs as the unprivileged user `app`, not root.

### Updating by hand

To deploy the newest release right away, `sudo systemctl start training-deploy` is enough. To
rebuild a tag yourself, do what the script does — back up, check out, record the tag so the timer
doesn't build it again:

```bash
cd ~/training-tracking
deploy/backup.sh
git fetch --tags && git checkout v1.5.0
echo v1.5.0 > deploy/.deployed-version
APP_VERSION=1.5.0 docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env up -d --build
```

## Step 8 — Observability backends

Prometheus stores metrics, Tempo traces, Loki logs, and node-exporter reads the Pi's own CPU, RAM,
disk and temperature. They run as their own compose project, `observability`
(`deploy/observability/docker-compose.yml`), so `auto-deploy.sh` never restarts them and they
outlive app releases. The Grafana that already runs natively on the Pi (`grafana-server`, port
3000) gets datasources for all three.

| Service | Port | Reached by |
|---|---|---|
| `prometheus` | `127.0.0.1:9090` | Grafana; the app's collector over the `telemetry` network (OTLP push); Tempo (remote write) |
| `tempo` | `127.0.0.1:3200`, OTLP gRPC 4317 on the network only | Grafana; the collector; Prometheus (a few of Tempo's own metrics) |
| `loki` | `127.0.0.1:3100` | Grafana; the collector (`/otlp`); Prometheus (a few of Loki's own metrics) |
| `node-exporter` | 9100, network only | Prometheus, every 60 s |

Nothing binds beyond `127.0.0.1`, so none of it is reachable from the LAN or through the tunnel.
The app's collector reaches the backends over the external docker network `telemetry`, which both
compose projects join.

Retention is 30 days for metrics (and at most 2 GB, whichever comes first), 7 days for traces and
14 days for logs. Tempo and Loki have no size cap of their own; their ingestion rate limits slow a
misbehaving client down but don't bound the disk (even Tempo's 250 kB/s is ~21 GB a day). So all
telemetry data lives on a 5 GB filesystem of its own, an image file on the SD card mounted at
`/srv/observability/data`: whatever goes wrong there, it can't fill the card Postgres lives on.
Loki stops taking writes at 90 % of that filesystem, Tempo doesn't; the disk alert warns first.
Metrics are exported and scraped every 60 s rather than the 15 s many examples use, to keep writes
to the SD card low. Expect about 0.5–1 GB of disk once retention is full, flat after that.

Memory: the Pi has 4 GB. Each container has a `mem_limit` (Prometheus 300 MB, Tempo and Loki 200 MB
each, node-exporter 40 MB) and a Go memory limit just below it, so it collects garbage rather than
being killed; typical use is well under half of that. Every container also rotates its log at
3 × 10 MB.

All containers run unprivileged. node-exporter shares the host's process namespace (`pid: host`)
and sees the root filesystem read-only at `/host`: that's how it reads host metrics, and it needs
no root for it. Its network collector is switched off: off the host network it would only report
the container's own interface.

### Setting it up

Once, on the Pi:

```bash
cd ~/training-tracking
# The `telemetry` network already exists from Step 4.

# The 5 GB filesystem for all telemetry data, mounted at every boot. No blocks reserved for root:
# nothing on it runs as root.
sudo mkdir -p /srv/observability/data
sudo fallocate -l 5G /srv/observability/data.img
sudo mkfs.ext4 -q -m 0 /srv/observability/data.img
echo '/srv/observability/data.img /srv/observability/data ext4 loop,noatime 0 2' | sudo tee -a /etc/fstab
sudo mount /srv/observability/data
df -h /srv/observability/data                                 # about 4.9G, mounted from /dev/loop…

# The data directories, owned by the user each image runs as: Prometheus runs as nobody (65534),
# Tempo and Loki as 10001.
sudo install -d -o 65534 -g 65534 /srv/observability/data/prometheus
sudo install -d -o 10001 -g 10001 /srv/observability/data/tempo /srv/observability/data/loki

docker compose -f deploy/observability/docker-compose.yml up -d
docker compose -f deploy/observability/docker-compose.yml ps
```

Check them, on the Pi:

```bash
curl -s http://127.0.0.1:9090/-/ready                         # Prometheus Server is Ready.
curl -s http://127.0.0.1:3200/ready                           # ready
curl -s http://127.0.0.1:3100/ready                           # ready (about 15 s after start)
curl -s http://127.0.0.1:9090/api/v1/status/runtimeinfo | grep -o '"storageRetention":"[^"]*"'
                                                              # "30d or 2GiB"
```

Tempo and Loki have no healthcheck in `ps`: their images are distroless, with no shell or `wget`
to run one, so `/ready` above is the check. Prometheus and node-exporter show `(healthy)`.

To use another directory than `/srv/observability/data`, set `OBSERVABILITY_DATA_DIR` in the
shell (or in `deploy/observability/.env`) before `up`.

### Grafana datasources

The native Grafana reads its provisioning from `/etc/grafana/provisioning/`, not from the repo:
the `grafana` user can't read the home directory, and Grafana would serve whatever happens to be
checked out there. So the datasource file is copied, owned by root and readable by Grafana:

```bash
sudo install -m 644 -o root -g grafana \
  deploy/observability/grafana/provisioning/datasources/observability.yaml \
  /etc/grafana/provisioning/datasources/
sudo systemctl restart grafana-server
```

That adds **Prometheus**, **Tempo** and **Loki** with the fixed uids `prometheus`, `tempo` and
`loki`, which dashboards and alert rules refer to. They are read-only in the UI; change the file
in the repo instead. None of them is made the default datasource, and existing datasources and
dashboards are left alone. They are wired together:

- a span in Tempo links to its logs in Loki (by `trace_id`) and to request and error rates in
  Prometheus; Tempo's service graph comes from the span metrics it writes to Prometheus
- a log line with a `trace_id` in Loki links to that trace in Tempo
- an exemplar on a Prometheus graph links to its trace in Tempo

In Grafana, **Connections → Data sources**, each of the three should pass **Save & test** — or
**Explore → Prometheus**, `node_load1`, for the Pi's own metrics.

**After every change to the file in the repo, copy it again** the same way. `auto-deploy.sh`
compares the copies in `/etc/grafana/provisioning/datasources/` and `…/alerting/` with the repo
after each deploy and logs `warning: … is missing or differs from the repo` to
`journalctl -u training-deploy` when they don't match.

### Grafana dashboard

The **Training Tracking** dashboard (folder *Training Tracking*) answers: is it up, is it fast, is
it failing, and why. Rows: overview (backend, collector and log agent reporting, request rate, 5xx
and 4xx share, p95, deployed version, disk read-only), backend HTTP (per route, with exemplars that
open the trace), domain metrics, frontend (Web Vitals p75 against web.dev's thresholds, JS errors,
the latest failing API calls from Tempo), JVM and Hikari, the Pi (CPU, RAM, disk use, SD-card writes, temperature), the
collector, and logs and traces. The *Environment* and *Log service* pickers at the top filter it.

The repo's `deploy/observability/grafana/dashboards/training-tracking.json` is a starting point,
not provisioned: import it once and from then on the dashboard belongs to Grafana, edited and saved
in the UI like any other. In Grafana, **Dashboards → New → Import**, upload the file, pick the
folder *Training Tracking* (create it first) and import. Its panels find the datasources above by
their fixed uids.

Grafana keeps the dashboard in its own database, which the backup doesn't cover; to keep a
changed version, **Export → Export as JSON** and commit it over the file in the repo. Importing
the file again offers to overwrite the dashboard by its uid `training-tracking`, which replaces
every change made in the UI since.

### Grafana alerts

Grafana evaluates a handful of alert rules every minute and pushes a notification to the phone
through [ntfy](https://ntfy.sh) when one fires, and again when it resolves. The rules live in
`deploy/observability/grafana/provisioning/alerting/rules.yaml`, the contact points in
`notifications.yaml` next to it; both are read-only in Grafana.

| Alert | Severity | Fires when |
|---|---|---|
| Backend down | critical | no metrics from the backend for 5 minutes while the collector is reporting |
| Tunnel down | critical | cloudflared has logged errors for 5 minutes |
| SD card read-only | critical | a data filesystem (root, or the telemetry filesystem) is mounted read-only |
| Refresh token reuse | critical | any `reuse_detected` refresh in the last 5 minutes |
| High 5xx rate | warning | more than 5 % of at least 20 requests answered 5xx over 10 minutes |
| Slow API | warning | p95 above 1 s over 15 minutes (at least 20 requests), for 5 minutes, so after about 20 minutes of slowness |
| Mail failing | warning | 3 or more failed mails in 30 minutes |
| DB connections exhausted | warning | requests waiting for a pooled connection for 5 minutes |
| Collector not reporting | warning | no metrics from the collector itself for 5 minutes, or Prometheus doesn't answer |
| Log agent not reporting | warning | no metrics from the log agent for 5 minutes while the collector is reporting |
| Collector dropping data | warning | the collector refused or dropped telemetry in the last 10 minutes |
| Disk almost full | warning | a data filesystem more than 85 % full for 15 minutes |

What they need to know is in [Alerts](#alerts) below.

- **The push** says only whether it fires or resolved, the rule's name, its severity and a link to
  its dashboard panel: an ntfy topic is readable by anyone who knows its name, so no values,
  labels or descriptions go out. Critical alerts come at ntfy priority *high*, warnings at
  *default*. The link points at the imported dashboard's uid `training-tracking` and a panel id
  from the repo's JSON: editing a panel keeps its id, but a panel deleted and built anew gets
  another one, and the rule's `__panelId__` in `rules.yaml` must follow.
- **Knock-on alerts stay quiet.** A stopped backend is only "Backend down": the 5xx and latency
  rules only judge a backend that reports. A stopped collector is only "Collector not reporting",
  since Backend down and Log agent not reporting wait for the collector. A tunnel outage leaves the backend without requests,
  which the error and latency rules need at least 20 of. (Grafana's own alerting can't inhibit
  one alert by another from files, so this is built into the conditions.)
- **Tunnel down** reads cloudflared's log in Loki, since its metrics aren't collected: it logs
  errors every minute or two while it can't reach Cloudflare (or nginx), and restarts when it gives
  up; a working tunnel logs one only now and then. A tunnel container that was stopped by hand
  logs nothing and isn't caught.
- **Watchdog** is a rule that always fires. Every 5 minutes it pings a
  [healthchecks.io](https://healthchecks.io) check, which alerts on its own (through ntfy and by
  mail) when the pings stop: the Pi is off, offline or frozen, the SD card is full, or Grafana or
  its alerting is broken. Grafana can't report any of these itself.

#### Setting them up

Once:

1. **ntfy:** in the ntfy app, subscribe to a new topic on `ntfy.sh` with a long random name
   (`echo "training-$(openssl rand -hex 16)"`). Anyone who knows the name can read and send to it,
   so treat it like a password. The topic URL, `https://ntfy.sh/<topic>`, is `NTFY_URL`.
2. **healthchecks.io:** create a check (period 5 minutes, grace time 10 minutes) and add the ntfy
   integration with the same topic, plus mail. Its ping URL, `https://hc-ping.com/<uuid>`, is
   `HEALTHCHECK_URL`.
3. **Grafana's environment**, on the Pi. Both URLs are secrets and live only here. Grafana refuses
   to start when the alerting files are in place and either variable is missing, so this comes
   before the copy:

   ```bash
   sudoedit /etc/default/grafana-server     # add NTFY_URL=… and HEALTHCHECK_URL=…
   sudo chmod 600 /etc/default/grafana-server
   ```

   systemd reads the file as root before starting Grafana, so it needn't be readable by `grafana`.
4. **Links:** the push links to `root_url` from `/etc/grafana/grafana.ini` (`[server]`). Set it to
   the address you open Grafana with on the home network, e.g. `http://raspberrypi.local:3000/`,
   or the links point at `localhost`.
5. **Copy the files** and restart Grafana:

   ```bash
   cd ~/training-tracking
   sudo install -d -m 755 /etc/grafana/provisioning/alerting
   sudo install -m 644 -o root -g grafana deploy/observability/grafana/provisioning/alerting/*.yaml \
     /etc/grafana/provisioning/alerting/
   sudo systemctl restart grafana-server
   ```

   If Grafana doesn't come back, `journalctl -u grafana-server | grep -i provision`:
   `required field 'url' is not specified` is a missing variable from step 3.

Check it: **Alerting → Contact points → ntfy-critical → Test** sends a push. The healthchecks.io
check shows a ping every 5 minutes. Then `sudo systemctl stop grafana-server`: about 15 minutes
later healthchecks.io reports the check down. `sudo systemctl start grafana-server` again.

The rules take their contact point themselves, so notification policies already set up in this
Grafana are left alone. To mute an alert for a while, add a silence (**Alerting → Silences**).
A change to the rules goes through the repo; copy the files again after the release, as for the
datasources (the drift check covers them).

### Updating

Dependabot PRs bump the images in `deploy/observability/docker-compose.yml`. After the release,
on the Pi:

```bash
docker compose -f deploy/observability/docker-compose.yml up -d
```

`auto-deploy.sh` doesn't do this for you, by design: the backends restart only when you say so.
A changed `prometheus.yml`, `tempo.yaml` or `loki.yaml` is mounted, not built in, so `up -d`
doesn't notice it; `docker compose -f deploy/observability/docker-compose.yml restart <service>`
applies it.

### Growing the telemetry filesystem

If the disk alert fires for `/srv/observability/data` and the data is expected (not a runaway
client), give the filesystem more room. It has to be unmounted, so the backends stop meanwhile:

```bash
docker compose -f deploy/observability/docker-compose.yml stop
sudo umount /srv/observability/data
sudo truncate -s 8G /srv/observability/data.img
sudo e2fsck -f -p /srv/observability/data.img
sudo resize2fs /srv/observability/data.img
sudo mount /srv/observability/data
docker compose -f deploy/observability/docker-compose.yml start
```

## Outgoing mail

Reset codes, invitations and email-change codes go out through Proton Mail's SMTP submission, from `noreply@berdi-racing.com`. Proton
SMTP needs a paid plan and an address on a custom domain; `@proton.me` addresses can't send this
way.

`berdi-racing.com` is shared with another app that also sends through Proton, so the domain's DNS
records already exist in Cloudflare. They are domain-wide — changing any of them affects both
apps:

| Type | Name | Value |
|---|---|---|
| TXT | `@` | `protonmail-verification=…` |
| MX | `@` | `mail.protonmail.ch` (10), `mailsec.protonmail.ch` (20) |
| TXT | `@` | `v=spf1 include:_spf.protonmail.ch ~all` |
| CNAME | `protonmail._domainkey`, `protonmail2._domainkey`, `protonmail3._domainkey` | the `…domains.proton.ch` targets Proton shows, **DNS only** (not proxied) |
| TXT | `_dmarc` | `v=DMARC1; p=quarantine; rua=mailto:nick@berdi-racing.com` |

A domain may have only one SPF record; another sender gets an extra `include:` in it, not a second
record.

### Setting it up

1. In Proton, **Settings → Addresses**: create `noreply@berdi-racing.com`.
2. **Settings → Proton Mail → IMAP/SMTP → SMTP tokens → Generate token**, for that address. Give
   this app its own token rather than reusing the other app's, so either can be revoked alone.
   Proton shows the token once.
3. On the Pi, check outbound port 587 is open — certificate lines or a `250` mean it is:

   ```bash
   openssl s_client -starttls smtp -connect smtp.protonmail.ch:587 -crlf -quiet </dev/null
   ```

4. In `deploy/.env`, exactly these names — the backend ignores `SMTP_HOST`, `MAIL_USER` and the
   like without complaint:

   ```env
   MAIL_HOST=smtp.protonmail.ch
   MAIL_PORT=587
   MAIL_USERNAME=noreply@berdi-racing.com
   MAIL_PASSWORD=<the SMTP token>
   MAIL_FROM=noreply@berdi-racing.com
   MAIL_FROM_NAME=NOREPLY Berdi racing
   MAIL_CONTACT=<the address users can write to with questions>
   ```

   `MAIL_FROM` must be the address the token belongs to, or Proton rejects the mail.
   `MAIL_FROM_NAME` is the name the inbox shows instead of the bare address. `MAIL_CONTACT` is
   named in each mail's footer, since replies to `noreply@` go unread.
   The development switches that log codes and links instead (`PASSWORD_RESET_LOG_CODE`,
   `INVITATION_LOG_LINK`, `EMAIL_CHANGE_LOG_CODE`, `ACCOUNT_DELETION_LOG_LINK`) aren't passed on by
   `docker-compose.pi.yml`, so
   they can't be switched on here by accident. Then `chmod 600 deploy/.env`.
5. Recreate the backend and confirm the values reached the container:

   ```bash
   docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env up -d backend
   docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env exec backend env | grep -E 'MAIL_(HOST|PORT|USERNAME|FROM)'
   ```

6. Request a reset for a real account and check the mail's source (GMX: *Quelltext anzeigen*,
   Gmail: *Show original*): `Authentication-Results` should show `spf=pass`, `dkim=pass` and
   `dmarc=pass`. GMX filed the earlier plain-text reset mail as spam; the HTML mail with a plain-text
   alternative and a sender name is meant to fix that, so check GMX, Gmail and iCloud after a change.

## When something doesn't work

`docker compose ... logs <service>` shows what a container logged since it was created, up to its
30 MB of rotated files. For anything older, or across a redeploy, query Loki in Grafana (Explore →
Loki), where logs stay 14 days:

```
{service_name="training-backend"} | detected_level="error"
{service_name="training-nginx"} | http_response_status_code >= 500
{service_name="training-backend"} | trace_id="<id from a trace in Tempo>"
{service_name=~"training-.+"} |= "Could not send mail"
```

The backend's lines have the message as their text and the rest as fields (`log_logger`,
`error_type`, `error_stack_trace`). A backend line with a trace id has a Tempo link next to it.

**`training.example.com` gives a Cloudflare error 1033 or 530**
The tunnel isn't connected. `docker compose ... logs tunnel` — usually a wrong or rotated
`TUNNEL_TOKEN`.

**502 from Cloudflare**
The tunnel is up but can't reach the service. Check the public hostname's URL is exactly
`frontend:80`, and that the frontend container is running.

**The app loads but every API call fails**
`docker compose ... logs backend`. If it's restarting, the usual causes are a `DB_PASSWORD`
mismatch against an existing volume, or Liquibase refusing to start over a changed changeset.

**Uploading an exercise photo fails around 1 MB**
`client_max_body_size` in `deploy/nginx.pi.conf` isn't being applied — confirm the file is mounted
(`docker compose ... exec frontend cat /etc/nginx/conf.d/default.conf`).

**No reset mail arrives**
The reset endpoint answers the same whether or not the mail went out, so look in the backend log.
`No mail host configured` means `MAIL_HOST` didn't reach the container — run the `env | grep`
check from [Outgoing mail](#outgoing-mail). `Could not send mail` names the exception, its cause
and the SMTP reply code, but not the recipient or the server's message, which tends to repeat the
address: `AuthenticationFailedException` is a wrong `MAIL_USERNAME` or token, a reply code 553 or
`SMTPSenderFailedException` a `MAIL_FROM` that doesn't match the token's address,
`ConnectException`/`UnknownHostException` a wrong `MAIL_HOST` or port. Also check the spam folder.

**`backup.log` shows `restore check: … does not restore`, or a deploy stops at the backup**
The new dump was thrown away; the older ones are untouched. The lines above it say why — usually
`Service "postgres" is not running`, then `docker compose ... ps` and `logs postgres`.

**No new dumps arrive on the Mac**
`tail ~/Library/Logs/training-backup.log` on the Mac. Away from home that's expected. `Host key
verification failed` means `ssh training-pi` was never run by hand, or the Pi was reinstalled;
`Permission denied (publickey)` a missing or mistyped line in the Pi's `authorized_keys`;
`rrsync error` a wrong directory in that line.

**Loki answers `Ingester is shutting down` or logs `disk usage exceeded threshold, throttling writes`**
The telemetry filesystem at `/srv/observability/data` is more than 90 % full, and Loki stops
accepting logs rather than fill it. `sudo du -sh /srv/observability/data/*` shows which backend
grew; if that's expected, [grow the filesystem](#growing-the-telemetry-filesystem).

**A backend keeps restarting with `permission denied` in its log**
Its data directory is owned by the wrong user — usually because Docker created it as root when it
didn't exist yet. Run the `install -d` lines from [Step 8](#setting-it-up) again.

**Changes don't show up after a rebuild**
Close the app fully on the phone and reopen. If it persists, check that Cloudflare isn't serving a
cached `sw.js`: purge the cache in the dashboard, then confirm the no-cache headers with
`curl -I https://training.example.com/sw.js`.

### Alerts

What to do when a push from [Grafana alerts](#grafana-alerts) arrives. The link opens the panel;
`COMPOSE` is `docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env`.

- **Backend down:** `$COMPOSE ps backend` and `$COMPOSE logs --tail 100 backend`. Restarting over and
  over is usually one of the causes under "The app loads but every API call fails" above;
  stopped, `$COMPOSE up -d backend`.
- **Tunnel down:** `$COMPOSE logs --tail 50 tunnel`. `Provided Tunnel token is not valid` is a wrong
  `TUNNEL_TOKEN`; DNS or dial errors mean the Pi can't reach Cloudflare (`ping -c 3 1.1.1.1`, the
  router); `Unable to reach the origin service` means nginx is down (`$COMPOSE ps frontend`).
- **SD card read-only:** `findmnt -no OPTIONS /` starts with `ro`, `dmesg | grep -i -E 'mmc|ext4'`
  shows I/O errors. Don't reboot first: check that last night's dump reached the Mac, then replace
  the card and restore ([Restoring from a backup](#restoring-from-a-backup)).
- **Refresh token reuse:** in Loki, `{service_name="training-backend"} |= "Rotated refresh token
  reused"` names the account's id. The family is already revoked; if it wasn't a second device or
  tab of that account's owner, reset the account's password.
- **High 5xx rate:** the panel shows the route and status; `{service_name="training-backend"} |
  detected_level="error"` and the failed traces in the "Logs and traces" row say why.
- **Slow API:** an exemplar on the latency panel opens a slow trace. Also check the Pi's CPU and
  temperature on the dashboard (`vcgencmd get_throttled` other than `0x0` means it throttles).
- **Mail failing:** the backend's `Could not send mail` lines, as under "No reset mail arrives" above.
- **DB connections exhausted:** `$COMPOSE ps postgres` and `logs postgres`; long-running statements
  with `$COMPOSE exec postgres psql -U training -d training_tracking -c "SELECT pid, now() -
  query_start, state, left(query, 60) FROM pg_stat_activity WHERE state <> 'idle'"`. A stuck
  backend recovers with `$COMPOSE restart backend`.
- **Collector not reporting:** `$COMPOSE ps otel-collector` and `logs otel-collector`; as
  `DatasourceError`, Prometheus doesn't answer: `curl -s http://127.0.0.1:9090/-/ready`, then
  `docker compose -f deploy/observability/docker-compose.yml ps`.
- **Log agent not reporting:** `$COMPOSE ps log-agent` and `logs log-agent`; a `permission denied`
  on `/var/lib/docker/containers` means Docker's data root moved (`docker info`).
- **Collector dropping data:** `$COMPOSE logs otel-collector | grep -i "exporting failed"` names the
  backend (Prometheus, Tempo or Loki); check its `/ready` URL from [Step 8](#setting-it-up) and
  start it.
- **Disk almost full:** `df -h`, then `sudo du -sh /srv/observability/data/* ~/training-backups` and
  `docker system df`; `docker image prune` frees old images. For `/srv/observability/data` with
  data that is expected, [grow the filesystem](#growing-the-telemetry-filesystem).
- **healthchecks.io reports the check down:** the Pi is off or offline, or Grafana stopped
  sending: `systemctl status grafana-server` and `journalctl -u grafana-server -n 50`.
