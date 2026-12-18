import { clsx } from 'clsx'
import { ChevronLeft, ChevronRight, CircleAlert, Inbox, LoaderCircle, Minus, Plus } from 'lucide-react'
import { useEffect, useRef, useState, type ButtonHTMLAttributes, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes } from 'react'
import { ApiError, type PageMeta } from '../api/client'
import { count } from '../lib/format'

export { clsx }

// ---------------------------------------------------------------- layout

export function PageHeader({ title, subtitle, actions }: { title: string; subtitle?: ReactNode; actions?: ReactNode }) {
  return (
    <div className="rise mb-7 flex flex-wrap items-end justify-between gap-4 border-b border-line pb-5">
      <div>
        <h1 className="display text-[2.4rem] leading-[1.05] font-[450] text-ink">{title}</h1>
        {subtitle && <p className="mt-2 max-w-3xl text-[15px] text-ink-2">{subtitle}</p>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  )
}

export function Card({
  title,
  subtitle,
  actions,
  children,
  className,
  bodyClassName,
}: {
  title?: ReactNode
  subtitle?: ReactNode
  actions?: ReactNode
  children: ReactNode
  className?: string
  bodyClassName?: string
}) {
  return (
    <section className={clsx('rounded-lg border border-line bg-surface shadow-paper', className)}>
      {(title || actions) && (
        <header className="flex flex-wrap items-start justify-between gap-3 border-b border-line px-5 py-3.5">
          <div>
            {title && <h2 className="display text-[17px] font-semibold">{title}</h2>}
            {subtitle && <p className="mt-0.5 text-xs text-ink-2">{subtitle}</p>}
          </div>
          {actions && <div className="flex items-center gap-2">{actions}</div>}
        </header>
      )}
      <div className={clsx('p-5', bodyClassName)}>{children}</div>
    </section>
  )
}

/** Stat tile: label, value, optional note. A whole-number value counts up when it appears or changes. */
export function Stat({ label, value, note, hero }: { label: ReactNode; value: ReactNode; note?: ReactNode; hero?: boolean }) {
  return (
    <div className="relative overflow-hidden rounded-lg border border-line bg-surface px-5 py-4 shadow-paper">
      <div className="flex items-center gap-1.5 text-xs text-ink-2">{label}</div>
      <div className={clsx('display mt-1 leading-none font-[500] [font-variant-numeric:lining-nums_tabular-nums]', hero ? 'text-6xl' : 'text-4xl')}>
        {typeof value === 'string' && WHOLE_NUMBER.test(value) ? <CountUp text={value} /> : value}
      </div>
      {note && <div className="mt-2 text-xs text-ink-2">{note}</div>}
    </div>
  )
}

const WHOLE_NUMBER = /^\d{1,3}(,\d{3})*$/

function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

/**
 * A whole number such as "1,234" that counts up from its previous value.
 * Screen readers get the final value straight away.
 */
export function CountUp({ text, duration = 700 }: { text: string; duration?: number }) {
  const target = Number(text.replace(/,/g, ''))
  const [shown, setShown] = useState(prefersReducedMotion() ? target : 0)
  const from = useRef(prefersReducedMotion() ? target : 0)

  useEffect(() => {
    if (prefersReducedMotion()) {
      setShown(target)
      return
    }
    const start = performance.now()
    const begin = from.current
    let frame = 0
    const tick = (now: number) => {
      const t = Math.min(1, (now - start) / duration)
      const eased = 1 - Math.pow(1 - t, 3)
      setShown(Math.round(begin + (target - begin) * eased))
      if (t < 1) {
        frame = requestAnimationFrame(tick)
      } else {
        from.current = target
      }
    }
    frame = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(frame)
  }, [target, duration])

  return (
    <>
      <span aria-hidden>{shown.toLocaleString('en-US')}</span>
      <span className="sr-only">{text}</span>
    </>
  )
}

// ---------------------------------------------------------------- controls

type Variant = 'primary' | 'secondary' | 'ghost' | 'danger'

export function Button({
  variant = 'secondary',
  size = 'md',
  busy,
  icon,
  className,
  children,
  disabled,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: Variant
  size?: 'sm' | 'md'
  busy?: boolean
  icon?: ReactNode
}) {
  return (
    <button
      type="button"
      disabled={disabled || busy}
      className={clsx(
        'inline-flex items-center justify-center gap-1.5 rounded-md font-medium whitespace-nowrap transition-[background-color,color,box-shadow,transform] duration-150',
        'active:scale-[0.97] disabled:cursor-not-allowed disabled:opacity-50 disabled:active:scale-100',
        size === 'sm' ? 'h-8 px-2.5 text-xs' : 'h-9 px-3.5 text-sm',
        variant === 'primary' && 'bg-accent text-white shadow-[inset_0_-2px_0_rgba(0,0,0,0.18)] hover:brightness-110 hover:shadow-[inset_0_-2px_0_rgba(0,0,0,0.18),0_6px_16px_-8px_var(--accent)]',
        variant === 'secondary' && 'border border-line bg-surface shadow-[0_1px_0_var(--line)] hover:border-axis hover:bg-wash',
        variant === 'ghost' && 'text-ink-2 hover:bg-wash hover:text-ink',
        variant === 'danger' && 'bg-critical text-white hover:brightness-110',
        className,
      )}
      {...rest}
    >
      {busy ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : icon}
      {children}
    </button>
  )
}

const fieldClass =
  'h-9 w-full rounded-md border border-line bg-surface px-3 text-sm placeholder:text-ink-2 transition-[border-color,box-shadow] duration-150 hover:border-axis focus:border-accent focus:shadow-[0_0_0_3px_var(--accent-wash)] focus:outline-none disabled:opacity-50'

export function Input({ className, ...rest }: InputHTMLAttributes<HTMLInputElement>) {
  return <input className={clsx(fieldClass, className)} {...rest} />
}

export function Select({ className, children, ...rest }: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <select className={clsx(fieldClass, 'pr-8', className)} {...rest}>
      {children}
    </select>
  )
}

