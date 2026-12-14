import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import {
  ArrowRight,
  CircleCheck,
  CircleDashed,
  CircleX,
  FlaskConical,
  LoaderCircle,
  Play,
  ScrollText,
  ListChecks,
  Workflow,
  type LucideIcon,
} from 'lucide-react'
import { ApiError, type Overview } from '../api/client'
import {
  useGenerateSettlement,
  useOverview,
  useRunReconciliation,
  useSimulateTrades,
  type FaultCounts,
} from '../api/hooks'
import { CategoryIcon, RunStatusBadge } from '../components/badges'
import { BarList, ViewToggle, type ChartView } from '../components/charts'
import { Button, Card, ErrorBox, Field, Input, PageHeader, Spinner, Stat, Stepper, clsx } from '../components/ui'
import { CATEGORY_LABEL } from '../lib/breaks'
import { longDate } from '../lib/calendar'
import { count, duration, percent } from '../lib/format'
import { useSession } from '../state/session'

export function OverviewPage() {
  const { tradeDate } = useSession()
  const overview = useOverview(tradeDate)

  return (
    <>
      <PageHeader
        title="Overview"
        subtitle={
          tradeDate
            ? `Ledger (8dp) against clearing-house settlement (2dp) for trades on ${longDate(tradeDate)}.`
            : undefined
        }
      />
      {overview.isPending && <Spinner />}
      {overview.error && <ErrorBox error={overview.error} onRetry={() => void overview.refetch()} />}
      {overview.data && <OverviewBody o={overview.data} />}
    </>
  )
}

function OverviewBody({ o }: { o: Overview }) {
  const navigate = useNavigate()
  const [view, setView] = useState<ChartView>('chart')
  const run = o.latestRun

  return (
    <div className="space-y-6">
      <Pipeline o={o} />

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Stat
          hero
          label="Open breaks on this date"
          value={count(o.openBreaks)}
          note={o.openBreaksAllDates !== o.openBreaks ? `${count(o.openBreaksAllDates)} across all dates` : 'Needs an operator'}
        />
        <Stat label="Symbols compared" value={count(run?.symbolsCompared)} note={run ? 'In the latest run' : 'No run yet'} />
        <Stat
          label="Breaks detected"
          value={count(run?.breaksDetected)}
          note={run ? `${count(run.roundingBreaks)} were rounding` : 'No run yet'}
        />
        <Stat
          label="Auto-resolved"
          value={count(run?.autoResolved)}
          note={run && run.breaksDetected ? `${percent(run.autoResolved ?? 0, run.breaksDetected)} of breaks` : '–'}
        />
      </div>

      <div className="grid gap-6 lg:grid-cols-5">
        <Card
          className="lg:col-span-3"
          title="Open breaks by category"
          subtitle={`Trade date ${longDate(o.tradeDate)} · click a category to open it`}
          actions={<ViewToggle value={view} onChange={setView} />}
        >
          {o.openBreaks === 0 && view === 'chart' ? (
            <div className="flex items-center gap-2 py-6 text-sm text-ink-2">
              <CircleCheck className="size-4 text-good" aria-hidden />
              {run ? 'Nothing open. Every break on this date is resolved.' : 'No reconciliation run on this date yet.'}
            </div>
          ) : (
            <BarList
              view={view}
              valueLabel="Open breaks"
              rows={o.openBreaksByCategory.map((c) => ({
                key: c.category,
                name: CATEGORY_LABEL[c.category],
                value: c.count,
                label: (
                  <span className="flex items-center gap-2">
                    <CategoryIcon category={c.category} />
                    {CATEGORY_LABEL[c.category]}
                  </span>
                ),
                onClick: () => navigate(`/breaks?category=${c.category}`),
              }))}
            />
          )}
        </Card>

        <Card
          className="lg:col-span-2"
          title="Latest run"
          actions={
            run && (
              <Link to={`/runs/${run.runId}`} className="inline-flex items-center gap-1 text-xs text-accent-text hover:underline">
                Details <ArrowRight className="size-3" aria-hidden />
              </Link>
            )
          }
        >
          {run ? (
            <dl className="space-y-2.5 text-sm">
              <Line label="Status"><RunStatusBadge status={run.status} /></Line>
              <Line label="Run"><span className="font-mono text-xs">{run.runId}</span></Line>
              <Line label="Rounding">{count(run.roundingBreaks)}</Line>
              <Line label="Tolerance exceeded">{count(run.toleranceBreaks)}</Line>
              <Line label="Critical">{count(run.criticalBreaks)}</Line>
              <Line label="Missing (either side)">{count(run.missingBreaks)}</Line>
              <Line label="Superseded from earlier runs">{count(run.superseded)}</Line>
              <Line label="Took">{duration(run.durationMs)}</Line>
              {run.failureReason && <p className="text-critical-text">{run.failureReason}</p>}
            </dl>
          ) : (
            <p className="text-sm text-ink-2">Load settlement, then run a reconciliation to see results here.</p>
          )}
        </Card>
      </div>

      <DemoCard tradeDate={o.tradeDate} />
    </div>
  )
}

