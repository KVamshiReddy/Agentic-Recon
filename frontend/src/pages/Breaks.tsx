import { useSearchParams } from 'react-router'
import { CircleCheck, Sparkles, X } from 'lucide-react'
import type { BreakCategory, BreakStatus } from '../api/client'
import { useBreaks, useSettings, useTriageDate } from '../api/hooks'
import { CategoryBadge } from '../components/badges'
import { BreakPanel } from '../components/BreakPanel'
import { BreaksTable, type BreakSort } from '../components/BreaksTable'
import { Button, Card, Empty, ErrorBox, Field, Input, PageHeader, Select, Spinner } from '../components/ui'
import { HowToRead, Term } from '../components/help'
import { Link } from 'react-router'
import { CATEGORIES, CATEGORY_ACTION, CATEGORY_LABEL, STATUSES, STATUS_LABEL, categoryRule } from '../lib/breaks'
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

  const settings = useSettings()
  const triageDate = useTriageDate()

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
        actions={
          settings.data &&
          !allDates &&
          tradeDate && (
            <Button
              icon={<Sparkles className="size-4" aria-hidden />}
              busy={triageDate.isPending}
              disabled={!settings.data.aiEnabled}
              onClick={() => triageDate.mutate({ tradeDate })}
              title={
                settings.data.aiProblem ??
                "The AI looks into this date's open tolerance, critical and missing breaks it hasn't seen yet, a few at a time, and writes a note on each"
              }
            >
              {triageDate.isPending ? 'AI is triaging…' : 'Triage this date with AI'}
            </Button>
          )
        }
        subtitle={
          allDates
            ? 'Breaks across every trade date.'
            : tradeDate && `Differences found for trades on ${longDate(tradeDate)}. Click one to see the numbers and act on it.`
        }
      />
      <HowToRead>
        <p>
          A <Term k="break">break</Term> is one symbol where our ledger and the clearing house disagree. By default this list
          shows only <Term k="open">open</Term> breaks: the ones that need a person.
        </p>
        <p>
          <strong>Difference</strong> is our ledger minus the settlement file. Positive means we think we hold more than
          was settled. <strong>Click a row</strong> to open it, then <em>Start review</em>, <em>Escalate</em> or{' '}
          <em>Close</em> it with a short note. Every action goes into the break’s <Term k="audit">audit trail</Term>.
        </p>
        <p>
          The AI suggests a likely cause for each break. When the app can work out a correction, it shows a{' '}
          <strong>Proposed fix</strong> that you can approve.
        </p>
        <dl className="grid gap-x-6 gap-y-2 border-t border-line pt-3 sm:grid-cols-[auto_1fr_auto]">
          {CATEGORIES.map((c) => (
            <div key={c} className="contents">
              <dt><CategoryBadge category={c} /></dt>
              <dd>{categoryRule(c, settings.data?.roundingThreshold ?? '0.005', settings.data?.criticalThreshold ?? '0.1')}</dd>
              <dd className="font-medium text-ink max-sm:mb-2">{CATEGORY_ACTION[c]}</dd>
            </div>
          ))}
        </dl>
      </HowToRead>

      <Card bodyClassName="p-0">
        <div className="grid grid-cols-2 gap-3 border-b border-line p-4 lg:grid-cols-[repeat(4,minmax(0,1fr))_auto]">
          <Field label="Status">
            <Select value={statusParam} onChange={(e) => update({ status: e.target.value === 'open' ? null : e.target.value })}>
              <option value="open">Open</option>
              <option value="all">All statuses</option>
              {STATUSES.map((s) => (
                <option key={s} value={s}>
                  {STATUS_LABEL[s]}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Kind">
            <Select value={category ?? ''} onChange={(e) => update({ category: e.target.value || null })}>
              <option value="">All kinds</option>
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
          <span className="hidden sm:inline">{statusParam === 'open' ? 'Open = detected, under review or escalated' : ''}</span>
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
              Nothing needs a person{allDates ? '' : ' on this date'}. If you haven’t reconciled yet, the{' '}
              <Link to="/tour" className="text-accent-text hover:underline">guided tour</Link> will create some breaks to work on.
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