export function Field({ label, hint, children }: { label: string; hint?: ReactNode; children: ReactNode }) {
  return (
    <label className="block">
      <span className="mb-1 block text-xs font-medium text-ink-2">{label}</span>
      {children}
      {hint && <span className="mt-1 block text-xs text-ink-2">{hint}</span>}
    </label>
  )
}

export function Checkbox({
  checked,
  onChange,
  label,
  hint,
}: {
  checked: boolean
  onChange: (v: boolean) => void
  label: string
  hint?: string
}) {
  return (
    <label className="flex cursor-pointer items-start gap-2 text-sm">
      <input
        type="checkbox"
        className="mt-0.5 size-4 accent-[var(--accent)]"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
      />
      <span>
        {label}
        {hint && <span className="block text-xs text-ink-2">{hint}</span>}
      </span>
    </label>
  )
}

/** A small number field with -/+ buttons, for fault counts. */
export function Stepper({
  label,
  hint,
  value,
  onChange,
  min = 0,
  max = 10,
}: {
  label: string
  hint?: string
  value: number
  onChange: (v: number) => void
  min?: number
  max?: number
}) {
  return (
    <div className="flex items-center justify-between gap-3 py-1.5">
      <div className="min-w-0">
        <div className="text-sm">{label}</div>
        {hint && <div className="text-xs text-ink-2">{hint}</div>}
      </div>
      <div className="flex shrink-0 items-center rounded-lg border border-line">
        <button
          type="button"
          className="grid size-8 place-items-center text-ink-2 hover:text-ink disabled:opacity-40"
          onClick={() => onChange(Math.max(min, value - 1))}
          disabled={value <= min}
          aria-label={`Fewer: ${label}`}
        >
          <Minus className="size-3.5" />
        </button>
        <span className="num w-7 text-center text-sm" aria-live="polite">
          {value}
        </span>
        <button
          type="button"
          className="grid size-8 place-items-center text-ink-2 hover:text-ink disabled:opacity-40"
          onClick={() => onChange(Math.min(max, value + 1))}
          disabled={value >= max}
          aria-label={`More: ${label}`}
        >
          <Plus className="size-3.5" />
        </button>
      </div>
    </div>
  )
}

/** Two-to-four option toggle, e.g. Chart | Table. */
export function Segmented<T extends string>({
  value,
  onChange,
  options,
  label,
}: {
  value: T
  onChange: (v: T) => void
  options: { value: T; label: ReactNode }[]
  label: string
}) {
  return (
    <div role="radiogroup" aria-label={label} className="inline-flex rounded-md border border-line bg-plane p-0.5">
      {options.map((o) => (
        <button
          key={o.value}
          type="button"
          role="radio"
          aria-checked={value === o.value}
          onClick={() => onChange(o.value)}
          className={clsx(
            'inline-flex h-7 items-center gap-1 rounded-[5px] px-2.5 text-xs font-medium transition-colors duration-150',
            value === o.value ? 'bg-surface text-ink shadow-[0_1px_2px_rgba(0,0,0,0.12)]' : 'text-ink-2 hover:text-ink',
          )}
        >
          {o.label}
        </button>
      ))}
    </div>
  )
}