function Line({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-4">
      <dt className="text-ink-2">{label}</dt>
      <dd className="num">{children}</dd>
    </div>
  )
}

// ------------------------------------------------------------ pipeline

type StepState = 'done' | 'todo' | 'failed' | 'blocked'

function Pipeline({ o }: { o: Overview }) {
  const simulate = useSimulateTrades()
  const generate = useGenerateSettlement()
  const reconcile = useRunReconciliation()

  const tradesDone = o.trades.fills > 0
  const settlementDone = o.settlement.loaded
  const run = o.latestRun
  const runState: StepState = !settlementDone ? 'blocked' : !run ? 'todo' : run.status === 'FAILED' ? 'failed' : 'done'

  return (
    <ol className="grid gap-3 md:grid-cols-3" aria-label="Daily reconciliation steps">
      <Step
        n={1}
        icon={ScrollText}
        title="Trades recorded"
        state={tradesDone ? 'done' : 'todo'}
        summary={
          tradesDone ? `${count(o.trades.fills)} fills across ${count(o.trades.symbols)} symbols` : 'No fills on this date yet'
        }
        action={
          <Button
            size="sm"
            busy={simulate.isPending}
            onClick={() => simulate.mutate({ tradeDate: o.tradeDate, count: 50 })}
          >
            Simulate 50 fills
          </Button>
        }
      />
      <Step
        n={2}
        icon={ListChecks}
        title="Settlement loaded"
        state={settlementDone ? 'done' : tradesDone ? 'todo' : 'blocked'}
        summary={
          settlementDone
            ? `${count(o.settlement.records)} records · ${o.settlement.source === 'FILE' ? 'uploaded file' : 'simulated'} · settles ${longDate(o.settlementDate)}`
            : `Settles T+1 on ${longDate(o.settlementDate)}`
        }
        action={
          settlementDone ? (
            <Link to="/settlement" className="text-xs text-accent-text hover:underline">
              Replace or upload
            </Link>
          ) : (
            <Button
              size="sm"
              busy={generate.isPending}
              disabled={!tradesDone}
              onClick={() =>
                generate.mutate({
                  tradeDate: o.tradeDate,
                  replace: false,
                  faults: { missing: 0, phantom: 0, tolerance: 0, critical: 0 },
                })
              }
            >
              Generate clean settlement
            </Button>
          )
        }
      />
      <Step
        n={3}
        icon={Workflow}
        title="Reconciled"
        state={runState}
        summary={
          run
            ? run.status === 'COMPLETED'
              ? `${count(run.breaksDetected)} breaks · ${count(run.autoResolved)} auto-resolved`
              : run.status === 'FAILED'
                ? 'Last run failed'
                : 'Running…'
            : settlementDone
              ? 'Ready to run'
              : 'Needs settlement first'
        }
        action={
          <Button
            size="sm"
            variant={settlementDone && !run ? 'primary' : 'secondary'}
            busy={reconcile.isPending}
            disabled={!settlementDone}
            icon={<Play className="size-3.5" aria-hidden />}
            onClick={() => reconcile.mutate({ tradeDate: o.tradeDate })}
          >
            {run ? 'Run again' : 'Run reconciliation'}
          </Button>
        }
      />
    </ol>
  )
}

