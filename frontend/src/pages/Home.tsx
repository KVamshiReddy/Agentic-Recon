import { Link } from 'react-router'
import {
  ArrowDown,
  ArrowRight,
  BookOpen,
  Building2,
  CircleCheck,
  Compass,
  GitCompareArrows,
  LayoutDashboard,
  ListChecks,
  ScrollText,
  ShoppingCart,
  Workflow,
  type LucideIcon,
} from 'lucide-react'
import { useApiDocs, useOverview, usePrecision } from '../api/hooks'
import { CategoryBadge } from '../components/badges'
import { LedgerFigure } from '../components/figures'
import { Wordmark } from '../components/Layout'
import { CATEGORY_ACTION, categoryRule } from '../lib/breaks'
import type { BreakCategory } from '../api/client'

/** Smallest difference to largest, then the one-sided ones. */
const KIND_ORDER: BreakCategory[] = ['ROUNDING', 'TOLERANCE_EXCEEDED', 'CRITICAL', 'MISSING_SETTLEMENT', 'MISSING_INTERNAL']
import { longDate } from '../lib/calendar'
import { count } from '../lib/format'
import { glossary } from '../lib/glossary'
import { exampleTrade, placesShort, placesText } from '../lib/precision'
import { useSession } from '../state/session'
import { clsx } from '../components/ui'

export function HomePage() {
  const apiDocs = useApiDocs()
  return (
    <div className="min-h-full bg-plane">
      <header className="sticky top-0 z-20 border-b border-line bg-plane/80 backdrop-blur-md">
        <div className="mx-auto flex max-w-6xl items-center gap-6 px-6 py-4">
          <Link to="/" className="group flex items-center gap-3">
            <img src="/favicon.svg" alt="" className="size-8 transition-transform duration-300 group-hover:-rotate-6" />
            <Wordmark />
          </Link>
          <nav className="ml-auto flex items-center gap-1 text-sm" aria-label="Main">
            <Link to="/tour" className="rounded-lg px-3 py-1.5 text-ink-2 hover:bg-wash hover:text-ink">
              Guided tour
            </Link>
            <Link to="/dashboard" className="rounded-lg px-3 py-1.5 text-ink-2 hover:bg-wash hover:text-ink">
              Dashboard
            </Link>
            {apiDocs && (
              <a href="/swagger-ui.html" target="_blank" rel="noreferrer" className="hidden rounded-lg px-3 py-1.5 text-ink-2 hover:bg-wash hover:text-ink sm:block">
                API
              </a>
            )}
          </nav>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-6">
        <Hero />
        <Example />
        <Kinds />
        <Daily />
        <Glossary />
        <Footer />
      </main>
    </div>
  )
}

// ------------------------------------------------------------------ hero

