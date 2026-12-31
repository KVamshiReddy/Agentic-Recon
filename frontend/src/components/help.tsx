import { useId, type ReactNode } from 'react'
import { ChevronDown, CircleHelp, Lightbulb } from 'lucide-react'
import { usePrecision } from '../api/hooks'
import { glossary, type GlossaryKey } from '../lib/glossary'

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

/** An explanation of the page, folded away until someone asks for it. */
export function HowToRead({ title = 'How this page works', children }: { title?: string; children: ReactNode }) {
  return (
    <details className="group/how mb-6 text-sm">
      <summary className="inline-flex cursor-pointer list-none items-center gap-1.5 rounded-md font-medium text-ink-2 transition-colors hover:text-ink [&::-webkit-details-marker]:hidden">
        <Lightbulb className="size-4" aria-hidden />
        {title}
        <ChevronDown className="size-4 transition-transform duration-200 group-open/how:rotate-180" aria-hidden />
      </summary>
      <div className="fade-in mt-3 max-w-4xl space-y-2 rounded-lg border border-line bg-surface px-5 py-4 leading-relaxed text-ink-2 [&_strong]:text-ink">
        {children}
      </div>
    </details>
  )
}
