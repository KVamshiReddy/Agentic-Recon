import {
  Archive,
  CircleArrowUp,
  CircleCheck,
  CircleCheckBig,
  CircleDot,
  CircleX,
  Eye,
  FileQuestionMark,
  FileX,
  Info,
  LoaderCircle,
  OctagonAlert,
  Sparkles,
  TriangleAlert,
  type LucideIcon,
} from 'lucide-react'
import type { BreakCategory, BreakStatus, RunStatus } from '../api/client'
import { CATEGORY_LABEL, STATUS_LABEL } from '../lib/breaks'
import { clsx } from './ui'

/*
 * Status colours are reserved for state and always come with an icon and a
 * label, so meaning never rests on colour alone. The label stays in the text
 * colour; only the icon carries the status colour.
 */

type Tone = 'neutral' | 'info' | 'good' | 'warning' | 'serious' | 'critical'

const TONE_ICON: Record<Tone, string> = {
  neutral: 'text-ink-2',
  info: 'text-series-1',
  good: 'text-good',
  warning: 'text-warning',
  serious: 'text-serious',
  critical: 'text-critical',
}

/** Stamp ink: the border and the text of a status stamp. */
const TONE_STAMP: Record<Tone, string> = {
  neutral: 'border-ink-2/60 text-ink-2',
  info: 'border-series-1/70 text-accent-text',
  good: 'border-good/70 text-good-text',
  warning: 'border-warning/80 text-ink',
  serious: 'border-serious/80 text-ink',
  critical: 'border-critical/80 text-critical-text',
}

const TONE_WASH: Record<Tone, string> = {
  neutral: 'bg-wash',
  info: 'bg-accent-wash',
  good: 'bg-[color-mix(in_srgb,var(--good)_12%,transparent)]',
  warning: 'bg-[color-mix(in_srgb,var(--warning)_16%,transparent)]',
  serious: 'bg-[color-mix(in_srgb,var(--serious)_16%,transparent)]',
  critical: 'bg-[color-mix(in_srgb,var(--critical)_12%,transparent)]',
}

export function Chip({ tone, icon: Icon, label, spin }: { tone: Tone; icon: LucideIcon; label: string; spin?: boolean }) {
  return (
    <span
      className={clsx(
        'inline-flex items-center gap-1.5 rounded-full px-2 py-0.5 text-xs font-medium whitespace-nowrap text-ink',
        TONE_WASH[tone],
      )}
    >
      <Icon className={clsx('size-3.5 shrink-0', TONE_ICON[tone], spin && 'animate-spin')} aria-hidden />
      {label}
    </span>
  )
}

/**
 * A status as a rubber stamp: square, double-ruled, slightly askew, and it
 * lands with a thump whenever the status appears or changes (key = status).
 */
export function Stamp({ tone, icon: Icon, label, spin }: { tone: Tone; icon: LucideIcon; label: string; spin?: boolean }) {
  return (
    <span
      key={label}
      className={clsx(
        'stamp inline-flex items-center gap-1 rounded-[3px] border-[1.5px] px-1.5 py-[1px] font-mono text-[10px] font-semibold tracking-[0.1em] whitespace-nowrap uppercase',
        'shadow-[inset_0_0_0_1px_color-mix(in_srgb,currentColor_18%,transparent)]',
        TONE_STAMP[tone],
      )}
    >
      <Icon className={clsx('size-3 shrink-0', TONE_ICON[tone], spin && 'animate-spin')} aria-hidden />
      {label}
    </span>
  )
}

export const CATEGORY_STYLE: Record<BreakCategory, { tone: Tone; icon: LucideIcon }> = {
  CRITICAL: { tone: 'critical', icon: OctagonAlert },
  TOLERANCE_EXCEEDED: { tone: 'warning', icon: TriangleAlert },
  MISSING_SETTLEMENT: { tone: 'serious', icon: FileX },
  MISSING_INTERNAL: { tone: 'serious', icon: FileQuestionMark },
  ROUNDING: { tone: 'info', icon: Info },
}

export function CategoryBadge({ category }: { category: BreakCategory }) {
  const s = CATEGORY_STYLE[category]
  return <Chip tone={s.tone} icon={s.icon} label={CATEGORY_LABEL[category]} />
}

export function CategoryIcon({ category, className }: { category: BreakCategory; className?: string }) {
  const s = CATEGORY_STYLE[category]
  return <s.icon className={clsx('size-4 shrink-0', TONE_ICON[s.tone], className)} aria-hidden />
}

const STATUS_STYLE: Record<BreakStatus, { tone: Tone; icon: LucideIcon }> = {
  DETECTED: { tone: 'neutral', icon: CircleDot },
  UNDER_REVIEW: { tone: 'info', icon: Eye },
  ESCALATED: { tone: 'serious', icon: CircleArrowUp },
  AUTO_RESOLVED: { tone: 'good', icon: Sparkles },
  CLOSED: { tone: 'good', icon: CircleCheckBig },
  SUPERSEDED: { tone: 'neutral', icon: Archive },
}

export function StatusBadge({ status }: { status: BreakStatus }) {
  const s = STATUS_STYLE[status]
  return <Stamp tone={s.tone} icon={s.icon} label={STATUS_LABEL[status]} />
}

export function RunStatusBadge({ status }: { status: RunStatus }) {
  switch (status) {
    case 'COMPLETED':
      return <Stamp tone="good" icon={CircleCheck} label="Completed" />
    case 'FAILED':
      return <Stamp tone="critical" icon={CircleX} label="Failed" />
    case 'RUNNING':
      return <Stamp tone="info" icon={LoaderCircle} label="Running" spin />
  }
}
