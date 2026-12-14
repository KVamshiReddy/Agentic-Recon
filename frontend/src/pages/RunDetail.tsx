import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { ArrowLeft, CircleX, Sparkles } from 'lucide-react'
import { useAutoResolve, useBreaks, useRun } from '../api/hooks'
import { RunStatusBadge } from '../components/badges'
import { BreakPanel } from '../components/BreakPanel'
import { BreaksTable, type BreakSort } from '../components/BreaksTable'
import { Button, Card, Empty, ErrorBox, PageHeader, Spinner, Stat } from '../components/ui'
import { longDate } from '../lib/calendar'
import { count, dateTime, duration, shortId } from '../lib/format'
import { placesText } from '../lib/precision'
import type { Run } from '../api/client'

export function RunDetailPage() {
  const { runId } = useParams()
  const run = useRun(runId)
  const autoResolve = useAutoResolve()
  const [page, setPage] = useState(0)
  const [sort, setSort] = useState<BreakSort>('difference,desc')
  const [selected, setSelected] = useState<string | null>(null)
  const breaks = useBreaks({ runId, page, size: 25, sort })

  return (
    <>
      <Link to="/runs" className="mb-3 inline-flex items-center gap-1 text-xs text-ink-2 hover:text-ink">
        <ArrowLeft className="size-3.5" aria-hidden /> All runs
      </Link>
      {run.isPending && <Spinner />}
      {run.error && <ErrorBox error={run.error} />}
      {run.data && (
        <>
          <PageHeader
            title={`Run ${shortId(run.data.runId)}`}
            subtitle={
              <span className="flex flex-wrap items-center gap-2">
                <RunStatusBadge status={run.data.status} />
                Trade date {longDate(run.data.tradeDate)} · settlement {longDate(run.data.settlementDate)} · started{' '}
                {dateTime(run.data.startedAt)} · took {duration(run.data.durationMs)}
              </span>
            }
            actions={
              run.data.status === 'COMPLETED' && (
                <Button
                  busy={autoResolve.isPending}
                  icon={<Sparkles className="size-4" aria-hidden />}
                  onClick={() => autoResolve.mutate({ runId: run.data.runId })}
                  title="Resolves any rounding breaks from this run that are still open"
                >
                  Close remaining rounding breaks
                </Button>
              )
            }
          />
          {run.data.failureReason && (
            <div role="alert" className="mb-6 flex items-start gap-2 rounded-lg border border-line bg-surface p-4 text-sm">
              <CircleX className="mt-0.5 size-4 shrink-0 text-critical" aria-hidden />
              <div>
                <div className="font-medium">This run failed and changed nothing</div>
                <div className="mt-0.5 text-ink-2">{run.data.failureReason}</div>
              </div>
            </div>
          )}
          <div className="mb-6 grid gap-4 sm:grid-cols-3 lg:grid-cols-6">
            <Stat label="Symbols compared" value={count(run.data.symbolsCompared)} />
            <Stat label="Rounding" value={count(run.data.roundingBreaks)} />
            <Stat label="Over tolerance" value={count(run.data.toleranceBreaks)} />
            <Stat label="Critical" value={count(run.data.criticalBreaks)} />
            <Stat label="Missing" value={count(run.data.missingBreaks)} />
            <Stat label="Closed automatically" value={count(run.data.autoResolved)} note={run.data.superseded ? `${count(run.data.superseded)} earlier breaks replaced` : undefined} />
          </div>
          <RunSettings run={run.data} />
          <Card title="Breaks from this run" subtitle="Click a break to see its numbers and history" bodyClassName="p-0">
            {breaks.isPending && <Spinner />}
            {breaks.error && (
              <div className="p-4">
                <ErrorBox error={breaks.error} />
              </div>
            )}
            {breaks.data && breaks.data.content.length === 0 && (
              <Empty title="No breaks">Every symbol matched exactly in this run.</Empty>
            )}
            {breaks.data && breaks.data.content.length > 0 && (
              <BreaksTable
                data={breaks.data}
                sort={sort}
                onSort={(s) => {
                  setSort(s)
                  setPage(0)
                }}
                onPage={setPage}
                onSelect={setSelected}
                selectedId={selected}
                showTradeDate={false}
              />
            )}
          </Card>
          <BreakPanel breakId={selected} onClose={() => setSelected(null)} />
        </>
      )}
    </>
  )
}

/** The profile settings this run used. Runs from before profiles existed have none. */
function RunSettings({ run }: { run: Run }) {
  if (run.ledgerScale === null || run.settlementScale === null) {
    return (
      <p className="mb-6 text-xs text-ink-2">
        Settings used: not recorded (this run is older than configurable precision; it used 8 decimal places against 2).
      </p>
    )
  }
  return (
    <p className="mb-6 text-xs text-ink-2">
      Settings used: ledger {placesText(run.ledgerScale)}, settlement {placesText(run.settlementScale)}, rounding up to{' '}
      <span className="num font-mono">{run.roundingThreshold}</span>, critical above{' '}
      <span className="num font-mono">{run.criticalThreshold}</span>
      {run.profileCode && <> (profile {run.profileCode})</>}.
    </p>
  )
}
