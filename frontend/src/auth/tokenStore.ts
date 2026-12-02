import type { AuthUser } from './authContext';

const USER_KEY = 'user';

// The refresh token lives in an HttpOnly cookie now; this clears the copy older versions kept here.
localStorage.removeItem('refreshToken');

let accessToken: string | null = null;
let onExpired: (() => void) | null = null;

export function getAccessToken(): string | null {
  return accessToken;
}

export function setAccessToken(next: string): void {
  accessToken = next;
}

/** Drops the session and, if one was active, notifies the auth context to log out the UI. */
export function clearTokens(): void {
  const hadSession = accessToken !== null || getStoredUser() !== null;
  accessToken = null;
  localStorage.removeItem(USER_KEY);
  if (hadSession) onExpired?.();
}

/**
 * The account as of the last sign-in or refresh, for opening the app without a connection. Script
 * can't see the refresh cookie, so this also says whether a session may still be there.
 */
export function getStoredUser(): AuthUser | null {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) ?? 'null') as AuthUser | null;
  } catch {
    return null;
  }
}

export function setStoredUser(user: AuthUser): void {
  localStorage.setItem(USER_KEY, JSON.stringify(user));
}

/**
 * Called by AuthProvider so a forced logout (e.g. a failed background refresh) updates the UI.
 * Returns a function that unregisters the listener again.
 */
export function registerOnExpired(listener: () => void): () => void {
  onExpired = listener;
  return () => {
    if (onExpired === listener) onExpired = null;
  };
}
