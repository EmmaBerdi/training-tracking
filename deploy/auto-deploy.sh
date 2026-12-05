#!/bin/sh
# Redeploys the stack when a new release (a vX.Y.Z tag) has been published. Run every few minutes
# by deploy/training-deploy.timer; does nothing (one git fetch) when there is nothing new. Merges to
# main alone never reach the Pi.
#
# Backs up first: the backend applies pending Liquibase changesets on startup, and a release is all
# it takes to run them against the real database.
set -eu

REPO_DIR=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
COMPOSE="docker compose -f $REPO_DIR/deploy/docker-compose.pi.yml --env-file $REPO_DIR/deploy/.env"
# Tracks the tag rather than the commit, so a release on an already checked-out commit still
# rebuilds and bakes its version into the frontend.
DEPLOYED_FILE="$REPO_DIR/deploy/.deployed-version"
# The release notes, baked into the build for the in-app "Neuigkeiten". Public, so no token.
RELEASES_URL="https://api.github.com/repos/EmmaBerdi/training-tracking/releases?per_page=20"
NOTES_FILE="$REPO_DIR/frontend/public/whats-new.json"
# The native Grafana's datasources, alert rules and dashboard provider: copied there by hand
# (docs/DEPLOY-PI.md), so each deploy checks the copy hasn't fallen behind the repo.
GRAFANA_PROVISIONING=${GRAFANA_PROVISIONING:-/etc/grafana/provisioning}
REPO_PROVISIONING="$REPO_DIR/deploy/observability/grafana/provisioning"
# The dashboards, synced on every deploy into a directory the deploy user owns and Grafana's file
# provider polls, so a dashboard change needs neither root nor a Grafana restart.
GRAFANA_DASHBOARDS=${GRAFANA_DASHBOARDS:-/srv/observability/dashboards}

# A first-time build can outlast the timer interval; a second run must not start alongside it.
exec 9>"${TMPDIR:-/tmp}/training-auto-deploy.lock"
flock -n 9 || exit 0

git -C "$REPO_DIR" fetch --quiet --tags --force origin
# Plain vX.Y.Z only, so a pre-release tag like v2.0.0-rc1 is never deployed.
NEW=$(git -C "$REPO_DIR" tag -l 'v*' --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | head -n 1)
OLD=$(cat "$DEPLOYED_FILE" 2>/dev/null || true)
[ -z "$NEW" ] || [ "$OLD" = "$NEW" ] && exit 0

# Checking out over local edits would silently discard or mix them in.
if [ -n "$(git -C "$REPO_DIR" status --porcelain)" ]; then
  echo "$(date -Is) not deploying $NEW: local changes in $REPO_DIR" >&2
  exit 1
fi

echo "$(date -Is) deploying $NEW ($(git -C "$REPO_DIR" log --oneline -1 "$NEW"))"
"$REPO_DIR/deploy/backup.sh"
git -C "$REPO_DIR" -c advice.detachedHead=false checkout --quiet "$NEW"
# Recorded before the build: a failing build must not be retried (with a fresh backup) every
# timer run. Fix it with a new patch release instead.
echo "$NEW" > "$DEPLOYED_FILE"
# GitHub being unreachable costs the news, not the deploy.
curl -fsS --max-time 10 -o "$NOTES_FILE" "$RELEASES_URL" || echo '[]' > "$NOTES_FILE"
APP_VERSION=${NEW#v} $COMPOSE up -d --build
# Every rebuild leaves the previous images dangling, a few hundred MB each.
docker image prune -f >/dev/null
for f in "$REPO_PROVISIONING"/datasources/* "$REPO_PROVISIONING"/alerting/* "$REPO_PROVISIONING"/dashboards/*.yaml; do
  [ -f "$f" ] || continue
  copy="$GRAFANA_PROVISIONING/${f#"$REPO_PROVISIONING"/}"
  cmp -s "$f" "$copy" || echo "$(date -Is) warning: $copy is missing or differs from the repo; copy it again (docs/DEPLOY-PI.md)" >&2
done
# Like the check above, a failed sync only warns: the app is deployed by now.
if [ -d "$GRAFANA_DASHBOARDS" ] && [ -w "$GRAFANA_DASHBOARDS" ]; then
  for f in "$REPO_PROVISIONING"/dashboards/*.json; do
    [ -f "$f" ] || continue
    target="$GRAFANA_DASHBOARDS/${f##*/}"
    cmp -s "$f" "$target" && continue
    # Written under a name the provider ignores and then renamed, so Grafana never reads half a
    # file. Readable by grafana whatever the deploy user's umask.
    tmp="$GRAFANA_DASHBOARDS/.${f##*/}.tmp"
    { cp "$f" "$tmp" && chmod 644 "$tmp" && mv -f "$tmp" "$target"; } ||
      echo "$(date -Is) warning: could not update $target" >&2
  done
  # A dashboard deleted from the repo goes from Grafana too.
  for target in "$GRAFANA_DASHBOARDS"/*.json; do
    [ -f "$target" ] || continue
    [ -f "$REPO_PROVISIONING/dashboards/${target##*/}" ] || rm -f "$target" ||
      echo "$(date -Is) warning: could not remove $target" >&2
  done
else
  echo "$(date -Is) warning: $GRAFANA_DASHBOARDS is missing or not writable; dashboards not updated (docs/DEPLOY-PI.md)" >&2
fi
echo "$(date -Is) deployed $NEW"
