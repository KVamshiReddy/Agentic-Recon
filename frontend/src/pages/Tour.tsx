import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { ArrowRight, CircleCheck, Lock, Play, RotateCcw } from 'lucide-react'
import type { Run, SettlementResult, SimulationResult } from '../api/client'
import {
  usePrecision,
  useBreaks,
  useGenerateSettlement,
  usePositions,
  useRunReconciliation,
  useSimulateTrades,
  type FaultCounts,
} from '../api/hooks'
import { CategoryBadge } from '../components/badges'
import { DifferenceFigure, DroppedDigitsKey, LedgerFigure, SettledFigure } from '../components/figures'
import { roundDecimal } from '../lib/decimal'
import { placesText } from '../lib/precision'
import { Term } from '../components/help'
import { Button, Checkbox, ErrorBox, PageHeader, Select, Table, Td, Th, clsx } from '../components/ui'
import { categoryHelp } from '../lib/breaks'
import { longDate, settlementDate } from '../lib/calendar'
import { count } from '../lib/format'
import { useSession } from '../state/session'

type Step = 1 | 2 | 3 | 4

const FAULTS: { key: keyof FaultCounts; label: string; hint: string }[] = [
  { key: 'missing', label: 'Leave one of our symbols out of the file', hint: 'becomes “Missing settlement”' },
  { key: 'phantom', label: 'Add a symbol nobody traded', hint: 'becomes “Missing internal”' },
  { key: 'tolerance', label: 'Nudge one position by 0.05 shares', hint: 'becomes “Tolerance exceeded”' },
  { key: 'critical', label: 'Nudge one position by 1.00 share', hint: 'becomes “Critical”' },
]

/**
 * The demo as a story: four steps, each explained with the real numbers it
 * produced. Everything it does is ordinary API calls, so the data it leaves
 * behind is what the rest of the app shows.
 */
export function TourPage() {
  const { tradeDate, settlementHolidays } = useSession()
  const [step, setStep] = useState<Step>(1)
  const [sim, setSim] = useState<SimulationResult | null>(null)
  const [settled, setSettled] = useState<SettlementResult | null>(null)
  const [run, setRun] = useState<Run | null>(null)

  const restart = () => {
    setSim(null)
    setSettled(null)
    setRun(null)
    setStep(1)
  }

  if (!tradeDate) return null
  const settleDate = longDate(settlementDate(tradeDate, settlementHolidays))

  return (
    <>
      <PageHeader
        title="Guided tour"
        subtitle={
          <>
            Four steps, about two minutes. Everything happens for real on the <Term k="tradeDate">trade date</Term>{' '}
            {longDate(tradeDate)}, so the rest of the app shows the same data afterwards.
          </>
        }
        actions={
          step > 1 && (
            <Button variant="ghost" icon={<RotateCcw className="size-4" aria-hidden />} onClick={restart}>
              Start over
            </Button>
          )
        }
      />

      <ol className="space-y-4">
        <StepCard
          n={1}
          current={step}
          title="Record the day’s trades"
          done={sim && `${count(sim.recorded)} trades recorded for ${longDate(tradeDate)}.`}
        >
          <TradesStep tradeDate={tradeDate} onDone={(r) => { setSim(r); setStep(2) }} />
        </StepCard>

        <StepCard
          n={2}
          current={step}
          title="Receive the clearing house’s file"
          done={settled && `Settlement file loaded: ${count(settled.recordsWritten)} symbols, with ${settled.injectedFaults.length} deliberate problems.`}
        >
          <SettlementStep tradeDate={tradeDate} settleDate={settleDate} onDone={(r) => { setSettled(r); setStep(3) }} />
        </StepCard>

        <StepCard
          n={3}
          current={step}
          title="Reconcile: compare the two"
          done={run && `Compared ${count(run.symbolsCompared)} symbols and found ${count(run.breaksDetected)} differences.`}
        >
          <ReconcileStep tradeDate={tradeDate} onDone={(r) => { setRun(r); setStep(4) }} />
        </StepCard>

        <StepCard n={4} current={step} title="Work a break yourself" done={null}>
          {run && <ResultStep run={run} />}
        </StepCard>
      </ol>
    </>
  )
}

