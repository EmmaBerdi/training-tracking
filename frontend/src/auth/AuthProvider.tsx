import { useCallback, useEffect, useState, type ReactNode } from 'react';
import * as authClient from './authClient';
import { AuthContext, type AccountChanges, type AuthStatus, type AuthUser } from './authContext';
import {
  setAccessToken,
  clearTokens,
  registerOnExpired,
  getStoredUser,
  setStoredUser,
} from './tokenStore';

function toUser(result: authClient.AuthResult): AuthUser {
  return {
    id: result.userId,
    email: result.email,
    displayName: result.displayName,
    admin: result.admin,
  };
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus>(() =>
    getStoredUser() ? 'loading' : 'anonymous',
  );
  const [user, setUser] = useState<AuthUser | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const signOut = useCallback(() => {
    setUser(null);
    setStatus('anonymous');
  }, []);

  useEffect(() => registerOnExpired(signOut), [signOut]);

  useEffect(() => {
    if (!getStoredUser()) return;
    authClient
      .refresh()
      .then((result) => {
        setAccessToken(result.accessToken);
        const signedIn = toUser(result);
        setStoredUser(signedIn);
        setUser(signedIn);
        setStatus('authenticated');
      })
      .catch((err: unknown) => {
        // No verdict on the session — no signal in the gym, the server down: open with the account
        // from last time; the first request that gets through refreshes with the cookie.
        const stored = getStoredUser();
        if (!(err instanceof authClient.AuthError) && stored) {
          setUser(stored);
          setStatus('authenticated');
          return;
        }
        clearTokens();
        setStatus('anonymous');
      });
  }, []);

  const start = useCallback((result: authClient.AuthResult) => {
    setAccessToken(result.accessToken);
    const signedIn = toUser(result);
    setStoredUser(signedIn);
    setUser(signedIn);
    setNotice(null);
    setStatus('authenticated');
  }, []);

  const login = useCallback(
    async (email: string, password: string) => start(await authClient.login(email, password)),
    [start],
  );

  const acceptInvitation = useCallback(
    // The server ends a session this device was still signed in with, once the new one is in.
    async (token: string, password: string, displayName?: string) =>
      start(await authClient.acceptInvitation(token, password, displayName)),
    [start],
  );

  const restoreAccount = useCallback(
    async (token: string, newPassword: string) =>
      start(await authClient.restoreAccount(token, newPassword)),
    [start],
  );

  const logout = useCallback(
    (nextNotice?: string) => {
      clearTokens();
      signOut();
      setNotice(nextNotice ?? null);
      void authClient.logout();
    },
    [signOut],
  );

  const updateUser = useCallback((changes: AccountChanges) => {
    setUser((current) => {
      if (!current) return current;
      const updated = { ...current, ...changes };
      setStoredUser(updated);
      return updated;
    });
  }, []);

  return (
    <AuthContext.Provider
      value={{ status, user, notice, login, acceptInvitation, restoreAccount, logout, updateUser }}
    >
      {children}
    </AuthContext.Provider>
  );
}
