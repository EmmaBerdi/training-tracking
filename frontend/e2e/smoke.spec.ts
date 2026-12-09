import { execFileSync } from 'node:child_process';
import { expect, test, type Page } from '@playwright/test';

const EMAIL = 'e2e@example.test';
const PASSWORD = 'e2e-password';

/**
 * The account is invited on startup (ADMIN_EMAILS in deploy/e2e.env) and, without a mail host, its
 * link only goes to the backend log. Only the fragment is kept: the link names APP_PUBLIC_URL.
 */
function invitationFragment(): string {
  const log = execFileSync('docker', ['logs', 'training-e2e-backend-1'], {
    encoding: 'utf8',
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  const match = log.match(/#invite=[\w-]+/);
  if (!match) throw new Error('No invitation link in the backend log; run `npm run e2e:up` first.');
  return match[0];
}

/** Waits for the save that carries a change to the server. */
function stateSaved(page: Page) {
  return page.waitForResponse(
    (res) => res.url().endsWith('/api/state') && res.request().method() === 'PUT' && res.ok(),
  );
}

test('a set logged on a new plan is still there in a fresh session', async ({
  page,
  browser,
  baseURL,
  viewport,
}) => {
  await page.goto(`/${invitationFragment()}`);
  await page.getByPlaceholder('Neues Passwort (mind. 8 Zeichen)').fill(PASSWORD);
  await page.getByPlaceholder('Passwort wiederholen').fill(PASSWORD);
  await page.getByRole('button', { name: 'Passwort setzen und anmelden' }).click();

  await page.getByRole('button', { name: 'Überspringen' }).click();
  await page.getByRole('button', { name: 'Plan mit Übungen anlegen' }).click();
  await page.getByLabel('Titel').fill('Smoke');
  await page.getByLabel('Kürzel (Tab-Anzeige)').fill('Smk');
  await page.getByRole('button', { name: 'Kraft', exact: true }).click();
  await page.getByRole('button', { name: 'Plan anlegen' }).click();

  await page.getByRole('button', { name: '+ Block hinzufügen' }).click();
  await page.getByRole('button', { name: '+ Übung' }).click();
  const planSaved = stateSaved(page);
  await page.getByRole('button', { name: 'Speichern' }).click();
  await planSaved;

  await page.getByRole('button', { name: '◉ Protokoll' }).click();
  await page.getByRole('button', { name: 'Training wählen' }).click();
  await page.getByRole('button', { name: 'Smoke', exact: true }).click();
  await page.getByRole('button', { name: '· Satz 1' }).click();
  await page.getByRole('spinbutton').first().fill('42.5');
  const setSaved = stateSaved(page);
  await page.getByRole('button', { name: 'Eintragen' }).click();
  await setSaved;

  // A new browser has no offline copy, so what it shows came from the server.
  const fresh = await browser.newPage({ baseURL, viewport });
  await fresh.goto('/');
  await fresh.getByPlaceholder('E-Mail').fill(EMAIL);
  await fresh.getByPlaceholder('Passwort').fill(PASSWORD);
  await fresh.getByRole('button', { name: 'Anmelden' }).click();
  await expect(fresh.getByRole('button', { name: '42.5 × 8' })).toBeVisible();
});
