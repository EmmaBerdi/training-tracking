import { describe, expect, it } from 'vitest';
import { formatDelta, formatRecord, formatSet, formatValue } from './format';

describe('formatValue', () => {
  it('writes the value in its unit', () => {
    expect(formatValue(62.5, 'kg')).toBe('62.5 kg');
    expect(formatValue(1.85, 'm')).toBe('1.85 m');
    expect(formatValue(12, 'bw')).toBe('12 Wdh');
  });

  it('names a band step by its colour', () => {
    expect(formatValue(3, 'band')).toBe('grün');
  });
});

describe('formatDelta', () => {
  it('signs the change', () => {
    expect(formatDelta(7.5, 'kg')).toBe('+7.5 kg');
    expect(formatDelta(-5, 'sek')).toBe('−5 Sek');
    expect(formatDelta(0, 'kg')).toBe('±0 kg');
    expect(formatDelta(1, 'band')).toBe('+1 Stufe');
  });
});

describe('formatSet', () => {
  it('adds the reps only to a value that has them', () => {
    expect(formatSet('60', '8')).toBe('60 × 8');
    expect(formatSet('60', '')).toBe('60');
    expect(formatSet('', '8')).toBe('');
  });
});

describe('formatRecord', () => {
  it('names the record, the side and what it stands at', () => {
    expect(formatRecord({ kind: 'best', value: 45, reps: 5 }, 'kg', 'B')).toBe(
      'Neuer Rekord! 45 kg × 5',
    );
    expect(formatRecord({ kind: 'reps', value: 4, reps: 12 }, 'band', 'L')).toBe(
      'Neuer 12er-Rekord links! blau',
    );
    expect(formatRecord({ kind: 'e1rm', value: 82.33, reps: 8 }, 'kg', 'R')).toBe(
      'Neues geschätztes Max rechts! 82.3 kg',
    );
  });
});
