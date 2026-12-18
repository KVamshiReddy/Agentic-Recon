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
      <Table>
        <thead>
          <tr>
            <SortTh field="symbol" sort={sort} onSort={onSort}>Symbol</SortTh>
            <Th>Kind</Th>
            <Th>Status</Th>
            <SortTh field="difference" sort={sort} onSort={onSort} align="right">Difference</SortTh>
            <Th align="right">Our ledger</Th>
            <Th align="right">Clearing house</Th>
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
              <Td className="font-medium">{b.symbol}</Td>
              <Td><CategoryBadge category={b.category} /></Td>
              <Td><StatusBadge status={b.status} /></Td>
              <Td align="right"><DifferenceFigure value={b.difference} /></Td>
              <Td align="right"><LedgerFigure value={b.internalPosition} /></Td>
              <Td align="right"><SettledFigure value={b.settlementPosition} /></Td>
              {showTradeDate && <Td className="text-ink-2">{shortDate(b.tradeDate)}</Td>}
              <Td className="num text-ink-2">{time(b.detectedAt)}</Td>
            </tr>
          ))}
        </tbody>
      </Table>
      <Pager page={data.page} onPage={onPage} />
    </>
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
        className={clsx('inline-flex items-center gap-1 uppercase transition-colors hover:text-ink', active && 'text-ink')}
      >
        {children}
        {active && <Icon className="size-3" aria-hidden />}
      </button>
    </Th>
  )
}