// ---------------------------------------------------------------- states

/** Loading: a pen stroke moving along a line, with the label underneath. */
export function Spinner({ label = 'Loading' }: { label?: string }) {
  return (
    <div className="fade-in flex flex-col items-center justify-center gap-3 py-12 text-sm text-ink-2" role="status">
      <div className="w-40 border-b border-line">
        <div className="pen-line" />
      </div>
      <span className="display-italic text-[15px]">{label}…</span>
    </div>
  )
}

export function ErrorBox({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const message = error instanceof ApiError ? error.message : 'Something went wrong.'
  const errors = error instanceof ApiError ? error.errors : []
  return (
    <div role="alert" className="fade-in rounded-md border border-line border-l-[3px] border-l-critical bg-surface p-4 text-sm">
      <div className="flex items-start gap-2">
        <CircleAlert className="mt-0.5 size-4 shrink-0 text-critical" aria-hidden />
        <div className="min-w-0 flex-1">
          <div className="font-medium">{message}</div>
          {errors.length > 0 && (
            <ul className="mt-2 max-h-48 list-disc space-y-0.5 overflow-auto pl-4 text-xs text-ink-2">
              {errors.map((e, i) => (
                <li key={i}>{e}</li>
              ))}
            </ul>
          )}
        </div>
        {onRetry && (
          <Button size="sm" onClick={onRetry}>
            Retry
          </Button>
        )}
      </div>
    </div>
  )
}

export function Empty({ title, children, icon }: { title: string; children?: ReactNode; icon?: ReactNode }) {
  return (
    <div className="rise flex flex-col items-center justify-center gap-2 px-6 py-14 text-center">
      <div className="text-ink-2">{icon ?? <Inbox className="size-6" aria-hidden />}</div>
      <div className="display text-lg font-medium">{title}</div>
      {children && <div className="max-w-md text-sm text-ink-2">{children}</div>}
    </div>
  )
}

// ---------------------------------------------------------------- tables

export function Table({ children }: { children: ReactNode }) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full border-collapse text-sm">{children}</table>
    </div>
  )
}

export function Th({
  children,
  align = 'left',
  className,
  sort,
}: {
  children?: ReactNode
  align?: 'left' | 'right' | 'center'
  className?: string
  sort?: 'ascending' | 'descending' | 'none'
}) {
  return (
    <th
      scope="col"
      aria-sort={sort}
      className={clsx(
        'border-b-2 border-double border-axis px-4 py-2.5 font-mono text-[10.5px] font-medium tracking-[0.12em] whitespace-nowrap text-ink-2 uppercase',
        align === 'right' ? 'text-right' : align === 'center' ? 'text-center' : 'text-left',
        className,
      )}
    >
      {children}
    </th>
  )
}

export function Td({
  children,
  align = 'left',
  className,
  numeric,
}: {
  children?: ReactNode
  align?: 'left' | 'right' | 'center'
  className?: string
  numeric?: boolean
}) {
  return (
    <td
      className={clsx(
        'border-b border-line px-4 py-2.5 whitespace-nowrap transition-colors duration-150',
        align === 'right' ? 'text-right' : align === 'center' ? 'text-center' : 'text-left',
        numeric && 'num font-mono text-[13px]',
        className,
      )}
    >
      {children}
    </td>
  )
}

export function Pager({ page, onPage }: { page: PageMeta | undefined; onPage: (p: number) => void }) {
  if (!page || page.totalElements === 0) return null
  const from = page.number * page.size + 1
  const to = Math.min(page.totalElements, (page.number + 1) * page.size)
  return (
    <div className="flex items-center justify-between gap-3 px-4 py-3 text-xs text-ink-2">
      <span>
        {count(from)}–{count(to)} of {count(page.totalElements)}
      </span>
      <div className="flex items-center gap-1">
        <Button
          size="sm"
          variant="ghost"
          icon={<ChevronLeft className="size-4" />}
          disabled={page.number === 0}
          onClick={() => onPage(page.number - 1)}
          aria-label="Previous page"
        />
        <span className="num px-1">
          {page.number + 1} / {Math.max(1, page.totalPages)}
        </span>
        <Button
          size="sm"
          variant="ghost"
          icon={<ChevronRight className="size-4" />}
          disabled={page.number + 1 >= page.totalPages}
          onClick={() => onPage(page.number + 1)}
          aria-label="Next page"
        />
      </div>
    </div>
  )
}
