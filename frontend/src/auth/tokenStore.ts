import type { AuthUser } from './authContext';

const REFRESH_TOKEN_KEY = 'refreshToken';
const USER_KEY = 'user';

let accessToken: string | null = null;
let refreshToken: string | null = localStorage.getItem(REFRESH_TOKEN_KEY);
let onExpired: (() => void) | null = null;

export function getAccessToken(): string | null {
  return accessToken;
}

export function getRefreshToken(): string | null {
  return refreshToken;
}

export function setTokens(next: { accessToken: string; refreshToken: string }): void {
  accessToken = next.accessToken;
  refreshToken = next.refreshToken;
  localStorage.setItem(REFRESH_TOKEN_KEY, next.refreshToken);
}

/** Drops both tokens and, if a session was active, notifies the auth context to log out the UI. */
export function clearTokens(): void {
  const hadSession = accessToken !== null || refreshToken !== null;
  accessToken = null;
  refreshToken = null;
  localStorage.removeItem(REFRESH_TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
  if (hadSession) onExpired?.();
}

/** The account as of the last sign-in or refresh, for opening the app without a connection. */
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