function Hero() {
  const precision = usePrecision()
  const { tradeDate } = useSession()
  const overview = useOverview(tradeDate)
  const o = overview.data

  return (
    <section className="grid items-center gap-12 py-16 lg:grid-cols-[1.3fr_1fr] lg:py-24">
      <div className="stagger">
        <p className="ledger-label mb-4">Fractional-share reconciliation</p>
        <h1 className="display text-5xl leading-[1.02] font-[400] sm:text-[4.2rem]">
          Every share, <span className="display-italic text-critical-text">accounted&nbsp;for.</span>
        </h1>
        <p className="mt-6 max-w-xl text-lg leading-relaxed text-ink-2">
          Customers buy fractions of a share, so our ledger counts to{' '}
          <strong className="text-ink">{placesText(precision.ledger)}</strong>. The clearing house settles to{' '}
          <strong className="text-ink">{placesText(precision.settlement)}</strong>. This app compares the two every day,
          closes the differences that are only rounding, and puts the rest in front of a person, with a full record
          of what was done.
        </p>
        <div className="mt-8 flex flex-wrap gap-3">
          <Link
            to="/tour"
            className="inline-flex h-11 items-center gap-2 rounded-md bg-accent px-5 text-sm font-medium text-white shadow-[inset_0_-2px_0_rgba(0,0,0,0.18)] transition hover:brightness-110 active:scale-[0.97]"
          >
            <Compass className="size-4" aria-hidden /> Take the 2-minute guided tour
          </Link>
          <Link
            to="/dashboard"
            className="inline-flex h-11 items-center gap-2 rounded-md border border-line bg-surface px-5 text-sm font-medium transition hover:border-axis hover:bg-wash active:scale-[0.97]"
          >
            <LayoutDashboard className="size-4" aria-hidden /> Open the dashboard
          </Link>
        </div>
      </div>

      <div className="rise rounded-lg border border-line bg-surface p-6 shadow-paper" style={{ animationDelay: '250ms' }}>
        <div className="ledger-label">Right now</div>
        {o ? (
          <>
            <div className="mt-1 text-sm text-ink-2">Trades on {longDate(o.tradeDate)}</div>
            <ul className="mt-5 space-y-3 text-sm">
              <StatusLine done={o.trades.fills > 0} text={o.trades.fills > 0 ? `${count(o.trades.fills)} trades recorded` : 'No trades recorded yet'} />
              <StatusLine done={o.settlement.loaded} text={o.settlement.loaded ? `Settlement file loaded (${count(o.settlement.records)} symbols)` : 'Settlement file not loaded yet'} />
              <StatusLine
                done={o.latestRun?.status === 'COMPLETED'}
                text={o.latestRun?.status === 'COMPLETED' ? `Reconciled: ${count(o.latestRun.breaksDetected)} differences found` : 'Not reconciled yet'}
              />
            </ul>
            <div className="mt-6 border-t border-line pt-5">
              {o.latestRun?.status === 'COMPLETED' ? (
                o.openBreaks > 0 ? (
                  <Link to="/breaks" className="group flex items-center justify-between gap-3">
                    <span>
                      <span className="text-3xl font-semibold">{count(o.openBreaks)}</span>
                      <span className="ml-2 text-sm text-ink-2">{o.openBreaks === 1 ? 'break needs' : 'breaks need'} a person</span>
                    </span>
                    <ArrowRight className="size-5 text-ink-2 group-hover:text-ink" aria-hidden />
                  </Link>
                ) : (
                  <div className="flex items-center gap-2 text-sm">
                    <CircleCheck className="size-5 text-good" aria-hidden /> Everything on this date is resolved.
                  </div>
                )
              ) : (
                <p className="text-sm text-ink-2">
                  Nothing to review yet. The <Link to="/tour" className="text-accent-text hover:underline">guided tour</Link> fills
                  in this date with example data.
                </p>
              )}
            </div>
          </>
        ) : (
          <p className="mt-2 text-sm text-ink-2">{overview.isError ? 'The backend is not reachable.' : 'Loading…'}</p>
        )}
      </div>
    </section>
  )
}

function StatusLine({ done, text }: { done: boolean; text: string }) {
  return (
    <li className="flex items-center gap-2.5">
      {done ? (
        <CircleCheck className="size-4 shrink-0 text-good" aria-hidden />
      ) : (
        <span className="size-4 shrink-0 rounded-full border-2 border-dashed border-axis" aria-hidden />
      )}
      <span className={done ? undefined : 'text-ink-2'}>{text}</span>
    </li>
  )
}

// ------------------------------------------------------------- example

