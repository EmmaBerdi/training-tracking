/** BCrypt ignores every byte after the 72nd; mirrors `BcryptLength.MAX_BYTES` on the backend. */
export const PASSWORD_MAX_BYTES = 72;

export const PASSWORD_TOO_LONG = `Höchstens ${PASSWORD_MAX_BYTES} Zeichen — Umlaute und Emojis zählen mehrfach.`;

/** Counted in UTF-8 bytes, as BCrypt does, so an umlaut takes two. Only for a password being set. */
export function passwordTooLong(password: string): boolean {
  return new TextEncoder().encode(password).length > PASSWORD_MAX_BYTES;
}
