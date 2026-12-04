import { describe, expect, it } from 'vitest';
import { passwordTooLong } from './passwordLimit';

describe('passwordTooLong', () => {
  it('allows 72 bytes and no more', () => {
    expect(passwordTooLong('a'.repeat(72))).toBe(false);
    expect(passwordTooLong('a'.repeat(73))).toBe(true);
  });

  it('counts bytes, not characters', () => {
    expect(passwordTooLong('ä'.repeat(36))).toBe(false);
    expect(passwordTooLong('ä'.repeat(37))).toBe(true);
  });
});
