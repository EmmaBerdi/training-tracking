import { apiBase } from '../api/base';

/** The refresh token isn't in here: the server sets it as an HttpOnly cookie. */
export interface AuthResult {
  accessToken: string;
  expiresIn: number;
  email: string;
  displayName: string | null;
  admin: boolean;
  userId: string;
}

/** The account an invitation link is for, so the person sees what they are claiming. */
export interface InvitationInfo {
  email: string;
  displayName: string | null;
}

/** The account a restore link is for, and when it will be gone for good. */
export interface AccountRestoreInfo {
  email: string;
  deletionDueAt: string;
}

export class AuthError extends Error {}

const TOO_MANY_ATTEMPTS = 'Zu viele Versuche — bitte später erneut versuchen.';

async function post(path: string, body?: unknown): Promise<Response> {
  return fetch(`${apiBase()}${path}`, {
    method: 'POST',
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
    // Stores and sends the refresh cookie also when the API is on another origin (the dev server).
    credentials: 'include',
  });
}

async function parseOrThrow(res: Response, fallback: string): Promise<AuthResult> {
  if (res.ok) return (await res.json()) as AuthResult;
  if (res.status === 401) throw new AuthError('E-Mail oder Passwort ist falsch.');
  if (res.status === 429) throw new AuthError(TOO_MANY_ATTEMPTS);
  if (res.status === 400) {
    throw new AuthError('Bitte E-Mail und Passwort (mind. 8 Zeichen) prüfen.');
  }
  throw new AuthError(fallback);
}

export async function login(email: string, password: string): Promise<AuthResult> {
  const res = await post('/auth/login', { email, password });
  return parseOrThrow(res, 'Login fehlgeschlagen — Backend erreichbar?');
}

/**
 * Throws `AuthError` only when the server refused the token. Any other failure — no connection, the
 * server down or busy — says nothing about the session, so the caller keeps it.
 *
 * Tabs of one browser share the refresh cookie, and the server takes a rotated token that comes back
 * for a stolen copy and ends the session. So tabs take turns: each refreshes with the cookie the one
 * before it received. `navigator.locks` is missing outside a secure context.
 */
export async function refresh(): Promise<AuthResult> {
  if (!('locks' in navigator)) return refreshOnce();
  return navigator.locks.request('auth-refresh', refreshOnce);
}

async function refreshOnce(): Promise<AuthResult> {
  const res = await post('/auth/refresh');
  if (res.status >= 500 || res.status === 429) throw new Error(`HTTP ${res.status} on refresh`);
  return parseOrThrow(res, 'Sitzung abgelaufen');
}

export async function logout(): Promise<void> {
  await post('/auth/logout').catch(() => undefined);
}

/** Answers the same whether or not the address has an account; the server only mails real ones. */
export async function requestPasswordReset(email: string): Promise<void> {
  const res = await post('/auth/password-reset/request', { email });
  if (res.ok) return;
  if (res.status === 400) throw new AuthError('Bitte eine gültige E-Mail eingeben.');
  if (res.status === 429) throw new AuthError(TOO_MANY_ATTEMPTS);
  throw new AuthError('Anfrage fehlgeschlagen — Backend erreichbar?');
}

export async function confirmPasswordReset(
  email: string,
  code: string,
  newPassword: string,
): Promise<void> {
  const res = await post('/auth/password-reset/confirm', { email, code, newPassword });
  if (res.ok) return;
  if (res.status === 400) throw new AuthError('Code ungültig oder abgelaufen.');
  if (res.status === 429) throw new AuthError(TOO_MANY_ATTEMPTS);
  throw new AuthError('Zurücksetzen fehlgeschlagen — Backend erreichbar?');
}

/** The server gives one answer for an unknown, used, replaced or expired link. */
const INVALID_INVITATION =
  'Diese Einladung ist nicht mehr gültig. Bitte frag nach einem neuen Link.';

export async function lookupInvitation(token: string): Promise<InvitationInfo> {
  const res = await post('/auth/invitation/lookup', { token });
  if (res.ok) return (await res.json()) as InvitationInfo;
  if (res.status === 400) throw new AuthError(INVALID_INVITATION);
  if (res.status === 429) throw new AuthError(TOO_MANY_ATTEMPTS);
  throw new AuthError('Einladung konnte nicht geladen werden — Backend erreichbar?');
}

export async function acceptInvitation(
  token: string,
  password: string,
  displayName?: string,
): Promise<AuthResult> {
  const res = await post('/auth/invitation/accept', {
    token,
    password,
    displayName: displayName || undefined,
  });
  if (res.ok) return (await res.json()) as AuthResult;
  if (res.status === 400) throw new AuthError(INVALID_INVITATION);
  if (res.status === 429) throw new AuthError(TOO_MANY_ATTEMPTS);
  throw new AuthError('Passwort setzen fehlgeschlagen — Backend erreichbar?');
}

/** One answer for an unknown, used or expired link, like for invitations. */
const INVALID_RESTORE_LINK = 'Dieser Link ist nicht mehr gültig — schon benutzt oder abgelaufen.';

export async function lookupAccountRestore(token: string): Promise<AccountRestoreInfo> {
  const res = await post('/auth/account-restore/lookup', { token });
  if (res.ok) return (await res.json()) as AccountRestoreInfo;
  if (res.status === 400) throw new AuthError(INVALID_RESTORE_LINK);
  if (res.status === 429) throw new AuthError(TOO_MANY_ATTEMPTS);
  throw new AuthError('Link konnte nicht geladen werden — Backend erreichbar?');
}

/** A new password is required: whoever deleted the account may have known the old one. */
export async function restoreAccount(token: string, newPassword: string): Promise<AuthResult> {
  const res = await post('/auth/account-restore/confirm', { token, newPassword });
  if (res.ok) return (await res.json()) as AuthResult;
  if (res.status === 400) throw new AuthError(INVALID_RESTORE_LINK);
  if (res.status === 429) throw new AuthError(TOO_MANY_ATTEMPTS);
  throw new AuthError('Wiederherstellen fehlgeschlagen — Backend erreichbar?');
}
