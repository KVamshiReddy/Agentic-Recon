import { useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { Play } from 'lucide-react'
import { useRunReconciliation, useRuns } from '../api/hooks'
import { RunStatusBadge } from '../components/badges'
import { StackedColumns, ViewToggle, type ChartView } from '../components/charts'
import { Button, Card, Empty, ErrorBox, PageHeader, Pager, Spinner, Table, Td, Th } from '../components/ui'
import { HowToRead, Term } from '../components/help'
import { longDate, shortDate } from '../lib/calendar'
import { count, dateTime, duration, shortId, time } from '../lib/format'
import { useSession } from '../state/session'

export function RunsPage() {
  const { tradeDate } = useSession()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0)
  const runs = useRuns(page, 20)
  const recent = useRuns(0, 30)
  const reconcile = useRunReconciliation()
  const [view, setView] = useState<ChartView>('chart')

  const chartRuns = (recent.data?.content ?? []).filter((r) => r.status === 'COMPLETED').slice().reverse()

  return (
    <>
      <PageHeader
        title="Runs"
        subtitle="Every time the ledger was compared with a settlement file, newest first."
        actions={
          tradeDate && (
            <Button
              variant="primary"
              busy={reconcile.isPending}
              icon={<Play className="size-4" aria-hidden />}
              onClick={() =>
                reconcile.mutate({ tradeDate }, { onSuccess: (r) => navigate(`/runs/${r.runId}`) })
              }
            >
              Run for {longDate(tradeDate)}
            </Button>
          )
        }
      />

      <HowToRead id="runs">
        <p>
          A <Term k="run">run</Term> compares our ledger with the settlement file for one trade date. The chart shows,
          for each run, how many differences were <span className="font-medium">closed automatically</span> (rounding) and
          how many were <span className="font-medium">left for a person</span>.
        </p>
        <p className="text-ink-2">
          You can run the same date again, for example after a corrected file arrives. The new run replaces the old one’s
          open breaks, so nothing is counted twice. Click a run for its breaks.
        </p>
      </HowToRead>
      <div className="space-y-6">
        {chartRuns.length > 0 && (
          <Card
            title="Breaks per run"
            subtitle={`Last ${chartRuns.length} completed runs, oldest to newest · click a column to open the run`}
            actions={<ViewToggle value={view} onChange={setView} />}
          >
            <StackedColumns
              view={view}
              seriesA="Closed automatically"
              seriesB="Left for an operator"
              columns={chartRuns.map((r) => ({
                key: r.runId,
                label: `${shortDate(r.tradeDate)} ${time(r.startedAt).slice(0, 5)}`,
                a: r.autoResolved ?? 0,
                b: Math.max(0, (r.breaksDetected ?? 0) - (r.autoResolved ?? 0)),
                detail: <div className="mb-1 font-mono text-[11px] text-ink-2">{shortId(r.runId)}</div>,
                onClick: () => navigate(`/runs/${r.runId}`),
              }))}
            />
          </Card>
        )}

        <Card bodyClassName="p-0">
          {runs.isPending && <Spinner />}
          {runs.error && (
            <div className="p-4">
              <ErrorBox error={runs.error} onRetry={() => void runs.refetch()} />
            </div>
          )}
          {runs.data && runs.data.content.length === 0 && (
            <Empty title="No runs yet">Load settlement for a trade date, then run a reconciliation.</Empty>
          )}
          {runs.data && runs.data.content.length > 0 && (
            <>
              <Table>
                <thead>
                  <tr>
                    <Th>Run</Th>
                    <Th>Trade date</Th>
                    <Th>Status</Th>
                    <Th align="right">Symbols</Th>
                    <Th align="right">Differences</Th>
                    <Th align="right">Rounding</Th>
                    <Th align="right">Over tolerance</Th>
                    <Th align="right">Critical</Th>
                    <Th align="right">Missing</Th>
                    <Th align="right">Closed automatically</Th>
                    <Th align="right">Took</Th>
                    <Th>Started</Th>
                  </tr>
                </thead>
                <tbody>
                  {runs.data.content.map((r) => (
                    <tr
                      key={r.runId}
                      tabIndex={0}
                      className="cursor-pointer hover:bg-wash focus-visible:bg-wash"
                      onClick={() => navigate(`/runs/${r.runId}`)}
                      onKeyDown={(e) => e.key === 'Enter' && navigate(`/runs/${r.runId}`)}
                    >
                      <Td className="font-mono text-xs"><span title={r.runId}>{shortId(r.runId)}</span></Td>
                      <Td>{shortDate(r.tradeDate)}</Td>
                      <Td><RunStatusBadge status={r.status} /></Td>
                      <Td align="right" numeric>{count(r.symbolsCompared)}</Td>
                      <Td align="right" numeric>{count(r.breaksDetected)}</Td>
                      <Td align="right" numeric>{count(r.roundingBreaks)}</Td>
                      <Td align="right" numeric>{count(r.toleranceBreaks)}</Td>
                      <Td align="right" numeric>{count(r.criticalBreaks)}</Td>
                      <Td align="right" numeric>{count(r.missingBreaks)}</Td>
                      <Td align="right" numeric>{count(r.autoResolved)}</Td>
                      <Td align="right" numeric>{duration(r.durationMs)}</Td>
                      <Td className="num text-ink-2">{dateTime(r.startedAt)}</Td>
                    </tr>
                  ))}
                </tbody>
              </Table>
              <Pager page={runs.data.page} onPage={(p) => setParams(p ? { page: String(p) } : {}, { replace: true })} />
            </>
          )}
        </Card>
      </div>
    </>
  )
}
