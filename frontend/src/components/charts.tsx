import { useState, type ReactNode } from 'react'
import { ChartBar, Table2 } from 'lucide-react'
import { count } from '../lib/format'
import { Segmented, Table, Td, Th, clsx } from './ui'
import { useWidth } from './useWidth'

/*
 * Charts follow one set of rules: thin bars (12px, never over 24px) with a
 * 4px rounded data end and a square base, hairline gridlines, labels in text
 * colours (never the series colour), a hover tooltip on every mark, and a
 * table view of the same numbers.
 */

export type ChartView = 'chart' | 'table'

export function ViewToggle({ value, onChange }: { value: ChartView; onChange: (v: ChartView) => void }) {
  return (
    <Segmented
      label="Chart or table"
      value={value}
      onChange={onChange}
      options={[
        { value: 'chart', label: <><ChartBar className="size-3.5" aria-hidden /> Chart</> },
        { value: 'table', label: <><Table2 className="size-3.5" aria-hidden /> Table</> },
      ]}
    />
  )
}

function Tooltip({ x, y, children }: { x: number; y: number; children: ReactNode }) {
  return (
    <div
      role="tooltip"
      className="pointer-events-none absolute z-10 min-w-36 -translate-x-1/2 -translate-y-full rounded-lg border border-line bg-surface px-3 py-2 text-xs shadow-lg"
      style={{ left: x, top: y - 8 }}
    >
      {children}
    </div>
  )
}

// ------------------------------------------------------------ bar list

export interface BarRow {
  key: string
  label: ReactNode
  /** Plain-text name, for tooltips and screen readers. */
  name: string
  value: number
  onClick?: () => void
}

/**
 * Horizontal bars, one series: magnitude per category. The value sits at the
 * bar's tip; a zero draws no bar.
 */
export function BarList({ rows, view, valueLabel }: { rows: BarRow[]; view: ChartView; valueLabel: string }) {
  const max = Math.max(1, ...rows.map((r) => r.value))
  const total = rows.reduce((s, r) => s + r.value, 0)
  const [hover, setHover] = useState<string | null>(null)

  if (view === 'table') {
    return (
      <Table>
        <thead>
          <tr>
            <Th>Category</Th>
            <Th align="right">{valueLabel}</Th>
            <Th align="right">Share</Th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.key}>
              <Td>{r.label}</Td>
              <Td align="right" numeric>{count(r.value)}</Td>
              <Td align="right" numeric>{total ? `${Math.round((r.value / total) * 100)}%` : '–'}</Td>
            </tr>
          ))}
        </tbody>
      </Table>
    )
  }

  return (
    <ul className="space-y-1" aria-label={valueLabel}>
      {rows.map((r) => {
        const pct = (r.value / max) * 100
        const share = total ? Math.round((r.value / total) * 100) : 0
        const Row = r.onClick ? 'button' : 'div'
        return (
          <li key={r.key}>
            <Row
              type={r.onClick ? 'button' : undefined}
              onClick={r.onClick}
              onMouseEnter={() => setHover(r.key)}
              onMouseLeave={() => setHover(null)}
              onFocus={() => setHover(r.key)}
              onBlur={() => setHover(null)}
              aria-label={`${r.name}: ${r.value} ${valueLabel.toLowerCase()}`}
              className={clsx(
                'relative grid w-full grid-cols-[minmax(0,11rem)_1fr] items-center gap-3 rounded-md px-1.5 py-1.5 text-left',
                r.onClick && 'hover:bg-wash',
              )}
            >
              <span className="truncate text-sm">{r.label}</span>
              <span className="flex items-center gap-2">
                {r.value > 0 && (
                  <span
                    className="grow-x h-3 rounded-r-[3px] bg-series-1 shadow-[inset_0_-1px_0_rgba(0,0,0,0.15)]"
                    style={{ width: `calc(${pct}% - 2.5rem)`, minWidth: 3 }}
                    aria-hidden
                  />
                )}
                <span className="num text-sm text-ink">{count(r.value)}</span>
              </span>
              {hover === r.key && (
                <span className="pointer-events-none absolute top-0 right-2 -translate-y-full rounded-lg border border-line bg-surface px-3 py-1.5 text-xs shadow-lg">
                  <span className="font-medium">{r.name}</span>
                  <span className="text-ink-2"> · {count(r.value)} ({share}% of {count(total)})</span>
                </span>
              )}
            </Row>
          </li>
        )
      })}
    </ul>
  )
}

// ------------------------------------------------------ stacked columns

export interface StackedColumn {
  key: string
  label: string
  /** Bottom segment (series 1). */
  a: number
  /** Top segment (series 2). */
  b: number
  detail?: ReactNode
  onClick?: () => void
}

/**
 * Two-series stacked columns over a sequence (e.g. runs over time). One axis,
 * clean ticks, a 2px surface gap between segments, legend above.
 */
