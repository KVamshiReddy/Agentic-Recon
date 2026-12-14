/**
 * The precision the engine is working at, from the reconciliation profile,
 * and the words the screens use to describe it.
 */
import {
  DEFAULT_LEDGER_PLACES,
  DEFAULT_SETTLEMENT_PLACES,
  fromUnits,
  roundDecimal,
  subtract,
  type RoundingRule,
} from './decimal'

export interface Precision {
  /** Decimal places our ledger keeps. */
  ledger: number
  /** Decimal places the clearing house settles at. */
  settlement: number
  /** How the clearing house rounds down to `settlement`. */
  rounding: RoundingRule
}

export const DEFAULT_PRECISION: Precision = {
  ledger: DEFAULT_LEDGER_PLACES,
  settlement: DEFAULT_SETTLEMENT_PLACES,
  rounding: 'HALF_UP',
}

/** "8 decimal places", "1 decimal place", "whole shares". */
export function placesText(places: number): string {
  if (places === 0) return 'whole shares'
  if (places === 1) return '1 decimal place'
  return `${places} decimal places`
}

/** Short form for labels: "8 decimals", "whole shares". */
export function placesShort(places: number): string {
  if (places === 0) return 'whole shares'
  if (places === 1) return '1 decimal'
  return `${places} decimals`
}

/** Compact form for column headers: "8dp", "0dp". */
export function placesDp(places: number): string {
  return `${places}dp`
}

/** The finer of the two precisions: the one differences are shown at. */
export function compareScale(p: Precision): number {
  if (p.ledger > p.settlement) return p.ledger
  return p.settlement
}

export const ROUNDING_RULES: { value: RoundingRule; label: string; help: string }[] = [
  { value: 'HALF_UP', label: 'Half up', help: 'Nearest; a 5 rounds away from zero. 1.125 → 1.13' },
  { value: 'HALF_EVEN', label: 'Half even (banker’s)', help: 'Nearest; a 5 rounds to the even digit. 1.125 → 1.12' },
  { value: 'HALF_DOWN', label: 'Half down', help: 'Nearest; a 5 rounds towards zero. 1.125 → 1.12' },
  { value: 'DOWN', label: 'Down (truncate)', help: 'Drops the extra digits. 1.129 → 1.12' },
  { value: 'UP', label: 'Up', help: 'Always away from zero. 1.121 → 1.13' },
  { value: 'FLOOR', label: 'Floor', help: 'Always towards negative infinity. -1.121 → -1.13' },
  { value: 'CEILING', label: 'Ceiling', help: 'Always towards positive infinity. 1.121 → 1.13' },
]

export function roundingLabel(rule: RoundingRule): string {
  for (const r of ROUNDING_RULES) {
    if (r.value === rule) return r.label
  }
  return rule
}

export interface ExampleTrade {
  /** The share count our ledger records. */
  ledger: string
  /** What the clearing house settles. */
  settled: string
  /** Ledger minus settled. */
  difference: string
}

/**
 * Follows one order through the engine at the given precision: `dollars` of a
 * stock priced at `price` gives a share count at the ledger's precision
 * (rounded half up, like the trade simulator), which the clearing house then
 * rounds to its own precision with its own rule.
 */
export function exampleTrade(p: Precision, dollars = '50.00', price = '189.45'): ExampleTrade {
  // shares = dollars / price, in units of 10^-ledger, rounded half up.
  // Both amounts are scaled to whole cents first so the division is exact.
  const cents = BigInt(dollars.replace('.', ''))
  const priceCents = BigInt(price.replace('.', ''))
  const scale = 10n ** BigInt(p.ledger)
  let units = (cents * scale) / priceCents
  const remainder = (cents * scale) % priceCents
  if (remainder * 2n >= priceCents) units += 1n

  const ledger = fromUnits(units, p.ledger)
  const settled = roundDecimal(ledger, p.settlement, p.rounding)
  const difference = subtract(ledger, settled, compareScale(p))
  return { ledger, settled, difference }
}
