/**
 * Business-day arithmetic on ISO dates (YYYY-MM-DD), mirroring the backend's
 * TradingCalendar. Two holiday lists come from /api/settings: the days the
 * exchange is closed (no trade dates) and the days nothing settles (bank
 * holidays such as Columbus Day, and Good Friday). Dates are handled in UTC so
 * the browser's time zone never shifts them.
 */

function toDate(iso: string): Date {
  return new Date(`${iso}T00:00:00Z`)
}

function toIso(d: Date): string {
  return d.toISOString().slice(0, 10)
}

export function addDays(iso: string, days: number): string {
  const d = toDate(iso)
  d.setUTCDate(d.getUTCDate() + days)
  return toIso(d)
}

export function isBusinessDay(iso: string, holidays: readonly string[]): boolean {
  const day = toDate(iso).getUTCDay()
  return day !== 0 && day !== 6 && !holidays.includes(iso)
}

/** T+1: the first day after the trade date on which trades settle. */
export function settlementDate(tradeDate: string, settlementHolidays: readonly string[]): string {
  return nextBusinessDay(tradeDate, settlementHolidays)
}

export function nextBusinessDay(iso: string, holidays: readonly string[]): string {
  let d = addDays(iso, 1)
  while (!isBusinessDay(d, holidays)) d = addDays(d, 1)
  return d
}

export function previousBusinessDay(iso: string, holidays: readonly string[]): string {
  let d = addDays(iso, -1)
  while (!isBusinessDay(d, holidays)) d = addDays(d, -1)
  return d
}

/** "Fri 11 Dec 2026" */
export function longDate(iso: string): string {
  return toDate(iso).toLocaleDateString('en-GB', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    timeZone: 'UTC',
  })
}

/** "11 Dec" */
export function shortDate(iso: string): string {
  return toDate(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', timeZone: 'UTC' })
}

export function whyNotBusinessDay(iso: string, holidays: readonly string[]): string | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(iso)) return 'Not a valid date'
  const day = toDate(iso).getUTCDay()
  if (day === 0 || day === 6) return `${longDate(iso)} is a weekend`
  if (holidays.includes(iso)) return `${longDate(iso)} is a market holiday`
  return null
}
