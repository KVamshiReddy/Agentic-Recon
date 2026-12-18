import { useId, useState, type ReactNode } from 'react'
import { ChevronDown, CircleHelp, Lightbulb } from 'lucide-react'
import { usePrecision } from '../api/hooks'
import { glossary, type GlossaryKey } from '../lib/glossary'
import { clsx } from './ui'

/**
 * A term with a dotted underline that explains itself on hover or focus.
 * Pass `children` to show different text than the glossary term.
 */
export function Term({ k, children }: { k: GlossaryKey; children?: ReactNode }) {
  const entry = glossary(usePrecision())[k]
  return (
    <Hint text={entry.text}>
      <span className="cursor-help underline decoration-axis decoration-dotted underline-offset-4">
        {children ?? entry.term}
      </span>
    </Hint>
  )
}

/** A small (?) that explains a label on hover or focus. */
export function InfoTip({ text, label = 'More information' }: { text: ReactNode; label?: string }) {
  return (
    <Hint text={text}>
      <CircleHelp className="inline size-3.5 cursor-help text-ink-2 hover:text-ink" aria-label={label} />
    </Hint>
  )
}

function Hint({ text, children }: { text: ReactNode; children: ReactNode }) {
  const id = useId()
  return (
    <span className="group/hint relative inline-flex items-center" tabIndex={0} aria-describedby={id}>
      {children}
      <span
        id={id}
        role="tooltip"
        className="pointer-events-none invisible absolute top-full left-1/2 z-30 mt-2 w-64 -translate-x-1/2 rounded-lg border border-line bg-surface px-3 py-2 text-left text-xs leading-relaxed font-normal text-ink opacity-0 shadow-lg transition-opacity group-hover/hint:visible group-hover/hint:opacity-100 group-focus/hint:visible group-focus/hint:opacity-100"
      >
        {text}
      </span>
    </span>
  )
}

/** A collapsible "How to read this page" box. Open by default until dismissed once. */
export function HowToRead({ id, title = 'How to read this page', children }: { id: string; title?: string; children: ReactNode }) {
  const key = `help:${id}`
  const [open, setOpen] = useState(() => localStorage.getItem(key) !== 'closed')
  const toggle = () => {
    const next = !open
    setOpen(next)
    localStorage.setItem(key, next ? 'open' : 'closed')
  }
  return (
    <div className="rise mb-7 rounded-r-md border border-line border-l-[3px] border-l-series-1 bg-surface">
      <button
        type="button"
        onClick={toggle}
        aria-expanded={open}
        className="flex w-full items-center gap-2 px-5 py-2.5 text-left"
      >
        <Lightbulb className="size-4 text-critical-text" aria-hidden />
        <span className="display-italic flex-1 text-[16px]">{title}</span>
        <ChevronDown className={clsx('size-4 text-ink-2 transition-transform duration-300', open && 'rotate-180')} aria-hidden />
      </button>
      {open && <div className="fade-in max-w-4xl space-y-2 px-5 pb-4 text-[14px] leading-relaxed text-ink-2 [&_strong]:text-ink">{children}</div>}
    </div>
  )
}
