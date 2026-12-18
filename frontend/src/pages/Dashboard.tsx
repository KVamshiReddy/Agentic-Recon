import { useState, type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router'
import {
  ArrowRight,
  CircleCheck,
  CircleX,
  Compass,
  FileUp,
  ListChecks,
  Play,
  ScrollText,
  TriangleAlert,
  Workflow,
  type LucideIcon,
} from 'lucide-react'
import type { Overview } from '../api/client'
import { useGenerateSettlement, useOverview, usePrecision, useRunReconciliation, useSimulateTrades } from '../api/hooks'
import { CategoryIcon, RunStatusBadge } from '../components/badges'
import { BarList, ViewToggle, type ChartView } from '../components/charts'
import { InfoTip, Term } from '../components/help'
import { Button, Card, ErrorBox, PageHeader, Spinner, Stat, clsx } from '../components/ui'
import { CATEGORY_LABEL } from '../lib/breaks'
import { placesText } from '../lib/precision'
import { longDate } from '../lib/calendar'
import { count, duration, shortId } from '../lib/format'
import { useSession } from '../state/session'

export function DashboardPage() {
  const { tradeDate } = useSession()
  const overview = useOverview(tradeDate)

  return (
    <>
      <PageHeader
        title="Dashboard"
        subtitle={tradeDate && <>Where things stand for trades on {longDate(tradeDate)}. Change the date in the top bar.</>}
      />
      {overview.isPending && <Spinner />}
      {overview.error && <ErrorBox error={overview.error} onRetry={() => void overview.refetch()} />}
      {overview.data && <DashboardBody o={overview.data} />}
    </>
  )
}

function DashboardBody({ o }: { o: Overview }) {
  const precision = usePrecision()
  const run = o.latestRun
  const reconciled = run?.status === 'COMPLETED'
  return (
    <div className="space-y-6">
      <NextAction o={o} />
      <Steps o={o} />
      {reconciled && run ? (
        <>
          <div className="grid gap-4 sm:grid-cols-3">
            <Stat
              hero
              label={<>Breaks that need a person <InfoTip text="Differences rounding can’t explain, or a symbol missing on one side. They stay open until someone reviews and closes them." /></>}
              value={count(o.openBreaks)}
              note={
                o.openBreaks === 0
                  ? 'Nothing to do on this date'
                  : o.openBreaksAllDates !== o.openBreaks
                    ? `${count(o.openBreaksAllDates)} across all dates`
                    : undefined
              }
            />
            <Stat
              label={<>Closed automatically <InfoTip text={`Rounding leftovers: the ledger keeps ${placesText(precision.ledger)} and settlement keeps ${placesText(precision.settlement)}. The engine closes these itself and records why.`} /></>}
              value={count(run.autoResolved)}
              note={`of ${count(run.breaksDetected)} differences found`}
            />
            <Stat
              label={<>Symbols compared <InfoTip text="Every symbol that appears in our ledger, the settlement file, or both." /></>}
              value={count(run.symbolsCompared)}
              note={`${count((run.symbolsCompared ?? 0) - (run.breaksDetected ?? 0))} matched exactly`}
            />
          </div>
          <div className="grid gap-6 lg:grid-cols-5">
            <OpenByCategory o={o} />
            <LatestRun o={o} />
          </div>
        </>
      ) : (
        <TourInvite />
      )}
    </div>
  )
}

// ---------------------------------------------------------- next action

type Tone = 'info' | 'warn' | 'good' | 'bad'

function NextAction({ o }: { o: Overview }) {
  const navigate = useNavigate()
  const reconcile = useRunReconciliation()
  const run = o.latestRun

  let tone: Tone
  let icon: LucideIcon
  let headline: string
  let detail: ReactNode
  let action: ReactNode = null

  if (o.trades.fills === 0) {
    tone = 'info'
    icon = ScrollText
    headline = 'No trades recorded for this date yet.'
    detail = 'Start with the guided tour, which fills in this date with example trades and walks you through the rest.'
    action = (
      <Button variant="primary" icon={<Compass className="size-4" aria-hidden />} onClick={() => navigate('/tour')}>
        Start the guided tour
      </Button>
    )
  } else if (!o.settlement.loaded) {
    tone = 'info'
    icon = ListChecks
    headline = 'Waiting for the clearing house’s settlement file.'
    detail = <>Trades on this date settle on {longDate(o.settlementDate)} (<Term k="t1">T+1</Term>). Load the file to compare.</>
    action = (
      <Button variant="primary" icon={<FileUp className="size-4" aria-hidden />} onClick={() => navigate('/settlement')}>
        Load settlement
      </Button>
    )
  } else if (!run) {
    tone = 'info'
    icon = Workflow
    headline = 'Ready to reconcile.'
    detail = 'Trades and settlement are both in. Run the comparison to find the differences.'
    action = (
      <Button
        variant="primary"
        busy={reconcile.isPending}
        icon={<Play className="size-4" aria-hidden />}
        onClick={() => reconcile.mutate({ tradeDate: o.tradeDate })}
      >
        Run reconciliation
      </Button>
    )
  } else if (run.status === 'FAILED') {
    tone = 'bad'
    icon = CircleX
    headline = 'The last reconciliation failed.'
    detail = run.failureReason ?? 'No changes were made. You can run it again.'
    action = (
      <Button busy={reconcile.isPending} onClick={() => reconcile.mutate({ tradeDate: o.tradeDate })}>
        Run again
      </Button>
    )
  } else if (o.openBreaks > 0) {
    tone = 'warn'
    icon = TriangleAlert
    headline = `${count(o.openBreaks)} ${o.openBreaks === 1 ? 'break needs' : 'breaks need'} your attention.`
    detail = `${count(run.autoResolved)} rounding differences were closed automatically. The rest can’t be explained by rounding.`
    action = (
      <Button variant="primary" onClick={() => navigate('/breaks')}>
        Review breaks <ArrowRight className="size-4" aria-hidden />
      </Button>
    )
  } else {
    tone = 'good'
    icon = CircleCheck
    headline = 'All clear for this date.'
    detail = 'Every difference has been resolved. Nothing needs a person.'
  }

  const Icon = icon
  return (
    <section
      aria-live="polite"
      className={clsx(
        'rise flex flex-wrap items-center gap-x-6 gap-y-4 rounded-lg border border-l-4 px-6 py-5 shadow-paper',
        tone === 'info' && 'border-line bg-surface',
        tone === 'info' && 'border-l-series-1',
        tone === 'warn' && 'border-l-warning bg-[color-mix(in_srgb,var(--warning)_9%,var(--surface))]',
        tone === 'good' && 'border-l-good bg-[color-mix(in_srgb,var(--good)_8%,var(--surface))]',
        tone === 'bad' && 'border-l-critical bg-[color-mix(in_srgb,var(--critical)_8%,var(--surface))]',
      )}
    >
      <Icon
        className={clsx(
          'size-6 shrink-0',
          tone === 'info' && 'text-series-1',
          tone === 'warn' && 'text-warning',
          tone === 'good' && 'text-good',
          tone === 'bad' && 'text-critical',
        )}
        aria-hidden
      />
      <div className="min-w-0 flex-1">
        <div className="display text-[26px] leading-tight font-[500]">{headline}</div>
        <div className="mt-0.5 text-sm text-ink-2">{detail}</div>
      </div>
      {action}
    </section>
  )
}

// ---------------------------------------------------------------- steps

function Steps({ o }: { o: Overview }) {
  const simulate = useSimulateTrades()
  const generate = useGenerateSettlement()
  const reconcile = useRunReconciliation()
  const run = o.latestRun
  const tradesDone = o.trades.fills > 0
  const settled = o.settlement.loaded

  return (
    <ol className="grid gap-3 md:grid-cols-3" aria-label="The day’s three steps">
      <StepTile
        n={1}
        icon={ScrollText}
        title="Trades"
        done={tradesDone}
        summary={tradesDone ? `${count(o.trades.fills)} trades in ${count(o.trades.symbols)} symbols` : 'None yet'}
        action={
          <Button size="sm" variant="ghost" busy={simulate.isPending} onClick={() => simulate.mutate({ tradeDate: o.tradeDate, count: 50 })}>
            + 50 example trades
          </Button>
        }
      />
      <StepTile
        n={2}
        icon={ListChecks}
        title="Settlement file"
        done={settled}
        summary={
          settled
            ? `${count(o.settlement.records)} symbols, ${o.settlement.source === 'FILE' ? 'uploaded' : 'generated'}`
            : `Due ${longDate(o.settlementDate)}`
        }
        action={
          settled ? (
            <Link to="/settlement" className="text-xs text-accent-text hover:underline">View or replace</Link>
          ) : (
            <Button
              size="sm"
              variant="ghost"
              busy={generate.isPending}
              disabled={!tradesDone}
              onClick={() =>
                generate.mutate({ tradeDate: o.tradeDate, replace: false, faults: { missing: 0, phantom: 0, tolerance: 0, critical: 0 } })
              }
            >
              Generate a clean file
            </Button>
          )
        }
      />
      <StepTile
        n={3}
        icon={Workflow}
        title="Reconciliation"
        done={run?.status === 'COMPLETED'}
        failed={run?.status === 'FAILED'}
        summary={
          run?.status === 'COMPLETED'
            ? `${count(run.breaksDetected)} differences found`
            : run?.status === 'FAILED'
              ? 'Failed'
              : settled
                ? 'Ready to run'
                : 'Needs the settlement file'
        }
        action={
          <Button
            size="sm"
            variant="ghost"
            busy={reconcile.isPending}
            disabled={!settled}
            onClick={() => reconcile.mutate({ tradeDate: o.tradeDate })}
          >
            {run ? 'Run again' : 'Run now'}
          </Button>
        }
      />
    </ol>
  )
}

function StepTile({
  n,
  icon: Icon,
  title,
  done,
  failed,
  summary,
  action,
}: {
  n: number
  icon: LucideIcon
  title: string
  done: boolean
  failed?: boolean
  summary: string
  action: ReactNode
}) {
  return (
    <li className="flex items-center gap-3 rounded-lg border border-line bg-surface px-4 py-3">
      <span className="relative grid size-9 shrink-0 place-items-center rounded-lg bg-wash">
        <Icon className="size-4 text-ink-2" aria-hidden />
        <span className="absolute -right-1.5 -bottom-1.5 rounded-full bg-surface">
          {done ? (
            <CircleCheck className="size-4 text-good" aria-label="Done" />
          ) : failed ? (
            <CircleX className="size-4 text-critical" aria-label="Failed" />
          ) : (
            <span className="block size-4 rounded-full border-2 border-dashed border-axis" aria-label="Not done" />
          )}
        </span>
      </span>
      <div className="min-w-0 flex-1">
        <div className="text-sm font-medium">
          <span className="text-ink-2">{n}.</span> {title}
        </div>
        <div className="truncate text-xs text-ink-2">{summary}</div>
      </div>
      <div className="shrink-0">{action}</div>
    </li>
  )
}

// ---------------------------------------------------------------- cards

function OpenByCategory({ o }: { o: Overview }) {
  const navigate = useNavigate()
  const [view, setView] = useState<ChartView>('chart')
  return (
    <Card
      className="lg:col-span-3"
      title="Open breaks, by kind"
      subtitle="Click a kind to see those breaks"
      actions={<ViewToggle value={view} onChange={setView} />}
    >
      {o.openBreaks === 0 && view === 'chart' ? (
        <div className="flex items-center gap-2 py-6 text-sm text-ink-2">
          <CircleCheck className="size-4 text-good" aria-hidden /> Nothing open on this date.
        </div>
      ) : (
        <BarList
          view={view}
          valueLabel="Open breaks"
          rows={o.openBreaksByCategory
            .filter((c) => c.category !== 'ROUNDING' || c.count > 0)
            .map((c) => ({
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
  )
}

function LatestRun({ o }: { o: Overview }) {
  const run = o.latestRun!
  return (
    <Card
      className="lg:col-span-2"
      title={<>Latest <Term k="run">run</Term></>}
      actions={
        <Link to={`/runs/${run.runId}`} className="inline-flex items-center gap-1 text-xs text-accent-text hover:underline">
          Details <ArrowRight className="size-3" aria-hidden />
        </Link>
      }
    >
      <dl className="space-y-2.5 text-sm">
        <Line label="Status"><RunStatusBadge status={run.status} /></Line>
        <Line label="Run ID"><span className="font-mono text-xs" title={run.runId}>{shortId(run.runId)}</span></Line>
        <Line label="Rounding (closed automatically)">{count(run.roundingBreaks)}</Line>
        <Line label="Over tolerance">{count(run.toleranceBreaks)}</Line>
        <Line label="Critical">{count(run.criticalBreaks)}</Line>
        <Line label="Missing on one side">{count(run.missingBreaks)}</Line>
        {!!run.superseded && (
          <Line label={<>Replaced from earlier runs <InfoTip text="Running a date again replaces the open breaks of the earlier run, so nothing is counted twice." /></>}>
            {count(run.superseded)}
          </Line>
        )}
        <Line label="Took">{duration(run.durationMs)}</Line>
      </dl>
    </Card>
  )
}

function Line({ label, children }: { label: ReactNode; children: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-4">
      <dt className="flex items-center gap-1.5 text-ink-2">{label}</dt>
      <dd className="num">{children}</dd>
    </div>
  )
}

function TourInvite() {
  return (
    <div className="flex flex-wrap items-center gap-4 rounded-lg border border-dashed border-axis px-6 py-5">
      <Compass className="size-6 text-ink-2" aria-hidden />
      <div className="min-w-0 flex-1">
        <div className="font-medium">New here?</div>
        <div className="text-sm text-ink-2">
          Results appear here after a reconciliation run. The guided tour runs one step at a time and explains each result.
        </div>
      </div>
      <Link to="/tour" className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-line bg-surface px-3.5 text-sm font-medium hover:bg-wash">
        Take the tour <ArrowRight className="size-4" aria-hidden />
      </Link>
    </div>
  )
}