export function StackedColumns({
  columns,
  seriesA,
  seriesB,
  view,
  height = 220,
}: {
  columns: StackedColumn[]
  seriesA: string
  seriesB: string
  view: ChartView
  height?: number
}) {
  const [ref, width] = useWidth<HTMLDivElement>()
  const [hover, setHover] = useState<number | null>(null)

  if (view === 'table') {
    return (
      <Table>
        <thead>
          <tr>
            <Th>Run</Th>
            <Th align="right">{seriesA}</Th>
            <Th align="right">{seriesB}</Th>
            <Th align="right">Total</Th>
          </tr>
        </thead>
        <tbody>
          {columns.map((c) => (
            <tr key={c.key}>
              <Td>{c.label}</Td>
              <Td align="right" numeric>{count(c.a)}</Td>
              <Td align="right" numeric>{count(c.b)}</Td>
              <Td align="right" numeric>{count(c.a + c.b)}</Td>
            </tr>
          ))}
        </tbody>
      </Table>
    )
  }

  const maxTotal = Math.max(...columns.map((c) => c.a + c.b), 0)
  const ticks = niceTicks(maxTotal)
  const top = ticks[ticks.length - 1] ?? 1
  const padL = 36
  const padB = 24
  const padT = 8
  const plotW = Math.max(0, width - padL)
  const plotH = height - padB - padT
  const band = columns.length ? plotW / columns.length : 0
  const barW = Math.max(4, Math.min(24, band * 0.6))
  const y = (v: number) => padT + plotH - (v / top) * plotH
  const labelEvery = Math.max(1, Math.ceil(columns.length / Math.max(1, Math.floor(plotW / 56))))

  return (
    <div>
      <div className="mb-3 flex items-center gap-4 text-xs text-ink-2">
        <LegendKey className="bg-series-1" label={seriesA} />
        <LegendKey className="bg-series-2" label={seriesB} />
      </div>
      <div ref={ref} className="relative" style={{ height }}>
        {width > 0 && (
          <svg width={width} height={height} role="img" aria-label={`${seriesA} and ${seriesB} per run`}>
            {ticks.map((t) => (
              <g key={t}>
                <line x1={padL} x2={width} y1={y(t)} y2={y(t)} stroke="var(--grid)" strokeWidth={1} />
                <text x={padL - 8} y={y(t)} dy="0.32em" textAnchor="end" fontSize={11} fill="var(--ink-2)" className="num">
                  {count(t)}
                </text>
              </g>
            ))}
            <line x1={padL} x2={width} y1={y(0)} y2={y(0)} stroke="var(--axis)" strokeWidth={1} />
            {columns.map((c, i) => {
              const cx = padL + band * i + band / 2
              const x = cx - barW / 2
              const aTop = y(c.a)
              const bTop = y(c.a + c.b)
              const gap = c.a > 0 && c.b > 0 ? 2 : 0
              return (
                <g key={c.key}>
                  {c.a > 0 && (
                    <path d={columnPath(x, aTop, barW, y(0) - aTop, c.b === 0)} fill="var(--series-1)" />
                  )}
                  {c.b > 0 && (
                    <path d={columnPath(x, bTop, barW, aTop - bTop - gap, true)} fill="var(--series-2)" />
                  )}
                  {i % labelEvery === 0 && (
                    <text x={cx} y={height - 6} textAnchor="middle" fontSize={11} fill="var(--ink-2)">
                      {c.label}
                    </text>
                  )}
                  {/* Hit target: the whole band, taller than the mark. */}
                  <rect
                    x={padL + band * i}
                    y={padT}
                    width={band}
                    height={plotH}
                    fill={hover === i ? 'var(--wash)' : 'transparent'}
                    fillOpacity={0.6}
                    style={{ cursor: c.onClick ? 'pointer' : 'default', mixBlendMode: 'multiply' }}
                    onMouseEnter={() => setHover(i)}
                    onMouseLeave={() => setHover(null)}
                    onClick={c.onClick}
                  />
                </g>
              )
            })}
          </svg>
        )}
        {hover !== null && columns[hover] && (
          <Tooltip x={padL + band * hover + band / 2} y={y(columns[hover].a + columns[hover].b)}>
            <div className="mb-1 font-medium">{columns[hover].label}</div>
            {columns[hover].detail}
            <TooltipRow swatch="bg-series-2" label={seriesB} value={columns[hover].b} />
            <TooltipRow swatch="bg-series-1" label={seriesA} value={columns[hover].a} />
          </Tooltip>
        )}
      </div>
    </div>
  )
}

function TooltipRow({ swatch, label, value }: { swatch: string; label: string; value: number }) {
  return (
    <div className="flex items-center justify-between gap-4">
      <span className="flex items-center gap-1.5 text-ink-2">
        <span className={clsx('size-2 rounded-full', swatch)} aria-hidden />
        {label}
      </span>
      <span className="num">{count(value)}</span>
    </div>
  )
}

function LegendKey({ className, label }: { className: string; label: string }) {
  return (
    <span className="flex items-center gap-1.5">
      <span className={clsx('size-2.5 rounded-sm', className)} aria-hidden />
      {label}
    </span>
  )
}

/** A column with a 4px rounded top when it is the data end, square base. */
function columnPath(x: number, yTop: number, w: number, h: number, roundTop: boolean): string {
  if (h <= 0) return ''
  const r = roundTop ? Math.min(4, w / 2, h) : 0
  return [
    `M${x},${yTop + h}`,
    `V${yTop + r}`,
    r ? `Q${x},${yTop} ${x + r},${yTop}` : '',
    `H${x + w - r}`,
    r ? `Q${x + w},${yTop} ${x + w},${yTop + r}` : '',
    `V${yTop + h}`,
    'Z',
  ].join(' ')
}

/** Clean whole-number axis ticks from zero: 0/1/2/3, 0/5/10, 0/20/40… */
export function niceTicks(max: number, target = 4): number[] {
  if (max <= 0) return [0, 1]
  const raw = max / target
  const mag = 10 ** Math.floor(Math.log10(raw))
  const step = Math.max(1, [1, 2, 5, 10].map((m) => m * mag).find((s) => s >= raw) ?? 10 * mag)
  const ticks: number[] = []
  for (let t = 0; t <= max + step * 0.001 || ticks.length < 2; t += step) {
    ticks.push(Math.round(t * 1e6) / 1e6)
    if (t >= max) break
  }
  if ((ticks[ticks.length - 1] ?? 0) < max) ticks.push((ticks[ticks.length - 1] ?? 0) + step)
  return ticks
}
