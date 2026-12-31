import { type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router'
import { ArrowRight, CircleCheck, CircleX, Compass, FileUp, Play } from 'lucide-react'
import type { Break, Overview } from '../api/client'
import { useAudit, useBreaks, useOverview, useRunReconciliation } from '../api/hooks'
import { StatusArt, type StatusMood } from '../components/art'
import { CategoryBadge } from '../components/badges'
import { DifferenceFigure } from '../components/figures'
import { InfoTip, Term } from '../components/help'
import { Button, ErrorBox, Spinner, Stat, clsx } from '../components/ui'
import { longDate } from '../lib/calendar'
import { count } from '../lib/format'
import { latestFinding } from '../lib/triageNote'
import { useSession } from '../state/session'

export function DashboardPage() {
  const { tradeDate } = useSession()
  const overview = useOverview(tradeDate)
  return (
    <>
      {overview.isPending && <Spinner />}
      {overview.error && <ErrorBox error={overview.error} onRetry={() => void overview.refetch()} />}
      {overview.data && <DashboardBody key={overview.data.tradeDate} o={overview.data} />}
    </>
  )
}

function DashboardBody({ o }: { o: Overview }) {
  const run = o.latestRun
  const reconciled = run?.status === 'COMPLETED'
  return (
    <div className="stagger space-y-5 sm:space-y-6">
      <Headline o={o} />
      <Steps o={o} />
      {reconciled && run && (
        <div className="grid grid-cols-3 gap-3 sm:gap-6">
          <Stat
            tone={o.openBreaks > 0 ? 'person' : undefined}
            label={o.openBreaks === 1 ? 'needs a person' : 'need a person'}
            value={count(o.openBreaks)}
            note={o.openBreaksAllDates !== o.openBreaks ? `${count(o.openBreaksAllDates)} across all dates` : undefined}
          />
          <Stat
            tone="good"
            label={
              <>
                closed automatically{' '}
                <span className="hidden sm:inline">
                  <InfoTip text="Differences that are only rounding. The app closes these itself and records why." />
                </span>
              </>
            }
            value={count(run.autoResolved)}
          />
          <Stat label="symbols compared" value={count(run.symbolsCompared)} />
        </div>
      )}
      {o.openBreaks > 0 && <OpenBreaks o={o} />}
    </div>
  )
}

// ------------------------------------------------------------ headline

/** The one thing to know, and the one thing to do next. */
function Headline({ o }: { o: Overview }) {
  const navigate = useNavigate()
  const reconcile = useRunReconciliation()
  const run = o.latestRun
  const runNow = () => reconcile.mutate({ tradeDate: o.tradeDate })

  let mood: StatusMood = 'waiting'
  let title: string
  let detail: ReactNode
  let action: ReactNode = null

  if (o.trades.fills === 0) {
    title = 'No trades recorded for this date yet.'
    detail = 'New here? The guided tour fills in this date with example trades and walks you through the rest.'
    action = (
      <Button variant="primary" icon={<Compass className="size-4" aria-hidden />} onClick={() => navigate('/tour')}>
        Start the guided tour
      </Button>
    )
  } else if (!o.settlement.loaded) {
    title = 'Waiting for the clearing house’s file.'
    detail = <>These trades settle on {longDate(o.settlementDate)} (<Term k="t1">T+1</Term>). Load the file to compare.</>
    action = (
      <Button variant="primary" icon={<FileUp className="size-4" aria-hidden />} onClick={() => navigate('/settlement')}>
        Load the file
      </Button>
    )
  } else if (!run || run.status === 'RUNNING') {
    title = 'Ready to reconcile.'
    detail = 'Trades and settlement are both in.'
    action = (
      <Button variant="primary" busy={reconcile.isPending} icon={<Play className="size-4" aria-hidden />} onClick={runNow}>
        Run reconciliation
      </Button>
    )
  } else if (run.status === 'FAILED') {
    mood = 'attention'
    title = 'The last reconciliation failed.'
    detail = run.failureReason ?? 'No changes were made. You can run it again.'
    action = (
      <Button variant="primary" busy={reconcile.isPending} onClick={runNow}>
        Run again
      </Button>
    )
  } else if (o.changedSinceRun) {
    mood = 'attention'
    title = 'The figures changed since the last run.'
    detail = 'Trades or settlement were added, replaced or cancelled after it, so the results below may be out of date.'
    action = (
      <Button variant="primary" busy={reconcile.isPending} icon={<Play className="size-4" aria-hidden />} onClick={runNow}>
        Run again
      </Button>
    )
  } else if (o.openBreaks > 0) {
    mood = 'attention'
    title = `${count(o.openBreaks)} ${o.openBreaks === 1 ? 'break needs' : 'breaks need'} your attention.`
    action = (
      <Button variant="primary" onClick={() => navigate('/breaks')}>
        Review breaks <ArrowRight className="size-4" aria-hidden />
      </Button>
    )
  } else {
    mood = 'clear'
    title = 'All clear.'
    detail = `Every difference for ${longDate(o.tradeDate)} is resolved. Nothing needs a person.`
  }

  return (
    <section
      aria-live="polite"
      className="flex flex-wrap items-center justify-between gap-x-8 gap-y-4 rounded-lg border border-line bg-surface p-5 sm:p-8"
    >
      <div className="min-w-0 flex-1 basis-64">
        <h1 className="display text-[26px] leading-tight font-semibold text-balance sm:text-[32px]">{title}</h1>
        {detail && <p className="mt-2 max-w-xl text-sm text-ink-2 sm:text-base">{detail}</p>}
        {action && <div className="mt-5">{action}</div>}
      </div>
      <StatusArt key={`${mood} ${run?.runId}`} mood={mood} floating={o.openBreaks} className="h-24 shrink-0 sm:h-32" />
    </section>
  )
}

// --------------------------------------------------------------- steps

/** The day's three steps on one line. Each leads to its page. */
function Steps({ o }: { o: Overview }) {
  const run = o.latestRun
  const done = run?.status === 'COMPLETED' && !o.changedSinceRun

  let lastTitle = 'Not reconciled yet'
  if (done) lastTitle = 'Reconciled'
  else if (o.changedSinceRun) lastTitle = 'Needs another run'
  else if (run?.status === 'FAILED') lastTitle = 'Reconciliation failed'
  return (
    <ol className="stagger grid rounded-lg border border-line bg-surface max-sm:divide-y max-sm:divide-line sm:grid-cols-3" aria-label="The day’s three steps">
      <Step
        to="/trades"
        done={o.trades.fills > 0}
        title={o.trades.fills > 0 ? 'Trades recorded' : 'No trades yet'}
        note={o.trades.fills > 0 ? `${count(o.trades.fills)} in ${count(o.trades.symbols)} symbols` : undefined}
      />
      <Step
        to="/settlement"
        done={o.settlement.loaded}
        title={o.settlement.loaded ? 'Settlement file loaded' : 'No settlement file yet'}
        note={o.settlement.loaded ? `${count(o.settlement.records)} symbols` : undefined}
      />
      <Step
        to={run ? `/runs/${run.runId}` : '/runs'}
        done={done}
        failed={run?.status === 'FAILED'}
        title={lastTitle}
        note={done ? `${count(run.breaksDetected)} differences found` : undefined}
      />
    </ol>
  )
}

function Step({ to, done, failed, title, note }: { to: string; done: boolean; failed?: boolean; title: string; note?: string }) {
  return (
    <li>
      <Link to={to} className="flex items-center gap-3 px-5 py-3.5 text-sm transition-colors hover:bg-wash sm:px-6">
        {done ? (
          <CircleCheck className="size-[18px] shrink-0 text-good" aria-label="Done" />
        ) : failed ? (
          <CircleX className="size-[18px] shrink-0 text-critical" aria-label="Failed" />
        ) : (
          <span className="size-[18px] shrink-0 rounded-full border-2 border-dashed border-axis" role="img" aria-label="Not done" />
        )}
        <span className={clsx('font-semibold', !done && !failed && 'text-ink-2')}>{title}</span>
        {note && <span className="ml-auto text-xs text-ink-2 sm:ml-0">{note}</span>}
      </Link>
    </li>
  )
}

// --------------------------------------------------------- open breaks

const SHOWN = 5

function OpenBreaks({ o }: { o: Overview }) {
  const breaks = useBreaks({ open: true, tradeDate: o.tradeDate, page: 0, size: SHOWN, sort: 'difference,desc' })
  if (!breaks.data || breaks.data.content.length === 0) return null
  return (
    <section>
      <div className="mb-3 flex items-baseline justify-between gap-4">
        <h2 className="text-lg font-semibold">Open breaks</h2>
        {o.openBreaks > SHOWN && (
          <Link to="/breaks" className="text-sm font-medium text-accent-text underline-offset-4 hover:underline">
            See all {count(o.openBreaks)}
          </Link>
        )}
      </div>
      <ul className="stagger divide-y divide-line overflow-hidden rounded-lg border border-line bg-surface">
        {breaks.data.content.map((b) => (
          <OpenBreak key={b.breakId} brk={b} />
        ))}
      </ul>
    </section>
  )
}

/** One open break, with the AI's likely cause if it has looked at it. */
function OpenBreak({ brk }: { brk: Break }) {
  const audit = useAudit(brk.breakId)
  const finding = latestFinding(audit.data ?? [])
  return (
    <li>
      <Link
        to={`/breaks?break=${encodeURIComponent(brk.breakId)}`}
        className="group/row grid grid-cols-[1fr_auto] items-center gap-x-4 gap-y-1 px-4 py-4 transition-colors hover:bg-wash sm:grid-cols-[5rem_11rem_9rem_1fr_auto] sm:px-6"
      >
        <span className="flex flex-wrap items-center gap-2 sm:contents">
          <span className="num font-semibold">{brk.symbol}</span>
          <span><CategoryBadge category={brk.category} /></span>
        </span>
        <span className="text-right text-sm">
          <DifferenceFigure value={brk.difference} className="font-semibold" />
        </span>
        <span className="line-clamp-2 text-sm text-ink-2 max-sm:col-span-2 sm:pl-4">{finding ? finding.cause : ''}</span>
        <ArrowRight className="hidden size-4 text-ink-2 transition-transform group-hover/row:translate-x-1 sm:block" aria-hidden />
      </Link>
    </li>
  )
}
