# Next release

Manual steps the next release needs on the Pi: new settings in `deploy/.env`, one-off commands,
checks that only work against production. Every PR that needs such a step adds it here, under the
PR number. After the release, delete the done items and leave the empty headings.

Secrets and personal addresses never go in this file: name the variable and say where its value
comes from.

## Before publishing the release

Settings the new version reads at startup. The Pi redeploys as soon as the release is published,
so set them in `deploy/.env` first.

- [ ] #44 — `MAIL_FROM_NAME=NOREPLY Berdi racing`
- [ ] #44 — `MAIL_CONTACT=<the address users can write to with questions>`
- [ ] #46 — `ADMIN_EMAILS=<your own account's address>`; without it nobody is an admin.
  `APP_PUBLIC_URL` needs no entry: the Pi compose file builds it from `APP_HOSTNAME`.

## After the deploy

- [ ] #44 — Request a password reset for test accounts at GMX, Gmail and iCloud. Each mail should
  land in the inbox, show the dark layout with the sender name and contact line, and pass
  `spf=pass` and `dkim=pass` in `Authentication-Results`
  (see [Outgoing mail](DEPLOY-PI.md#outgoing-mail)).
- [ ] #46 — The backend log shows `Granted admin to <your address>` and no
  `could not be mailed` warning, and existing accounts can still log in.
- [ ] #51 — Under "Benutzer verwalten", invite a test address of your own. Open the link from the
  mail on the iPhone, set a password, and check you land in an empty app. Open the link again: it
  must say the invitation is no longer valid. Then delete the test account.
- [ ] #51 — `POST /api/auth/register` answers `404`, and the login screen offers no registration.
- [ ] #53 — The morning after the deploy, the backend log has a `Token cleanup removed …` line
  from 04:15. The first run clears the whole backlog, so its counts are large; later runs are small.
- [ ] #54 — Under "E-Mail-Adresse ändern", move a test account to another address of your own: the
  code arrives at the new address, the notice "E-Mail-Adresse geändert" at the old one, and you
  stay logged in. Log in with the new address, then change it back.
- [ ] #54 — Before changing your own admin account's address, put the new one in `ADMIN_EMAILS` in
  `deploy/.env`; otherwise the next start creates an invited admin for the old address.
- [ ] #58 — The pre-deploy line in `journalctl -u training-deploy`, and the next morning's in
  `~/backup.log`, read `restore check passed for … users=…` with real counts.
- [ ] #58 — Set up the copies on the Mac ([Step 6](DEPLOY-PI.md#copies-on-the-mac)): key,
  `authorized_keys` line, `~/.ssh/config`, launchd job. The first run's log says `pulled from
  training-pi` and the dumps are in `~/training-backups` on the Mac. `ssh training-pi` must not
  open a shell.
- [ ] #58 — Once: copy a dump from the Mac back to the Pi and run `deploy/restore-check.sh` on it,
  as in [Restoring from a backup](DEPLOY-PI.md#restoring-from-a-backup), steps 1–3.
- [ ] #64 — Under "Kalender abonnieren", make a link and subscribe to it in Proton Calendar (and
  Google or Apple if you use them). The planned sessions appear at the right local time, timeless
  ones as all-day events, skipped ones not at all. Proton refreshes only every few hours, so check
  again later after planning a new session.
- [ ] #64 — `curl -sI <the feed link>` answers `200` with `Content-Type: text/calendar` and no
  Cloudflare challenge. If Bot Fight Mode or a WAF rule challenges `/api/calendar/`, the calendars'
  servers can't fetch it and Proton shows no error; skip it for that path.
- [ ] #64 — Make a new link: the old one answers `404`. Then subscribe again with the new one.
- [ ] #65 — On the iPhone, open the app once online, then switch on flight mode and log a set: the
  header shows "Offline". Close the app completely and open it again, still in flight mode: it
  opens without the login screen and the set is still there. Switch flight mode off: within half a
  minute the toast "Offline-Einträge gespeichert" appears, and the set is there on another device.
- [ ] #65 — The backend log of the deploy shows changeset `016-user-state-revision` ran.
- [ ] #66 — `curl -sI https://<APP_HOSTNAME>/`, `…/sw.js` and one `…/assets/…` file each show
  `Content-Security-Policy`, `X-Frame-Options` and `Strict-Transport-Security`.
- [ ] #66 — On the iPhone, open the app, show an exercise photo and run the timer to its sound.
  If anything is missing, Safari's Web Inspector console names the blocked CSP directive.
- [ ] #68 — Every device lands on the login screen once: the refresh token moved into a cookie.
  Log in on the iPhone home-screen app, close it completely and open it again: no login screen.
  Then switch on flight mode, close and open it again: it still opens without the login screen.
- [ ] #68 — Log out, close the app and open it again: it shows the login screen, and logging in
  works.
- [ ] #69 — The backend log of the deploy shows changeset `017-refresh-token-family` ran, and
  devices that were signed in before stay signed in.
- [ ] #69 — Open the app in two browser tabs and reload both at once (each refreshes on startup):
  both stay signed in, and the backend log shows no `Rotated refresh token reused` warning.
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
