import { usePrecision } from '../api/hooks'
import { group, isNegative, isZero, signed, splitAtSettlement } from '../lib/decimal'
import { placesText } from '../lib/precision'
import { clsx } from './ui'

/**
 * A ledger figure with the digits settlement drops highlighted, so the reader
 * sees exactly where a rounding break comes from. The split follows the
 * profile: with an 8dp ledger and 2dp settlement, the last 6 digits are dropped.
 */
export function LedgerFigure({ value }: { value: string | null | undefined }) {
  const precision = usePrecision()
  if (value === null || value === undefined) return <Absent />
  const { kept, dropped } = splitAtSettlement(value, precision.ledger, precision.settlement)
  const hasDropped = /[1-9]/.test(dropped)
  return (
    <span className="num font-mono" title={value}>
      {group(kept)}
      <span
        className={clsx('rounded-sm', hasDropped ? 'bg-dropped text-ink' : 'text-ink-2')}
        aria-label={hasDropped ? `, then ${dropped} dropped by settlement` : undefined}
      >
        {dropped}
      </span>
    </span>
  )
}

export function SettledFigure({ value }: { value: string | null | undefined }) {
  if (value === null || value === undefined) return <Absent />
  return <span className="num font-mono">{group(value)}</span>
}

export function DifferenceFigure({ value, className }: { value: string; className?: string }) {
  return (
    <span className={clsx('num font-mono', isZero(value) ? 'text-ink-2' : 'text-ink', className)}>
      {signed(value)}
      <span className="sr-only">{isNegative(value) ? ' (ledger below settlement)' : ''}</span>
    </span>
  )
}

export function Absent() {
  return (
    <span className="text-ink-2" title="No position on this side">
      none
    </span>
  )
}

export function DroppedDigitsKey() {
  const precision = usePrecision()
  let sample = '567891'
  if (precision.ledger > precision.settlement) {
    sample = '567891234567891234'.slice(0, precision.ledger - precision.settlement)
  }
  return (
    <span className="inline-flex items-center gap-1.5 text-xs text-ink-2">
      <span className="num rounded-sm bg-dropped px-1 font-mono text-ink">{sample}</span>
      digits beyond {placesText(precision.settlement)} that settlement drops
    </span>
  )
}
