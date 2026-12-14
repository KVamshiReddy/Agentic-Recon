/**
 * Helpers for the decimal strings the API returns. Amounts are never turned
 * into JavaScript numbers, so no floating-point error can creep into what
 * the screen shows.
 */

export const SETTLEMENT_PLACES = 2

/** Splits a plain decimal string into sign, integer digits and fraction digits. */
export function parts(value: string): { negative: boolean; int: string; frac: string } {
  const trimmed = value.trim()
  const negative = trimmed.startsWith('-')
  const unsigned = trimmed.replace(/^[+-]/, '')
  const [int = '0', frac = ''] = unsigned.split('.')
  return { negative, int: int || '0', frac }
}

/** True if every digit is zero. */
export function isZero(value: string): boolean {
  return !/[1-9]/.test(value)
}

export function isNegative(value: string): boolean {
  return parts(value).negative && !isZero(value)
}

/**
 * A ledger figure split at the settlement precision: the digits settlement
 * keeps (to 2dp) and the extra digits it drops. "12.34567891" gives
 * kept "12.34" and dropped "567891". Pads to `places` fraction digits.
 */
export function splitAtSettlement(value: string, places = 8): { kept: string; dropped: string } {
  const { negative, int, frac } = parts(value)
  const padded = frac.padEnd(places, '0')
  return {
    kept: `${negative && !isZero(value) ? '-' : ''}${int}.${padded.slice(0, SETTLEMENT_PLACES)}`,
    dropped: padded.slice(SETTLEMENT_PLACES),
  }
}

/** Adds thousands separators to the integer part, keeping every fraction digit. */
export function group(value: string): string {
  const { negative, int, frac } = parts(value)
  const grouped = int.replace(/\B(?=(\d{3})+(?!\d))/g, ',')
  return `${negative && !isZero(value) ? '−' : ''}${grouped}${frac ? `.${frac}` : ''}`
}

/** A difference with an explicit sign: +0.00456789, −0.05000000, 0.00000000. */
export function signed(value: string): string {
  if (isZero(value)) return group(value)
  const g = group(value)
  return g.startsWith('−') ? g : `+${g}`
}