function StepCard({
  n,
  current,
  title,
  done,
  children,
}: {
  n: Step
  current: Step
  title: string
  done: ReactNode
  children: ReactNode
}) {
  const state = n < current ? 'done' : n === current ? 'active' : 'locked'
  return (
    <li
      className={clsx(
        'rounded-lg border bg-surface',
        state === 'active' ? 'border-series-1 shadow-sm' : 'border-line',
        state === 'locked' && 'opacity-60',
      )}
      aria-current={state === 'active' ? 'step' : undefined}
    >
      <div className="flex items-center gap-3 px-6 py-4">
        <span
          className={clsx(
            'grid size-8 shrink-0 place-items-center rounded-full text-sm font-semibold',
            state === 'active' ? 'bg-accent text-white' : 'bg-wash text-ink-2',
          )}
        >
          {state === 'done' ? <CircleCheck className="size-4 text-good" aria-label="Done" /> : n}
        </span>
        <div className="min-w-0 flex-1">
          <div className="font-medium">{title}</div>
          {state === 'done' && done && <div className="text-sm text-ink-2">{done}</div>}
        </div>
        {state === 'locked' && <Lock className="size-4 text-ink-2" aria-label="Finish the earlier steps first" />}
      </div>
      {state === 'active' && <div className="border-t border-line px-6 py-5">{children}</div>}
    </li>
  )
}

function Explain({ children }: { children: ReactNode }) {
  return <div className="mb-5 max-w-3xl space-y-2 text-sm leading-relaxed">{children}</div>
}

// ------------------------------------------------------------- step 1

function TradesStep({ tradeDate, onDone }: { tradeDate: string; onDone: (r: SimulationResult) => void }) {
  const precision = usePrecision()
  const simulate = useSimulateTrades({ quiet: true })
  const [n, setN] = useState(200)
  return (
    <>
      <Explain>
        <p>
          Customers place orders in dollars, like “$50 of AAPL”, so they end up with fractions of a share. Each fill is
          written to our <Term k="ledger">ledger</Term> to {placesText(precision.ledger)}.
        </p>
        <p className="text-ink-2">We’ll simulate a day of random fills across ten well-known stocks.</p>
      </Explain>
      <div className="flex flex-wrap items-end gap-3">
        <label className="block">
          <span className="mb-1 block text-xs font-medium text-ink-2">How many trades</span>
          <Select className="w-40" value={n} onChange={(e) => setN(Number(e.target.value))}>
            {[50, 200, 1000].map((v) => (
              <option key={v} value={v}>{count(v)} trades</option>
            ))}
          </Select>
        </label>
        <Button
          variant="primary"
          busy={simulate.isPending}
          icon={<Play className="size-4" aria-hidden />}
          onClick={() => simulate.mutate({ tradeDate, count: n }, { onSuccess: onDone })}
        >
          Record trades
        </Button>
      </div>
      {simulate.error && <div className="mt-4"><ErrorBox error={simulate.error} /></div>}
    </>
  )
}

// ------------------------------------------------------------- step 2

