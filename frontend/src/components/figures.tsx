import { group, isNegative, isZero, signed, splitAtSettlement } from '../lib/decimal'
import { clsx } from './ui'

/**
 * A ledger (8dp) figure with the digits settlement drops (beyond 2dp)
 * highlighted, so the reader sees exactly where a rounding break comes from.
 */
export function LedgerFigure({ value }: { value: string | null | undefined }) {
  if (value === null || value === undefined) return <Absent />
  const { kept, dropped } = splitAtSettlement(value)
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

export function DifferenceFigure({ value }: { value: string }) {
  return (
    <span className={clsx('num font-mono', isZero(value) ? 'text-ink-2' : 'text-ink')}>
      {signed(value)}
      <span className="sr-only">{isNegative(value) ? ' (ledger below settlement)' : ''}</span>
    </span>
  )
}

export function Absent() {
  return (
    <span className="text-ink-2" title="No position on this side">
      absent
    </span>
  )
}

export function DroppedDigitsKey() {
  return (
    <span className="inline-flex items-center gap-1.5 text-xs text-ink-2">
      <span className="num rounded-sm bg-dropped px-1 font-mono text-ink">567891</span>
      digits beyond 2dp that settlement drops
    </span>
  )
}
