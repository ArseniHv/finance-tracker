// Transaction dates come from the API as plain calendar dates ("2026-03-01").
// `new Date("2026-03-01")` parses that as UTC midnight, which is the previous day
// anywhere west of UTC, and `toISOString()` turns "now" into the UTC date, which is
// a day off near midnight anywhere east of UTC. These helpers stay in local time.

/** Year and month (1-12) of a "YYYY-MM-DD" date, read from the string itself. */
export function yearMonthOf(isoDate: string): { year: number; month: number } {
  const [year, month] = isoDate.split('-').map(Number);
  return { year, month };
}

/** A Date as "YYYY-MM-DD" in the local time zone. */
export function toLocalIsoDate(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

/** Today's date as "YYYY-MM-DD" in the local time zone. */
export function todayIso(): string {
  return toLocalIsoDate(new Date());
}