function SettlementStep({
  tradeDate,
  settleDate,
  onDone,
}: {
  tradeDate: string
  settleDate: string
  onDone: (r: SettlementResult) => void
}) {
  const generate = useGenerateSettlement({ quiet: true })
  const precision = usePrecision()
  const positions = usePositions(tradeDate)
  const [faults, setFaults] = useState<FaultCounts>({ missing: 1, phantom: 1, tolerance: 1, critical: 1 })
  const preview = (positions.data ?? []).filter((p) => p.internalPosition !== null).slice(0, 4)

  return (
    <>
      <Explain>
        <p>
          On {settleDate}, one business day later (<Term k="t1">T+1</Term>), the clearing house sends its{' '}
          <Term k="settlement">settlement</Term> file. It totals each symbol and keeps only <strong>{placesText(precision.settlement)}</strong>.
          Here is what our ledger says we should see:
        </p>
      </Explain>
      {preview.length > 0 && (
        <div className="mb-5 max-w-xl overflow-hidden rounded-lg border border-line">
          <Table>
            <thead>
              <tr>
                <Th>Symbol</Th>
                <Th align="right">Our ledger total</Th>
                <Th align="right">What settlement will keep</Th>
              </tr>
            </thead>
            <tbody>
              {preview.map((p) => (
                <tr key={p.symbol}>
                  <Td className="font-medium">{p.symbol}</Td>
                  <Td align="right"><LedgerFigure value={p.internalPosition} /></Td>
                  <Td align="right">
                    {p.internalPosition && <SettledFigure value={roundDecimal(p.internalPosition, precision.settlement, precision.rounding)} />}
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
          <div className="px-4 py-2"><DroppedDigitsKey /></div>
        </div>
      )}
      <Explain>
        <p>
          A real file is usually clean apart from rounding. To show what the engine catches, we’ll slip in some
          problems. Untick any you don’t want.
        </p>
      </Explain>
      <div className="mb-5 grid max-w-3xl gap-2 sm:grid-cols-2">
        {FAULTS.map((f) => (
          <Checkbox
            key={f.key}
            checked={faults[f.key] > 0}
            onChange={(v) => setFaults((cur) => ({ ...cur, [f.key]: v ? 1 : 0 }))}
            label={f.label}
            hint={f.hint}
          />
        ))}
      </div>
      <Button
        variant="primary"
        busy={generate.isPending}
        icon={<Play className="size-4" aria-hidden />}
        onClick={() => generate.mutate({ tradeDate, replace: true, faults }, { onSuccess: onDone })}
      >
        Load the settlement file
      </Button>
      <p className="mt-2 text-xs text-ink-2">Replaces any settlement file already loaded for this date.</p>
      {generate.error && <div className="mt-4"><ErrorBox error={generate.error} /></div>}
    </>
  )
}

// ------------------------------------------------------------- step 3

function ReconcileStep({ tradeDate, onDone }: { tradeDate: string; onDone: (r: Run) => void }) {
  const { settings } = useSession()
  const reconcile = useRunReconciliation({ quiet: true })
  return (
    <>
      <Explain>
        <p>
          Now the engine compares the two, symbol by symbol. Each difference becomes a <Term k="break">break</Term> and is
          sorted by size:
        </p>
        <ul className="list-disc space-y-1 pl-5 text-ink-2">
          <li>
            up to <strong className="text-ink">{settings?.roundingThreshold ?? '0.005'}</strong> shares is rounding, and is{' '}
            <Term k="autoResolve">closed automatically</Term>;
          </li>
          <li>anything bigger, or a symbol missing on either side, is left open for a person.</li>
        </ul>
      </Explain>
      <Button
        variant="primary"
        busy={reconcile.isPending}
        icon={<Play className="size-4" aria-hidden />}
        onClick={() => reconcile.mutate({ tradeDate }, { onSuccess: onDone })}
      >
        Run the reconciliation
      </Button>
      {reconcile.error && <div className="mt-4"><ErrorBox error={reconcile.error} /></div>}
    </>
  )
}

// ------------------------------------------------------------- step 4

function ResultStep({ run }: { run: Run }) {
  const precision = usePrecision()
  const open = useBreaks({ runId: run.runId, open: true, page: 0, size: 20, sort: 'id,asc' })
  const rows = open.data?.content ?? []
  const first = rows[0]

  if (run.status !== 'COMPLETED') {
    return (
      <p role="alert" className="text-sm">
        The run did not complete: {run.failureReason ?? 'unknown reason'}. Use “Start over” to try again.
      </p>
    )
  }

  return (
    <>
      <div className="mb-6 grid gap-3 sm:grid-cols-3">
        <Outcome value={count(run.symbolsCompared)} label="symbols compared" />
        <Outcome value={count(run.autoResolved)} label="were only rounding, closed automatically" good />
        <Outcome value={count(rows.length)} label={rows.length === 1 ? 'needs a person' : 'need a person'} />
      </div>
      {rows.length > 0 ? (
        <>
          <p className="mb-3 text-sm">These are the problems we slipped into the file, caught and explained:</p>
          <ul className="mb-6 divide-y divide-line rounded-lg border border-line">
            {rows.map((b) => (
              <li key={b.breakId} className="grid gap-2 px-4 py-3 sm:grid-cols-[6rem_12rem_1fr_auto] sm:items-center">
                <span className="font-medium">{b.symbol}</span>
                <span><CategoryBadge category={b.category} /></span>
                <span className="text-sm text-ink-2">{categoryHelp(b.category, precision)}</span>
                <span className="text-right text-sm">
                  <DifferenceFigure value={b.difference} />
                </span>
              </li>
            ))}
          </ul>
          <Explain>
            <p>
              Your turn. Open a break and compare the two figures. The AI can suggest a likely cause, and when the app
              can work out a correction it offers a fix for you to approve. Otherwise write a short note and close it.
              Every action is kept in its <Term k="audit">audit trail</Term>.
            </p>
          </Explain>
          <div className="flex flex-wrap gap-3">
            {first && (
              <Link
                to={`/breaks?break=${encodeURIComponent(first.breakId)}`}
                className="inline-flex h-10 items-center gap-2 rounded-lg bg-accent px-4 text-sm font-medium text-white hover:bg-[#85202e]"
              >
                Open the {first.symbol} break <ArrowRight className="size-4" aria-hidden />
              </Link>
            )}
            <Link to="/positions" className="inline-flex h-10 items-center rounded-lg border border-line px-4 text-sm font-medium hover:bg-wash">
              See all positions side by side
            </Link>
            <Link to="/dashboard" className="inline-flex h-10 items-center rounded-lg px-4 text-sm font-medium text-ink-2 hover:bg-wash hover:text-ink">
              Go to the dashboard
            </Link>
          </div>
        </>
      ) : (
        <p className="text-sm">
          Every difference was rounding, so nothing needs a person. Start over and tick some problems to see them caught.
        </p>
      )}
    </>
  )
}

function Outcome({ value, label, good }: { value: string; label: string; good?: boolean }) {
  return (
    <div className="rounded-lg bg-wash px-4 py-3">
      <div className="flex items-center gap-2 text-2xl font-semibold">
        {good && <CircleCheck className="size-5 text-good" aria-hidden />}
        {value}
      </div>
      <div className="text-sm text-ink-2">{label}</div>
    </div>
  )
}
