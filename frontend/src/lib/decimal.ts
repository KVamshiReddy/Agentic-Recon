/**
 * Helpers for the decimal strings the API returns. Amounts are never turned
 * into JavaScript numbers, so no floating-point error can creep into what
 * the screen shows.
 */

/** The engine's defaults, used until the live settings have loaded. */
export const DEFAULT_LEDGER_PLACES = 8
export const DEFAULT_SETTLEMENT_PLACES = 2

/** The ways a counterparty can round, as named by Java's RoundingMode. */
export type RoundingRule = 'UP' | 'DOWN' | 'CEILING' | 'FLOOR' | 'HALF_UP' | 'HALF_DOWN' | 'HALF_EVEN'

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
 * keeps and the extra digits it drops. With an 8dp ledger and 2dp settlement,
 * "12.34567891" gives kept "12.34" and dropped "567891".
 * Pads the fraction to `ledgerPlaces` digits.
 */
export function splitAtSettlement(
  value: string,
  ledgerPlaces = DEFAULT_LEDGER_PLACES,
  settlementPlaces = DEFAULT_SETTLEMENT_PLACES,
): { kept: string; dropped: string } {
  const { negative, int, frac } = parts(value)
  let width = ledgerPlaces
  if (frac.length > width) width = frac.length
  if (settlementPlaces > width) width = settlementPlaces
  const padded = frac.padEnd(width, '0')

  let kept = int
  if (settlementPlaces > 0) {
    kept = `${int}.${padded.slice(0, settlementPlaces)}`
  }
  if (negative && !isZero(value)) {
    kept = `-${kept}`
  }
  return { kept, dropped: padded.slice(settlementPlaces) }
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

/**
 * A decimal string as a whole number of units of 10^-places, exactly.
 * toUnits("1.5", 2) is 150n. Digits beyond `places` are cut off, so only call
 * it with a `places` at least as large as the value's own decimal places.
 */
export function toUnits(value: string, places: number): bigint {
  const { negative, int, frac } = parts(value)
  const units = BigInt(int + frac.padEnd(places, '0').slice(0, places))
  if (negative) return -units
  return units
}

/** The reverse of toUnits: fromUnits(150n, 2) is "1.50". */
export function fromUnits(units: bigint, places: number): string {
  let negative = false
  let magnitude = units
  if (units < 0n) {
    negative = true
    magnitude = -units
  }
  const digits = magnitude.toString().padStart(places + 1, '0')
  const intPart = digits.slice(0, digits.length - places)
  let result = intPart
  if (places > 0) {
    result = `${intPart}.${digits.slice(digits.length - places)}`
  }
  if (negative) {
    result = `-${result}`
  }
  return result
}

/**
 * Rounds a decimal string to `places` decimal places with the given rule,
 * exactly, using integer arithmetic. Mirrors Java's BigDecimal.setScale.
 */
export function roundDecimal(value: string, places: number, rule: RoundingRule): string {
  const { negative, frac } = parts(value)
  let extra = frac.length - places
  if (extra < 0) extra = 0

  // The value in units of 10^-(places + extra): every digit it has.
  let all = toUnits(value, places + extra)
  if (all < 0n) all = -all
  const divisor = 10n ** BigInt(extra)
  let quotient = all / divisor
  const remainder = all % divisor

  if (remainder !== 0n) {
    const twice = remainder * 2n
    let roundAway = false
    if (rule === 'UP') {
      roundAway = true
    } else if (rule === 'DOWN') {
      roundAway = false
    } else if (rule === 'CEILING') {
      roundAway = !negative
    } else if (rule === 'FLOOR') {
      roundAway = negative
    } else if (rule === 'HALF_UP') {
      roundAway = twice >= divisor
    } else if (rule === 'HALF_DOWN') {
      roundAway = twice > divisor
    } else if (rule === 'HALF_EVEN') {
      roundAway = twice > divisor || (twice === divisor && quotient % 2n === 1n)
    }
    if (roundAway) quotient += 1n
  }

  if (negative && quotient !== 0n) {
    return fromUnits(-quotient, places)
  }
  return fromUnits(quotient, places)
}

/** Rounds half-up (away from zero on .5), like the default clearing house. */
export function roundHalfUp(value: string, places: number): string {
  return roundDecimal(value, places, 'HALF_UP')
}

/** a minus b, exactly, shown with `places` decimal places. */
export function subtract(a: string, b: string, places: number): string {
  return fromUnits(toUnits(a, places) - toUnits(b, places), places)
}

/** a times b, exactly: the result has as many decimal places as both together. */
export function multiply(a: string, b: string): string {
  const placesA = parts(a).frac.length
  const placesB = parts(b).frac.length
  return fromUnits(toUnits(a, placesA) * toUnits(b, placesB), placesA + placesB)
}
