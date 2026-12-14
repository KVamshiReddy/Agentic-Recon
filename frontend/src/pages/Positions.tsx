import { useMemo, useState } from 'react'
import { Link } from 'react-router'
import { CircleCheck, FileX } from 'lucide-react'
import { usePositions, usePrecision } from '../api/hooks'
import { CategoryBadge, Chip } from '../components/badges'
import { DifferenceFigure, DroppedDigitsKey, LedgerFigure, SettledFigure } from '../components/figures'
import { Card, Checkbox, Empty, ErrorBox, PageHeader, Spinner, Stat, Table, Td, Th } from '../components/ui'
import { HowToRead, Term } from '../components/help'
import { longDate } from '../lib/calendar'
import { count } from '../lib/format'
import { placesDp, placesShort, placesText } from '../lib/precision'
import { useSession } from '../state/session'

export function PositionsPage() {
  const precision = usePrecision()
  const { tradeDate } = useSession()
  const positions = usePositions(tradeDate)
  const [onlyDifferences, setOnlyDifferences] = useState(false)

  const rows = useMemo(() => {
    const all = positions.data ?? []
    return onlyDifferences ? all.filter((p) => p.category !== null && p.category !== 'ROUNDING') : all
  }, [positions.data, onlyDifferences])

  const total = positions.data?.length ?? 0
  const matched = positions.data?.filter((p) => p.category === null).length ?? 0
  const rounding = positions.data?.filter((p) => p.category === 'ROUNDING').length ?? 0
  const noSettlement = total > 0 && positions.data?.every((p) => p.settlementPosition === null)
  const ledgerOnly = positions.data?.filter((p) => p.settlementPosition === null).length ?? 0
  const settlementOnly = positions.data?.filter((p) => p.internalPosition === null).length ?? 0

  return (
    <>
      <PageHeader
        title="Positions"
        subtitle={
          tradeDate &&
          `How many shares of each stock we hold for ${longDate(tradeDate)}, by our books and by the clearing house.`
        }
      />
      <HowToRead id="positions">
        <p>
          Each row is one stock. <strong>Ledger</strong> is the total from our own <Term k="ledger">ledger</Term>, to{' '}
          {placesText(precision.ledger)}. <strong>Settled</strong> is the total in the clearing house’s{' '}
          <Term k="settlement">settlement</Term> file, to {placesText(precision.settlement)}. The <span className="rounded-sm bg-dropped px-1 font-mono">highlighted digits</span> are the part
          settlement drops.
        </p>
        <p>
          <strong>Result</strong> says what a reconciliation would make of the difference. <em>Rounding</em> is expected and
          harmless; anything else is a real <Term k="break">break</Term>. Click a result to see the break.
        </p>
      </HowToRead>
      {positions.isPending && <Spinner />}
      {positions.error && <ErrorBox error={positions.error} onRetry={() => void positions.refetch()} />}
      {positions.data && (
        <div className="space-y-6">
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <Stat label="Symbols" value={count(total)} />
            <Stat label="Match exactly" value={count(matched)} note={`Ledger already at ${placesDp(precision.settlement)}`} />
            <Stat label="Rounding only" value={count(rounding)} note="Expected; auto-resolved by a run" />
            <Stat label="Need a look" value={count(total - matched - rounding)} note={`${ledgerOnly} ledger only · ${settlementOnly} settlement only`} />
          </div>
          {noSettlement && (
            <div className="flex items-center gap-2 rounded-lg border border-line bg-surface px-4 py-3 text-sm">
              <FileX className="size-4 shrink-0 text-serious" aria-hidden />
              <span>
                No settlement is loaded for this date yet, so every position shows as missing settlement.{' '}
                <Link to="/settlement" className="text-accent-text hover:underline">Load settlement</Link>
              </span>
            </div>
          )}
          <Card
            title="Ledger against settlement"
            subtitle={<DroppedDigitsKey />}
            actions={<Checkbox checked={onlyDifferences} onChange={setOnlyDifferences} label="Hide matched and rounding" />}
            bodyClassName="p-0"
          >
            {total === 0 ? (
              <Empty title="No positions on this date">
                Record or <Link className="text-accent-text hover:underline" to="/trades">simulate trades</Link> and{' '}
                <Link className="text-accent-text hover:underline" to="/settlement">load settlement</Link> to compare them.
              </Empty>
            ) : rows.length === 0 ? (
              <Empty title="Nothing beyond rounding" icon={<CircleCheck className="size-6 text-good" />}>
                Every difference on this date is within the rounding threshold.
              </Empty>
            ) : (
              <Table>
                <thead>
                  <tr>
                    <Th>Symbol</Th>
                    <Th align="right">Our ledger ({placesShort(precision.ledger)})</Th>
                    <Th align="right">Clearing house ({placesShort(precision.settlement)})</Th>
                    <Th align="right">Difference</Th>
                    <Th>Result</Th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((p) => (
                    <tr key={p.symbol} className="hover:bg-wash">
                      <Td className="font-medium">{p.symbol}</Td>
                      <Td align="right"><LedgerFigure value={p.internalPosition} /></Td>
                      <Td align="right"><SettledFigure value={p.settlementPosition} /></Td>
                      <Td align="right"><DifferenceFigure value={p.difference} /></Td>
                      <Td>
                        {p.category === null ? (
                          <Chip tone="good" icon={CircleCheck} label="Matched" />
                        ) : (
                          <Link
                            to={`/breaks?symbol=${encodeURIComponent(p.symbol)}&status=all`}
                            title="See the breaks for this symbol"
                            className="rounded-full hover:ring-1 hover:ring-axis"
                          >
                            <CategoryBadge category={p.category} />
                          </Link>
                        )}
                      </Td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
          </Card>
        </div>
      )}
    </>
  )
}