function Example() {
  const precision = usePrecision()
  const example = exampleTrade(precision)
  return (
    <Section
      eyebrow="The problem, in one trade"
      title="Where do differences come from?"
      intro="A customer spends $50 on a stock priced at $189.45. Follow the share count."
    >
      <ol className="grid gap-3 lg:grid-cols-[1fr_auto_1fr_auto_1fr_auto_1fr] lg:items-stretch">
        <ExampleBox icon={ShoppingCart} label="The customer buys">
          <div className="text-2xl font-semibold">$50.00</div>
          <div className="text-sm text-ink-2">of AAPL at $189.45</div>
        </ExampleBox>
        <Arrow />
        <ExampleBox icon={ScrollText} label={`Our ledger records (${placesShort(precision.ledger)})`}>
          <div className="text-2xl">
            <LedgerFigure value={example.ledger} />
          </div>
          <div className="text-sm text-ink-2">shares, exactly $50 worth</div>
        </ExampleBox>
        <Arrow />
        <ExampleBox icon={Building2} label={`The clearing house settles (${placesShort(precision.settlement)})`}>
          <div className="num font-mono text-2xl">{example.settled}</div>
          <div className="text-sm text-ink-2">shares, one business day later</div>
        </ExampleBox>
        <Arrow />
        <ExampleBox icon={GitCompareArrows} label="The difference is a “break”" highlight>
          <div className="num font-mono text-2xl">{example.difference}</div>
          <div className="text-sm text-ink-2">harmless rounding, closed automatically</div>
        </ExampleBox>
      </ol>
      <p className="mt-5 max-w-3xl text-sm leading-relaxed text-ink-2">
        The <span className="rounded-sm bg-dropped px-1 font-mono text-ink">highlighted digits</span> are what settlement
        drops. Thousands of trades a day leave thousands of these tiny leftovers. The job is to clear them safely and
        spot the few differences that rounding <em>can’t</em> explain.
      </p>
    </Section>
  )
}

function ExampleBox({
  icon: Icon,
  label,
  children,
  highlight,
}: {
  icon: LucideIcon
  label: string
  children: React.ReactNode
  highlight?: boolean
}) {
  return (
    <li className={clsx('rounded-lg border bg-surface p-5', highlight ? 'border-series-1' : 'border-line')}>
      <div className="mb-3 flex items-center gap-2 text-xs font-medium text-ink-2">
        <Icon className="size-4" aria-hidden /> {label}
      </div>
      {children}
    </li>
  )
}

function Arrow() {
  return (
    <li className="flex items-center justify-center text-ink-2" aria-hidden>
      <ArrowRight className="hidden size-5 lg:block" />
      <ArrowDown className="size-5 lg:hidden" />
    </li>
  )
}

// --------------------------------------------------------------- kinds

