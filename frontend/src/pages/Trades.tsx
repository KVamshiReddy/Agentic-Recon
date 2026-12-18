import { Fragment, useState } from 'react'
import { useSearchParams } from 'react-router'
import clsx from 'clsx'
import { Ban, Minus, Plus, Shuffle } from 'lucide-react'
import { useCancelTrade, usePrecision, useSimulateTrades, useTrades } from '../api/hooks'
import type { Trade } from '../api/client'
import { Chip } from '../components/badges'
import { Button, Card, Empty, ErrorBox, Field, Input, PageHeader, Pager, Spinner, Table, Td, Th } from '../components/ui'
import { HowToRead, Term } from '../components/help'
import { LedgerFigure } from '../components/figures'
import { longDate } from '../lib/calendar'
import { dateTime, count } from '../lib/format'
import { group } from '../lib/decimal'
import { placesDp, placesText } from '../lib/precision'
import { useSession } from '../state/session'
import { useAuth } from '../state/auth'

export function TradesPage() {
  const precision = usePrecision()
  const { tradeDate } = useSession()
  const [params, setParams] = useSearchParams()
  const symbol = params.get('symbol') ?? ''
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0)
  const trades = useTrades(tradeDate, symbol.trim().toUpperCase(), page, 50)
  const simulate = useSimulateTrades()
  const { isOperator } = useAuth()
  const [cancelling, setCancelling] = useState<string | null>(null)
  const [n, setN] = useState(100)
  const nValid = Number.isInteger(n) && n >= 1 && n <= 10000

  const set = (k: string, v: string) => {
    const next = new URLSearchParams(params)
    if (v) next.set(k, v)
    else next.delete(k)
    if (k !== 'page') next.delete('page')
    setParams(next, { replace: true })
  }

  return (
    <>
      <PageHeader
        title="Trades"
        subtitle={tradeDate && `Every trade in our ledger for ${longDate(tradeDate)}.`}
      />
      <HowToRead id="trades">
        <p>
          Each row is one fill: a customer bought or sold a dollar amount of a stock, which works out to a fraction of a
          share. Our <Term k="ledger">ledger</Term> keeps that share count to {placesText(precision.ledger)}. Buys add to the day’s
          position and sells take away from it, so a day with more sold than bought has a negative position. The same fill
          sent twice is only recorded once.
        </p>
        <p>
          A fill booked by mistake can be <strong>cancelled</strong>, with a reason. It stays listed, struck through, so the
          record is never lost, but it no longer counts. To correct a fill, cancel it and record the right one. If the date
          was already reconciled, run it again to see the change.
        </p>
      </HowToRead>
      <div className="space-y-6">
        <Card
          title={<span className="flex items-center gap-2"><Shuffle className="size-4 text-ink-2" aria-hidden /> Simulate fills</span>}
          subtitle="Random fractional buys and sells (about one in five is a sell) across ten symbols. In production these would arrive from the order system."
        >
          <div className="flex flex-wrap items-end gap-3">
            <div className="w-40">
              <Field label="How many">
                <Input
                  type="number"
                  min={1}
                  max={10000}
                  value={Number.isNaN(n) ? '' : n}
                  onChange={(e) => setN(e.target.valueAsNumber)}
                  aria-invalid={!nValid}
                />
              </Field>
            </div>
            <Button
              variant="primary"
              busy={simulate.isPending}
              disabled={!tradeDate || !nValid}
              onClick={() => tradeDate && simulate.mutate({ tradeDate, count: n })}
            >
              Simulate
            </Button>
          </div>
        </Card>

        <Card
          bodyClassName="p-0"
          title="Ledger fills"
          subtitle={trades.data ? `${count(trades.data.page.totalElements)} fills` : undefined}
          actions={
            <Input
              className="h-8 w-36"
              placeholder="Filter symbol"
              aria-label="Filter by symbol"
              value={symbol}
              spellCheck={false}
              onChange={(e) => set('symbol', e.target.value.toUpperCase())}
            />
          }
        >
          {trades.isPending && <Spinner />}
          {trades.error && (
            <div className="p-4">
              <ErrorBox error={trades.error} />
            </div>
          )}
          {trades.data && trades.data.content.length === 0 && (
            <Empty title={symbol ? `No ${symbol} fills on this date` : 'No fills on this date'}>
              {symbol ? null : 'Simulate some above to get started.'}
            </Empty>
          )}
          {trades.data && trades.data.content.length > 0 && (
            <>
              <Table>
                <thead>
                  <tr>
                    <Th>Fill</Th>
                    <Th>Symbol</Th>
                    <Th>Side</Th>
                    <Th align="right">Shares ({placesDp(precision.ledger)})</Th>
                    <Th align="right">Price</Th>
                    <Th align="right">Notional</Th>
                    <Th>Account</Th>
                    <Th>Recorded</Th>
                    {isOperator && <Th><span className="sr-only">Actions</span></Th>}
                  </tr>
                </thead>
                <tbody>
                  {trades.data.content.map((t) => (
                    <Fragment key={t.fillId}>
                      <tr className={clsx('hover:bg-wash', t.cancelled && 'text-ink-2')}>
                        <Td className="font-mono text-xs text-ink-2">{t.fillId}</Td>
                        <Td className="font-medium">{t.symbol}</Td>
                        <Td><SideChip trade={t} /></Td>
                        <Td align="right" className={clsx(t.cancelled && 'line-through')}>
                          <LedgerFigure value={t.shares} />
                        </Td>
                        <Td align="right" numeric className={clsx(t.cancelled && 'line-through')}>{group(t.price)}</Td>
                        <Td align="right" numeric className={clsx(t.cancelled && 'line-through')}>{group(t.notional)}</Td>
                        <Td className="font-mono text-xs text-ink-2">{t.userId}</Td>
                        <Td className="num text-ink-2">{dateTime(t.createdAt)}</Td>
                        {isOperator && (
                          <Td align="right">
                            {!t.cancelled && cancelling !== t.fillId && (
                              <Button size="sm" variant="ghost" onClick={() => setCancelling(t.fillId)}>
                                Cancel fill
                              </Button>
                            )}
                          </Td>
                        )}
                      </tr>
                      {t.cancelled && (
                        <tr>
                          <td colSpan={isOperator ? 9 : 8} className="border-b border-line px-4 pb-2.5 text-xs text-ink-2">
                            Cancelled by {t.cancelledBy} {t.cancelledAt && `on ${dateTime(t.cancelledAt)}`}: {t.cancelReason}
                          </td>
                        </tr>
                      )}
                      {cancelling === t.fillId && (
                        <tr>
                          <td colSpan={9} className="border-b border-line bg-wash px-4 py-3">
                            <CancelForm trade={t} onDone={() => setCancelling(null)} />
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  ))}
                </tbody>
              </Table>
              <Pager page={trades.data.page} onPage={(p) => set('page', p ? String(p) : '')} />
            </>
          )}
        </Card>
      </div>
    </>
  )
}

function SideChip({ trade }: { trade: Trade }) {
  if (trade.cancelled) return <Chip tone="neutral" icon={Ban} label={trade.side === 'SELL' ? 'Sell, cancelled' : 'Buy, cancelled'} />
  if (trade.side === 'SELL') return <Chip tone="warning" icon={Minus} label="Sell" />
  return <Chip tone="info" icon={Plus} label="Buy" />
}

/** Asks why, then cancels the fill. The reason goes into the audit trail. */
function CancelForm({ trade, onDone }: { trade: Trade; onDone: () => void }) {
  const cancel = useCancelTrade()
  const [reason, setReason] = useState('')
  const missing = reason.trim().length === 0
  return (
    <div className="flex flex-wrap items-end gap-3">
      <div className="min-w-72 flex-1">
        <Field label={`Why cancel ${trade.fillId}?`} hint="Required. Recorded in the audit trail with your name.">
          <Input
            autoFocus
            value={reason}
            maxLength={1000}
            placeholder="For example: booked twice by the order router"
            onChange={(e) => setReason(e.target.value)}
          />
        </Field>
      </div>
      <Button
        variant="danger"
        busy={cancel.isPending}
        disabled={missing}
        onClick={() =>
          cancel.mutate({ fillId: trade.fillId, tradeDate: trade.tradeDate, reason: reason.trim() }, { onSuccess: onDone })
        }
      >
        Cancel fill
      </Button>
      <Button variant="ghost" onClick={onDone}>
        Keep it
      </Button>
    </div>
  )
}
