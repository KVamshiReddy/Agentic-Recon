import { ArrowDown, ArrowUp } from 'lucide-react'
import type { Break, Paged } from '../api/client'
import { shortDate } from '../lib/calendar'
import { time } from '../lib/format'
import { CategoryBadge, StatusBadge } from './badges'
import { DifferenceFigure, LedgerFigure, SettledFigure } from './figures'
import { Pager, Table, Td, Th, clsx } from './ui'

export type BreakSort = 'id,desc' | 'id,asc' | 'symbol,asc' | 'symbol,desc' | 'difference,desc' | 'difference,asc'

export function BreaksTable({
  data,
  sort,
  onSort,
  onPage,
  onSelect,
  selectedId,
  showTradeDate = true,
}: {
  data: Paged<Break>
  sort: BreakSort
  onSort: (s: BreakSort) => void
  onPage: (p: number) => void
  onSelect: (breakId: string) => void
  selectedId?: string | null
  showTradeDate?: boolean
}) {
  return (
    <>
      <BreakCards breaks={data.content} onSelect={onSelect} showTradeDate={showTradeDate} />
      <div className="hidden md:block">
      <Table>
        <thead>
          <tr>
            <SortTh field="symbol" sort={sort} onSort={onSort}>Symbol</SortTh>
            <Th>Kind</Th>
            <Th>Status</Th>
            <Th align="right">Our ledger</Th>
            <Th align="right">Clearing house</Th>
            <SortTh field="difference" sort={sort} onSort={onSort} align="right">Difference</SortTh>
            {showTradeDate && <Th>Trade date</Th>}
            <SortTh field="id" sort={sort} onSort={onSort}>Found at</SortTh>
          </tr>
        </thead>
        <tbody>
          {data.content.map((b) => (
            <tr
              key={b.breakId}
              tabIndex={0}
              onClick={() => onSelect(b.breakId)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault()
                  onSelect(b.breakId)
                }
              }}
              aria-selected={selectedId === b.breakId}
              className={clsx(
                'cursor-pointer hover:bg-wash focus-visible:bg-wash',
                selectedId === b.breakId && 'bg-accent-wash',
              )}
            >
              <Td className="num font-semibold">{b.symbol}</Td>
              <Td><CategoryBadge category={b.category} /></Td>
              <Td><StatusBadge status={b.status} /></Td>
              <Td align="right"><LedgerFigure value={b.internalPosition} /></Td>
              <Td align="right"><SettledFigure value={b.settlementPosition} /></Td>
              <Td align="right"><DifferenceFigure value={b.difference} className="font-semibold" /></Td>
              {showTradeDate && <Td className="text-ink-2">{shortDate(b.tradeDate)}</Td>}
              <Td className="num text-ink-2">{time(b.detectedAt)}</Td>
            </tr>
          ))}
        </tbody>
      </Table>
      </div>
      <Pager page={data.page} onPage={onPage} />
    </>
  )
}

/** The same breaks as cards, for a phone. */
function BreakCards({
  breaks,
  onSelect,
  showTradeDate,
}: {
  breaks: Break[]
  onSelect: (breakId: string) => void
  showTradeDate: boolean
}) {
  return (
    <ul className="stagger divide-y divide-line md:hidden">
      {breaks.map((b) => (
        <li key={b.breakId}>
          <button type="button" onClick={() => onSelect(b.breakId)} className="w-full px-4 py-4 text-left active:bg-wash">
            <span className="flex flex-wrap items-center gap-2">
              <span className="num mr-1 text-lg font-semibold">{b.symbol}</span>
              <CategoryBadge category={b.category} />
              <StatusBadge status={b.status} />
            </span>
            {showTradeDate && <span className="mt-1 block text-xs text-ink-2">{shortDate(b.tradeDate)}</span>}
            <span className="mt-3 grid grid-cols-[1fr_auto_auto] gap-4 text-[13px]">
              <CardFigure label="Our ledger"><LedgerFigure value={b.internalPosition} /></CardFigure>
              <CardFigure label="Clearing"><SettledFigure value={b.settlementPosition} /></CardFigure>
              <CardFigure label="Difference"><DifferenceFigure value={b.difference} className="font-semibold" /></CardFigure>
            </span>
          </button>
        </li>
      ))}
    </ul>
  )
}

function CardFigure({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <span>
      <span className="block text-xs text-ink-2">{label}</span>
      {children}
    </span>
  )
}

function SortTh({
  field,
  sort,
  onSort,
  align,
  children,
}: {
  field: 'id' | 'symbol' | 'difference'
  sort: BreakSort
  onSort: (s: BreakSort) => void
  align?: 'left' | 'right'
  children: React.ReactNode
}) {
  const [current, dir] = sort.split(',') as [string, 'asc' | 'desc']
  const active = current === field
  const next = (active ? `${field},${dir === 'asc' ? 'desc' : 'asc'}` : `${field},${field === 'symbol' ? 'asc' : 'desc'}`) as BreakSort
  const Icon = dir === 'asc' ? ArrowUp : ArrowDown
  return (
    <Th align={align} sort={active ? (dir === 'asc' ? 'ascending' : 'descending') : 'none'}>
      <button
        type="button"
        onClick={() => onSort(next)}
        className={clsx('inline-flex items-center gap-1 transition-colors hover:text-ink', active && 'text-ink')}
      >
        {children}
        {active && <Icon className="size-3" aria-hidden />}
      </button>
    </Th>
  )
}