function Kinds() {
  const { settings } = useSession()
  const rounding = settings?.roundingThreshold ?? '0.005'
  const critical = settings?.criticalThreshold ?? '0.1'
  return (
    <Section
      eyebrow="Five kinds of break"
      title="Most differences are harmless. Some are not."
      intro="Every difference is sorted into one of five kinds the moment it is found, and handled accordingly."
    >
      <div className="overflow-hidden rounded-lg border border-line bg-surface">
        <table className="w-full text-sm">
          <thead>
            <tr className="border-b border-line text-left text-xs text-ink-2">
              <th scope="col" className="px-5 py-3 font-medium">Kind</th>
              <th scope="col" className="px-5 py-3 font-medium">What it means</th>
              <th scope="col" className="px-5 py-3 font-medium">What happens</th>
            </tr>
          </thead>
          <tbody>
            {KIND_ORDER.map((c) => (
              <tr key={c} className="border-b border-line last:border-0">
                <td className="px-5 py-3.5 whitespace-nowrap"><CategoryBadge category={c} /></td>
                <td className="px-5 py-3.5">{categoryRule(c, rounding, critical)}</td>
                <td className="px-5 py-3.5 whitespace-nowrap text-ink-2">{CATEGORY_ACTION[c]}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Section>
  )
}

// --------------------------------------------------------------- daily

function Daily() {
  const precision = usePrecision()
  const steps: { icon: LucideIcon; title: string; text: string; to: string; link: string }[] = [
    {
      icon: ScrollText,
      title: 'Trades are recorded',
      text: `Every fill lands in the ledger at ${placesText(precision.ledger)}. Here you can simulate them.`,
      to: '/trades',
      link: 'Trades',
    },
    {
      icon: ListChecks,
      title: 'The settlement file arrives',
      text: `The next business day (T+1), the clearing house sends what it settled, at ${placesText(precision.settlement)}. Generate one, or upload a CSV.`,
      to: '/settlement',
      link: 'Settlement',
    },
    {
      icon: Workflow,
      title: 'Reconciliation runs',
      text: 'Each symbol is compared. Rounding is closed automatically; everything else becomes an open break.',
      to: '/runs',
      link: 'Runs',
    },
    {
      icon: GitCompareArrows,
      title: 'A person works the breaks',
      text: 'Review, escalate or close each open break with a note. Every step is kept in the audit trail.',
      to: '/breaks',
      link: 'Breaks',
    },
  ]
  return (
    <Section eyebrow="A day in the life" title="Four steps, every business day">
      <ol className="grid gap-4 md:grid-cols-2 lg:grid-cols-4">
        {steps.map((s, i) => (
          <li key={s.title} className="flex flex-col rounded-lg border border-line bg-surface p-5">
            <div className="mb-4 flex items-center gap-3">
              <span className="grid size-8 place-items-center rounded-full bg-accent-wash text-sm font-semibold">{i + 1}</span>
              <s.icon className="size-4 text-ink-2" aria-hidden />
            </div>
            <div className="font-medium">{s.title}</div>
            <p className="mt-1 flex-1 text-sm leading-relaxed text-ink-2">{s.text}</p>
            <Link to={s.to} className="mt-4 inline-flex items-center gap-1 text-sm text-accent-text hover:underline">
              {s.link} <ArrowRight className="size-3.5" aria-hidden />
            </Link>
          </li>
        ))}
      </ol>
    </Section>
  )
}

// ------------------------------------------------------------ glossary

function Glossary() {
  const precision = usePrecision()
  return (
    <Section eyebrow="Words you’ll see" title="Glossary">
      <dl className="grid gap-x-10 gap-y-5 rounded-lg border border-line bg-surface p-6 md:grid-cols-2">
        {Object.values(glossary(precision)).map((g) => (
          <div key={g.term}>
            <dt className="text-sm font-medium">{g.term}</dt>
            <dd className="mt-1 text-sm leading-relaxed text-ink-2">{g.text}</dd>
          </div>
        ))}
      </dl>
    </Section>
  )
}

function Footer() {
  const apiDocs = useApiDocs()
  return (
    <footer className="flex flex-col items-center gap-4 border-t border-line py-12 text-center">
      <p className="display text-3xl font-[450]">Ready to see it work?</p>
      <div className="flex flex-wrap justify-center gap-3">
        <Link
          to="/tour"
          className="inline-flex h-10 items-center gap-2 rounded-lg bg-accent px-4 text-sm font-medium text-white hover:brightness-110"
        >
          <Compass className="size-4" aria-hidden /> Guided tour
        </Link>
        {apiDocs && (
          <a
            href="/swagger-ui.html"
            target="_blank"
            rel="noreferrer"
            className="inline-flex h-10 items-center gap-2 rounded-lg border border-line bg-surface px-4 text-sm font-medium hover:bg-wash"
          >
            <BookOpen className="size-4" aria-hidden /> API reference
          </a>
        )}
      </div>
    </footer>
  )
}

function Section({
  eyebrow,
  title,
  intro,
  children,
}: {
  eyebrow: string
  title: string
  intro?: string
  children: React.ReactNode
}) {
  return (
    <section className="border-t border-line py-14">
      <p className="ledger-label text-critical-text">{eyebrow}</p>
      <h2 className="display mt-3 text-[2.2rem] leading-tight font-[450]">{title}</h2>
      {intro && <p className="mt-2 max-w-2xl text-ink-2">{intro}</p>}
      <div className="mt-8">{children}</div>
    </section>
  )
}