const STEP_STATE: Record<StepState, { icon: LucideIcon; className: string; label: string }> = {
  done: { icon: CircleCheck, className: 'text-good', label: 'Done' },
  todo: { icon: CircleDashed, className: 'text-series-1', label: 'To do' },
  failed: { icon: CircleX, className: 'text-critical', label: 'Failed' },
  blocked: { icon: CircleDashed, className: 'text-ink-2', label: 'Waiting' },
}

function Step({
  n,
  icon: Icon,
  title,
  state,
  summary,
  action,
}: {
  n: number
  icon: LucideIcon
  title: string
  state: StepState
  summary: string
  action: React.ReactNode
}) {
  const s = STEP_STATE[state]
  return (
    <li className="flex flex-col justify-between gap-3 rounded-xl border border-line bg-surface px-5 py-4">
      <div className="flex items-start gap-3">
        <div className="grid size-8 shrink-0 place-items-center rounded-lg bg-wash">
          <Icon className="size-4 text-ink-2" aria-hidden />
        </div>
        <div className="min-w-0 flex-1">
          <div className="flex items-center justify-between gap-2">
            <span className="text-sm font-medium">
              <span className="text-ink-2">{n}.</span> {title}
            </span>
            <span className="flex items-center gap-1 text-xs text-ink-2">
              <s.icon className={clsx('size-3.5', s.className)} aria-hidden />
              {s.label}
            </span>
          </div>
          <p className="mt-0.5 text-xs text-ink-2">{summary}</p>
        </div>
      </div>
      <div className="flex justify-end">{action}</div>
    </li>
  )
}

// ---------------------------------------------------------------- demo

type DemoStep = 'trades' | 'settlement' | 'run'
type DemoStatus = 'idle' | 'running' | 'done' | 'failed'

const DEFAULT_FAULTS: FaultCounts = { missing: 1, phantom: 1, tolerance: 1, critical: 1 }

