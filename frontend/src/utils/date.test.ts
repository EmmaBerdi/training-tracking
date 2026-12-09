import { afterEach, describe, expect, it, vi } from 'vitest';
import type { WeekdayMask } from '../types';
import {
  addMonths,
  shiftDays,
  weekStart,
  formatInstant,
  formatRecentInstant,
  formatTabDate,
  isoDate,
  isoWeek,
  isSameMonth,
  monthGrid,
  monthRange,
  weekdayBit,
  WEEKDAY_SHORT,
} from './date';

describe('isoDate', () => {
  it('uses the local date, not the UTC one', () => {
    // Late evening local time is already the next day in UTC; the app's dates are local.
    expect(isoDate(new Date(2026, 7, 21, 23, 30))).toBe('2026-08-21');
    expect(isoDate(new Date(2026, 7, 21, 0, 15))).toBe('2026-08-21');
  });
});

describe('shiftDays / weekStart', () => {
  it('shifts across month and year boundaries', () => {
    expect(shiftDays('2026-12-30', 3)).toBe('2027-01-02');
    expect(shiftDays('2026-03-01', -1)).toBe('2026-02-28');
  });

  it('finds the Monday of the week, Sunday included', () => {
    expect(weekStart('2026-11-18')).toBe('2026-11-16');
    expect(weekStart('2026-11-16')).toBe('2026-11-16');
    expect(weekStart('2026-11-22')).toBe('2026-11-16');
  });
});

describe('monthGrid', () => {
  it('always returns six full weeks starting on a Monday', () => {
    const grid = monthGrid(new Date(2026, 7, 1));
    expect(grid).toHaveLength(42);
    expect(grid[0].getDay()).toBe(1);
  });

  it('pads with the neighbouring months so the first row is complete', () => {
    // 1 Aug 2026 is a Saturday, so the grid opens on Mon 27 July.
    const grid = monthGrid(new Date(2026, 7, 15));
    expect(isoDate(grid[0])).toBe('2026-07-27');
    expect(isoDate(grid[41])).toBe('2026-09-06');
  });

  it('starts on the first of the month when that is already a Monday', () => {
    const grid = monthGrid(new Date(2026, 5, 10)); // June 2026 starts on a Monday
    expect(isoDate(grid[0])).toBe('2026-06-01');
  });
});

describe('monthRange', () => {
  it('spans the whole padded grid, not just the calendar month', () => {
    expect(monthRange(new Date(2026, 7, 15))).toEqual({ from: '2026-07-27', to: '2026-09-06' });
  });
});

describe('addMonths', () => {
  it('normalises to the first of the target month', () => {
    expect(isoDate(addMonths(new Date(2026, 7, 31), 1))).toBe('2026-09-01');
  });

  it('crosses year boundaries in both directions', () => {
    expect(isoDate(addMonths(new Date(2026, 0, 15), -1))).toBe('2025-12-01');
    expect(isoDate(addMonths(new Date(2026, 11, 15), 1))).toBe('2027-01-01');
  });
});

describe('weekdayBit', () => {
  it('numbers weekdays Monday-first, matching the rule bitmask', () => {
    const monday: WeekdayMask = weekdayBit('2026-08-24');
    expect(monday).toBe(1);
    expect(weekdayBit('2026-08-27')).toBe(8); // Thursday
    expect(weekdayBit('2026-08-30')).toBe(64); // Sunday
  });

  it('agrees with the weekday labels shown next to the checkboxes', () => {
    const sunday = weekdayBit('2026-08-30');
    expect(WEEKDAY_SHORT[Math.log2(sunday)]).toBe('So');
  });
});

describe('isSameMonth', () => {
  it('compares month and year, not just the month number', () => {
    expect(isSameMonth('2026-08-01', new Date(2026, 7, 20))).toBe(true);
    expect(isSameMonth('2025-08-01', new Date(2026, 7, 20))).toBe(false);
    expect(isSameMonth('2026-09-01', new Date(2026, 7, 20))).toBe(false);
  });
});

describe('formatTabDate', () => {
  it('shows the weekday and day number, since the month sits in the header', () => {
    expect(formatTabDate('2026-08-24')).toBe('Mo 24.');
  });
});

describe('isoWeek', () => {
  it('counts the week holding 4 January as week 1', () => {
    expect(isoWeek('2026-01-01')).toBe(1); // a Thursday
    expect(isoWeek('2026-10-21')).toBe(43);
  });

  it('gives the first days of a year to the last week of the previous one when they fall short', () => {
    expect(isoWeek('2027-01-01')).toBe(53); // a Friday, still in 2026's 53rd week
    expect(isoWeek('2027-01-04')).toBe(1);
  });

  it('is not thrown off by the clock change', () => {
    expect(isoWeek('2026-03-30')).toBe(14); // the Monday after summer time starts
  });
});

describe('formatInstant', () => {
  it('shows a server timestamp as a German date', () => {
    // Midday UTC, so the day is the same in any time zone the test runs in.
    expect(formatInstant('2026-11-18T12:00:00Z')).toBe('18.11.2026');
  });
});

describe('formatRecentInstant', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('names today and yesterday, and dates anything older', () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-11-20T12:00:00Z'));
    expect(formatRecentInstant('2026-11-20T11:00:00Z')).toBe('heute');
    expect(formatRecentInstant('2026-11-19T12:00:00Z')).toBe('gestern');
    expect(formatRecentInstant('2026-11-18T12:00:00Z')).toBe('18.11.2026');
  });
});
