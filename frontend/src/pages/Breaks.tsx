import { useSearchParams } from 'react-router'
import { CircleCheck, X } from 'lucide-react'
import type { BreakCategory, BreakStatus } from '../api/client'
import { useBreaks } from '../api/hooks'
import { BreakPanel } from '../components/BreakPanel'
import { BreaksTable, type BreakSort } from '../components/BreaksTable'
import { Button, Card, Empty, ErrorBox, Field, Input, PageHeader, Select, Spinner } from '../components/ui'
import { CATEGORIES, CATEGORY_LABEL, STATUSES, STATUS_LABEL } from '../lib/breaks'
import { longDate } from '../lib/calendar'
import { count } from '../lib/format'
import { useSession } from '../state/session'

const SORTS: BreakSort[] = ['id,desc', 'id,asc', 'symbol,asc', 'symbol,desc', 'difference,desc', 'difference,asc']

/**
 * The operator's workspace. Filters, page, sort and the open break all live
 * in the URL, so any view can be bookmarked or shared.
 */
export function BreaksPage() {
  const { tradeDate } = useSession()
  const [params, setParams] = useSearchParams()

  const statusParam = params.get('status') ?? 'open'
  const category = (params.get('category') as BreakCategory | null) ?? undefined
  const symbol = params.get('symbol') ?? ''
  const allDates = params.get('dates') === 'all'
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0)
  const sortParam = params.get('sort') as BreakSort | null
  const sort: BreakSort = sortParam && SORTS.includes(sortParam) ? sortParam : 'id,desc'
  const selected = params.get('break')

  const update = (changes: Record<string, string | null>, resetPage = true) => {
    const next = new URLSearchParams(params)
    for (const [k, v] of Object.entries(changes)) {
      if (v === null || v === '') next.delete(k)
      else next.set(k, v)
    }
    if (resetPage && !('page' in changes)) next.delete('page')
    setParams(next, { replace: true })
  }

  const breaks = useBreaks({
    open: statusParam === 'open',
    statuses: statusParam !== 'open' && statusParam !== 'all' ? [statusParam as BreakStatus] : undefined,
    category,
    symbol: symbol.trim().toUpperCase(),
    tradeDate: allDates ? undefined : tradeDate,
    page,
    size: 25,
    sort,
  })

  const filtered = statusParam !== 'open' || !!category || !!symbol || allDates
  const total = breaks.data?.page.totalElements

  return (
    <>
      <PageHeader
        title="Breaks"
        subtitle={
          allDates
            ? 'Breaks across every trade date.'
            : tradeDate && `Breaks for trades on ${longDate(tradeDate)}. Open one to review, escalate or close it.`
        }
      />

      <Card bodyClassName="p-0">
        <div className="grid gap-3 border-b border-line p-4 sm:grid-cols-2 lg:grid-cols-[repeat(4,minmax(0,1fr))_auto]">
          <Field label="Status">
            <Select value={statusParam} onChange={(e) => update({ status: e.target.value === 'open' ? null : e.target.value })}>
              <option value="open">Open (needs action)</option>
              <option value="all">All statuses</option>
              {STATUSES.map((s) => (
                <option key={s} value={s}>
                  {STATUS_LABEL[s]}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Category">
            <Select value={category ?? ''} onChange={(e) => update({ category: e.target.value || null })}>
              <option value="">All categories</option>
              {CATEGORIES.map((c) => (
                <option key={c} value={c}>
                  {CATEGORY_LABEL[c]}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Symbol">
            <Input
              value={symbol}
              placeholder="e.g. AAPL"
              onChange={(e) => update({ symbol: e.target.value.toUpperCase() })}
              spellCheck={false}
            />
          </Field>
          <Field label="Trade date">
            <Select value={allDates ? 'all' : 'selected'} onChange={(e) => update({ dates: e.target.value === 'all' ? 'all' : null })}>
              <option value="selected">{tradeDate ? longDate(tradeDate) : 'Selected date'}</option>
              <option value="all">All dates</option>
            </Select>
          </Field>
          <div className="flex items-end">
            {filtered && (
              <Button
                variant="ghost"
                icon={<X className="size-4" aria-hidden />}
                onClick={() => setParams(selected ? { break: selected } : {}, { replace: true })}
              >
                Clear
              </Button>
            )}
          </div>
        </div>

        <div className="flex items-center justify-between px-4 py-2.5 text-xs text-ink-2" aria-live="polite">
          <span>{total === undefined ? ' ' : `${count(total)} ${total === 1 ? 'break' : 'breaks'}`}</span>
          <span>{statusParam === 'open' ? 'Open = detected, under review or escalated' : ''}</span>
        </div>

        {breaks.isPending && <Spinner />}
        {breaks.error && (
          <div className="p-4">
            <ErrorBox error={breaks.error} onRetry={() => void breaks.refetch()} />
          </div>
        )}
        {breaks.data && breaks.data.content.length === 0 && (
          statusParam === 'open' && !category && !symbol ? (
            <Empty title="No open breaks" icon={<CircleCheck className="size-6 text-good" />}>
              Nothing needs an operator{allDates ? '' : ' on this date'}. Rounding breaks are auto-resolved when a run completes.
            </Empty>
          ) : (
            <Empty title="No breaks match these filters" />
          )
        )}
        {breaks.data && breaks.data.content.length > 0 && (
          <BreaksTable
            data={breaks.data}
            sort={sort}
            onSort={(s) => update({ sort: s === 'id,desc' ? null : s })}
            onPage={(p) => update({ page: p ? String(p) : null }, false)}
            onSelect={(id) => update({ break: id }, false)}
            selectedId={selected}
            showTradeDate={allDates}
          />
        )}
      </Card>

      <BreakPanel breakId={selected} onClose={() => update({ break: null }, false)} />
    </>
  )
}