function DemoCard({ tradeDate }: { tradeDate: string }) {
  const navigate = useNavigate()
  const simulate = useSimulateTrades({ quiet: true })
  const generate = useGenerateSettlement({ quiet: true })
  const reconcile = useRunReconciliation({ quiet: true })

  const [fills, setFills] = useState(200)
  const [faults, setFaults] = useState<FaultCounts>(DEFAULT_FAULTS)
  const [progress, setProgress] = useState<Record<DemoStep, DemoStatus>>({ trades: 'idle', settlement: 'idle', run: 'idle' })
  const [notes, setNotes] = useState<Partial<Record<DemoStep, string>>>({})
  const [error, setError] = useState<unknown>(null)
  const [runId, setRunId] = useState<string | null>(null)
  const busy = Object.values(progress).includes('running')
  const fillsValid = Number.isInteger(fills) && fills >= 1 && fills <= 10000

  async function start() {
    setError(null)
    setRunId(null)
    setNotes({})
    setProgress({ trades: 'idle', settlement: 'idle', run: 'idle' })
    let step: DemoStep = 'trades'
    try {
      setProgress((p) => ({ ...p, trades: 'running' }))
      const sim = await simulate.mutateAsync({ tradeDate, count: fills })
      setNotes((n) => ({ ...n, trades: `${count(sim.recorded)} fills recorded` }))
      setProgress((p) => ({ ...p, trades: 'done', settlement: 'running' }))

      step = 'settlement'
      const st = await generate.mutateAsync({ tradeDate, replace: true, faults })
      setNotes((n) => ({
        ...n,
        settlement: `${count(st.recordsWritten)} records, ${st.injectedFaults.length} faults injected`,
      }))
      setProgress((p) => ({ ...p, settlement: 'done', run: 'running' }))

      step = 'run'
      const run = await reconcile.mutateAsync({ tradeDate })
      setRunId(run.runId)
      setNotes((n) => ({
        ...n,
        run:
          run.status === 'COMPLETED'
            ? `${count(run.breaksDetected)} breaks, ${count(run.autoResolved)} auto-resolved`
            : `Run ${run.status.toLowerCase()}`,
      }))
      setProgress((p) => ({ ...p, run: run.status === 'COMPLETED' ? 'done' : 'failed' }))
    } catch (e) {
      setError(e)
      setProgress((p) => ({ ...p, [step]: 'failed' }))
    }
  }

  const setFault = (k: keyof FaultCounts) => (v: number) => setFaults((f) => ({ ...f, [k]: v }))
  const totalFaults = faults.missing + faults.phantom + faults.tolerance + faults.critical

  return (
    <Card
      title={
        <span className="flex items-center gap-2">
          <FlaskConical className="size-4 text-ink-2" aria-hidden /> Run the full demo
        </span>
      }
      subtitle={`Simulates fills, loads a T+1 settlement file with deliberate faults, and reconciles ${longDate(tradeDate)}. Replaces any settlement already loaded for this date.`}
    >
      <div className="grid gap-6 lg:grid-cols-3">
        <div className="space-y-3">
          <Field label="Fills to simulate" hint="Added to fills already on this date. 1 to 10,000.">
            <Input
              type="number"
              min={1}
              max={10000}
              value={Number.isNaN(fills) ? '' : fills}
              onChange={(e) => setFills(e.target.valueAsNumber)}
              aria-invalid={!fillsValid}
            />
          </Field>
          <Button
            variant="primary"
            className="w-full"
            busy={busy}
            disabled={!fillsValid}
            icon={<Play className="size-4" aria-hidden />}
            onClick={() => void start()}
          >
            Run demo
          </Button>
        </div>
        <div>
          <div className="mb-1 text-xs font-medium text-ink-2">Faults to inject ({totalFaults})</div>
          <Stepper label="Missing settlement" hint="Drop a symbol from the file" value={faults.missing} onChange={setFault('missing')} />
          <Stepper label="Phantom settlement" hint="Settle a symbol nobody traded" value={faults.phantom} onChange={setFault('phantom')} />
          <Stepper label="Tolerance breach" hint="Shift a position by 0.05" value={faults.tolerance} onChange={setFault('tolerance')} />
          <Stepper label="Critical breach" hint="Shift a position by 1.00" value={faults.critical} onChange={setFault('critical')} />
        </div>
        <div>
          <div className="mb-2 text-xs font-medium text-ink-2">Progress</div>
          <ol className="space-y-3">
            <DemoLine label="Simulate fills" status={progress.trades} note={notes.trades} />
            <DemoLine label="Load settlement with faults" status={progress.settlement} note={notes.settlement} />
            <DemoLine label="Run reconciliation" status={progress.run} note={notes.run} />
          </ol>
          {error !== null && (
            <div className="mt-3">
              <ErrorBox error={error} />
            </div>
          )}
          {runId && progress.run === 'done' && (
            <div className="mt-4 flex flex-wrap gap-2">
              <Button size="sm" variant="primary" onClick={() => navigate('/breaks')}>
                Work the breaks
              </Button>
              <Button size="sm" onClick={() => navigate('/positions')}>
                See positions
              </Button>
            </div>
          )}
          {error instanceof ApiError && error.status === 409 && (
            <p className="mt-2 text-xs text-ink-2">Another run may be in progress for this date. Try again in a moment.</p>
          )}
        </div>
      </div>
    </Card>
  )
}

function DemoLine({ label, status, note }: { label: string; status: DemoStatus; note?: string }) {
  const Icon = status === 'done' ? CircleCheck : status === 'failed' ? CircleX : status === 'running' ? LoaderCircle : CircleDashed
  return (
    <li className="flex items-start gap-2.5 text-sm">
      <Icon
        className={clsx(
          'mt-0.5 size-4 shrink-0',
          status === 'done' && 'text-good',
          status === 'failed' && 'text-critical',
          status === 'running' && 'animate-spin text-series-1',
          status === 'idle' && 'text-ink-2',
        )}
        aria-hidden
      />
      <div>
        <div className={status === 'idle' ? 'text-ink-2' : undefined}>{label}</div>
        {note && <div className="text-xs text-ink-2">{note}</div>}
      </div>
    </li>
  )
}
