import { API_FAILURE, NO_CONTENT, call, request, requestOk, type NoContent } from './base';

export type ChangePasswordResult = 'ok' | 'wrong-password' | 'failed';

/** A wrong current password is the one failure the user can fix, so it is told apart. */
export async function changePassword(
  currentPassword: string,
  newPassword: string,
): Promise<ChangePasswordResult> {
  const result = await call('/account/password', {
    method: 'POST',
    body: { currentPassword, newPassword },
  });
  if (result.ok) return 'ok';
  return result.kind === API_FAILURE.invalid ? 'wrong-password' : 'failed';
}

/** Ends every session of the account, this device's included. */
export function logoutAll(): Promise<boolean> {
  return requestOk('/account/logout-all', { method: 'POST' });
}

/** A device the account is signed in on: one login, however often it has refreshed since. */
export interface AccountSession {
  id: string;
  /** What the browser said it was at its last refresh; `null` if it said nothing. */
  userAgent: string | null;
  startedAt: string;
  lastActiveAt: string;
  /** The session this device is using. */
  current: boolean;
}

/** Newest activity first. */
export function listSessions(): Promise<AccountSession[] | null> {
  return request<AccountSession[]>('/account/sessions');
}

/** Signs that device out at its next refresh; this device's own session ends by logging out. */
export function revokeSession(id: string): Promise<boolean> {
  return requestOk(`/account/sessions/${encodeURIComponent(id)}`, { method: 'DELETE' });
}

export type DeleteAccountResult = 'ok' | 'wrong-password' | 'last-admin' | 'failed';

/**
 * Locks the account and signs every device out; the server removes it after 7 days, until when a
 * mailed link brings it back. A 409 is the last active admin, the one refusal the user can act on.
 */
export async function deleteAccount(password: string): Promise<DeleteAccountResult> {
  const result = await call('/account', { method: 'DELETE', body: { password } });
  if (result.ok) return 'ok';
  if (result.kind === API_FAILURE.invalid) return 'wrong-password';
  if (result.kind === API_FAILURE.conflict) return 'last-admin';
  return 'failed';
}

export type ResetAccountDataResult = 'ok' | 'wrong-password' | 'failed';

/**
 * Deletes everything the account trained with, at once and for good. The account stays, and so do
 * its sessions and calendar feed link.
 */
export async function resetAccountData(password: string): Promise<ResetAccountDataResult> {
  const result = await call('/account/reset', { method: 'POST', body: { password } });
  if (result.ok) return 'ok';
  return result.kind === API_FAILURE.invalid ? 'wrong-password' : 'failed';
}

export type RequestEmailChangeResult = 'ok' | 'wrong-password' | 'taken' | 'too-many' | 'failed';

/** Mails a code to `newEmail`; the address only changes once that code is confirmed. */
export async function requestEmailChange(
  newEmail: string,
  currentPassword: string,
): Promise<RequestEmailChangeResult> {
  const result = await call('/account/email/request', {
    method: 'POST',
    body: { newEmail, currentPassword },
  });
  if (result.ok) return 'ok';
  if (result.kind === API_FAILURE.invalid) return 'wrong-password';
  if (result.kind === API_FAILURE.conflict) return 'taken';
  if (result.kind === API_FAILURE.rateLimited) return 'too-many';
  return 'failed';
}

export type ConfirmEmailChangeResult = { email: string } | 'invalid-code' | 'taken' | 'failed';

export async function confirmEmailChange(code: string): Promise<ConfirmEmailChangeResult> {
  const result = await call<{ email: string }>('/account/email/confirm', {
    method: 'POST',
    body: { code },
  });
  if (result.ok) return result.data;
  if (result.kind === API_FAILURE.invalid) return 'invalid-code';
  if (result.kind === API_FAILURE.conflict) return 'taken';
  return 'failed';
}

/** Blank removes the name; the result is the name as the server stored it. */
export async function changeDisplayName(displayName: string): Promise<string | null | 'failed'> {
  const result = await call<{ displayName: string | null }>('/account/display-name', {
    method: 'PUT',
    body: { displayName },
  });
  return result.ok ? result.data.displayName : 'failed';
}

export interface CalendarFeed {
  /** Only right after the link was made: the server keeps it hashed and can't show it again. */
  url: string | null;
  createdAt: string;
}

/** `null` when the account has no feed. */
export async function getCalendarFeed(): Promise<CalendarFeed | null | 'failed'> {
  const result = await call<CalendarFeed | NoContent>('/account/calendar-feed');
  if (!result.ok) return 'failed';
  return result.data === NO_CONTENT ? null : result.data;
}

/** A fresh link; the earlier one stops working. */
export function createCalendarFeed(): Promise<CalendarFeed | null> {
  return request<CalendarFeed>('/account/calendar-feed', { method: 'POST' });
}

export function revokeCalendarFeed(): Promise<boolean> {
  return requestOk('/account/calendar-feed', { method: 'DELETE' });
}
