import { describe, expect, it } from 'vitest';
import { readRestoreToken } from './restoreLink';

describe('readRestoreToken', () => {
  it('reads the token the backend puts in the link', () => {
    expect(readRestoreToken('#restore=Qx7v-k2Rw_9a')).toBe('Qx7v-k2Rw_9a');
  });

  it('finds nothing in an empty or unrelated fragment', () => {
    expect(readRestoreToken('')).toBeNull();
    expect(readRestoreToken('#invite=abc')).toBeNull();
    expect(readRestoreToken('#restore=')).toBeNull();
  });
});
