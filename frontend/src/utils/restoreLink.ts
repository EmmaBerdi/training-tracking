/**
 * The token from the link that undoes an account deletion, `<app>/#restore=<token>`. A fragment,
 * like an invitation link, so the browser never sends it to the server.
 */
export function readRestoreToken(hash: string): string | null {
  const token = new URLSearchParams(hash.replace(/^#/, '')).get('restore');
  return token?.trim() || null;
}
