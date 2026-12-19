import { describe, expect, it } from 'vitest';
import { toLocalIsoDate, yearMonthOf } from './dates';

describe('yearMonthOf', () => {
  it('reads the calendar date from the string, not through UTC', () => {
    // new Date('2026-03-01').getMonth() is February west of UTC; this must not be.
    expect(yearMonthOf('2026-03-01')).toEqual({ year: 2026, month: 3 });
    expect(yearMonthOf('2025-12-31')).toEqual({ year: 2025, month: 12 });
  });
});

describe('toLocalIsoDate', () => {
  it('formats the local calendar date with zero padding', () => {
    expect(toLocalIsoDate(new Date(2026, 0, 5, 0, 30))).toBe('2026-01-05');
    expect(toLocalIsoDate(new Date(2026, 11, 31, 23, 59))).toBe('2026-12-31');
  });
});
