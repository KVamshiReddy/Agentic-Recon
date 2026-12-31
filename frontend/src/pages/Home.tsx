import { Link } from 'react-router'
import { ArrowRight, CircleCheck } from 'lucide-react'
import { Brand, Reveal, StepArt, TwoSides, type StepName } from '../components/art'
import { CategoryBadge } from '../components/badges'
import { clsx } from '../components/ui'
import type { BreakCategory } from '../api/client'
import { useAuth } from '../state/auth'

/*
 * The public home page: anyone may see it, so it asks the backend for nothing
 * except who is signed in. Its figures are one fixed example: $50.00 of a
 * stock at $189.45.
 */

const primaryLink =
  'inline-flex h-11 items-center gap-2 rounded-md bg-accent px-5 text-sm font-semibold text-white transition duration-150 hover:bg-[#85202e] active:scale-[0.98]'

export function HomePage() {
  const { user } = useAuth()
  return (
    <div className="min-h-full overflow-x-clip bg-plane">
      <header className="border-b border-line bg-surface">
        <div className="mx-auto flex h-16 max-w-[1280px] items-center justify-between gap-6 px-4 sm:px-8">
          <Link to="/" className="group" aria-label="Agentic Recon">
            <Brand />
          </Link>
          <nav className="flex items-center gap-1 text-sm font-medium sm:gap-3" aria-label="Main">
            <a href="#example" className="hidden rounded-md px-3 py-2 text-ink-2 hover:text-ink sm:block">Worked example</a>
            <a href="#how" className="hidden rounded-md px-3 py-2 text-ink-2 hover:text-ink sm:block">How it works</a>
            <Link to="/dashboard" className="rounded-md px-3 py-2 font-semibold text-accent-text hover:bg-accent-wash">
              {user ? 'Open the app' : 'Sign in'}
            </Link>
          </nav>
        </div>
      </header>
      <main>
        <Hero />
        <Example />
        <HowItWorks />
        <Preview />
      </main>
      <footer className="border-t border-line bg-surface">
        <div className="mx-auto flex max-w-[1280px] flex-wrap items-center justify-between gap-4 px-4 py-8 text-sm text-ink-2 sm:px-8">
          <Brand />
          <span>AI investigates. Code proves. A person decides.</span>
        </div>
      </footer>
    </div>
  )
}

function Hero() {
  return (
    <section className="mx-auto grid max-w-[1280px] items-center gap-10 px-4 py-12 sm:px-8 lg:grid-cols-[1fr_1.15fr] lg:gap-16 lg:py-20">
      <div className="stagger">
        <h1 className="display text-[40px] leading-[1.04] font-semibold sm:text-[60px]">
          Every share,
          <br />
          accounted for.
        </h1>
        <p className="mt-6 max-w-lg text-base leading-relaxed text-ink-2 sm:text-lg">
          Your ledger and the clearing house rarely agree to the last decimal. Agentic Recon closes the harmless
          differences, explains the real ones, and waits for a person to approve every fix.
        </p>
        <div className="mt-8">
          <Link to="/tour" className={primaryLink}>
            Take the tour <ArrowRight className="size-4" aria-hidden />
          </Link>
        </div>
      </div>
      <div>
        <TwoSides className="w-full" />
        <div className="mt-3 flex justify-between text-sm font-semibold" aria-hidden>
          <span className="text-ledger">Our ledger</span>
          <span className="text-house">Clearing house</span>
        </div>
      </div>
    </section>
  )
}

function Example() {
  return (
    <section id="example" className="border-y border-line bg-surface">
      <div className="mx-auto grid max-w-[1280px] items-center gap-8 px-4 py-14 sm:px-8 lg:grid-cols-[1fr_1.5fr] lg:gap-16">
        <div>
          <h2 className="display text-[28px] leading-tight font-semibold text-balance sm:text-[34px]">Where the missing decimals go</h2>
          <p className="mt-3 leading-relaxed text-ink-2">
            A customer buys $50 of a $189.45 stock. Your ledger keeps eight decimals. The clearing house keeps two. Do
            that thousands of times a day, and the one difference that matters is easy to miss.
          </p>
        </div>
        <Reveal>
          <dl className="grid rounded-lg border border-line bg-plane max-sm:divide-y max-sm:divide-line sm:grid-cols-3 sm:divide-x sm:divide-line">
            <ExampleFigure label="Our ledger" note="shares recorded">
              0.26<span className="rounded-sm bg-dropped">392188</span>
            </ExampleFigure>
            <ExampleFigure label="Clearing house" note="shares settled">
              0.26
              <span className="digits-fall text-series-2" aria-hidden>
                {'392188'.split('').map((digit, i) => (
                  <span key={i} style={{ animationDelay: `${500 + i * 90}ms` }}>{digit}</span>
                ))}
              </span>
            </ExampleFigure>
            <ExampleFigure label="Difference" good note={<><CircleCheck className="size-4" aria-hidden /> closed automatically</>}>
              0.00392188
            </ExampleFigure>
          </dl>
        </Reveal>
      </div>
    </section>
  )
}

function ExampleFigure({ label, note, good, children }: { label: string; note: React.ReactNode; good?: boolean; children: React.ReactNode }) {
  return (
    <div className="p-5 lg:p-7">
      <dt className="text-sm font-semibold text-ink-2">{label}</dt>
      <dd className={clsx('num mt-2 text-[22px] font-semibold whitespace-nowrap lg:text-2xl', good && 'text-good-text')}>{children}</dd>
      <dd className={clsx('mt-1 flex items-center gap-1.5 text-sm', good ? 'font-semibold text-good-text' : 'text-ink-2')}>{note}</dd>
    </div>
  )
}

const STEPS: { step: StepName; title: string; text: string }[] = [
  { step: 'detect', title: 'Detect', text: 'Every symbol is compared. Rounding is closed on the spot; everything else becomes a break.' },
  { step: 'explain', title: 'Explain', text: 'The AI reads the fills and the settlement, then suggests a likely cause with its evidence.' },
  { step: 'fix', title: 'Fix', text: 'Plain code works out a correction and checks it against the figures. A person approves it.' },
  { step: 'prove', title: 'Prove', text: 'The day is reconciled again. The break is gone, and the history shows who did what.' },
]

function HowItWorks() {
  return (
    <section id="how" className="mx-auto max-w-[1280px] px-4 py-16 sm:px-8">
      <h2 className="display text-[28px] leading-tight font-semibold sm:text-[34px]">Four steps, every morning</h2>
      <ol className="mt-8 grid gap-4 sm:grid-cols-2 lg:grid-cols-4 lg:gap-6">
        {STEPS.map((s, i) => (
          <li key={s.step}>
            <Reveal delay={i * 90} className="h-full rounded-lg border border-line bg-surface p-4 max-sm:flex max-sm:items-center max-sm:gap-4 lg:p-6">
              <StepArt step={s.step} className="shrink-0 max-sm:w-28 sm:w-full" />
              <div>
                <h3 className="text-lg font-semibold sm:mt-4">{s.title}</h3>
                <p className="mt-1 text-sm leading-relaxed text-ink-2">{s.text}</p>
              </div>
            </Reveal>
          </li>
        ))}
      </ol>
    </section>
  )
}

const PREVIEW_ROWS: { symbol: string; kind: BreakCategory; difference: string; cause: string }[] = [
  { symbol: 'AAPL', kind: 'CRITICAL', difference: '+0.26784376', cause: 'Duplicate fill' },
  { symbol: 'MSFT', kind: 'MISSING_SETTLEMENT', difference: '+1.20307988', cause: 'Fill booked on the wrong date' },
  { symbol: 'IBM', kind: 'MISSING_INTERNAL', difference: '-10.00000000', cause: 'A fill is missing from our ledger' },
]

/** What the dashboard looks like, with example figures. */
function Preview() {
  return (
    <section className="mx-auto max-w-[1280px] px-4 pb-20 sm:px-8">
      <Reveal className="rounded-lg border border-axis bg-surface">
        <div className="flex items-center justify-between border-b border-line px-5 py-3 text-sm sm:px-8">
          <Brand />
          <span className="text-ink-2">Example data</span>
        </div>
        <div className="grid grid-cols-1 items-center gap-8 p-5 sm:p-8 lg:grid-cols-[1fr_1.4fr]">
          <div>
            <h2 className="display text-[28px] leading-tight font-semibold sm:text-[32px]">3 breaks need your attention.</h2>
            <p className="mt-2 text-sm text-ink-2">11 symbols compared. 7 rounding differences closed for you.</p>
            <Link to="/dashboard" className={clsx(primaryLink, 'mt-6')}>
              Open the app
            </Link>
          </div>
          <ul className="divide-y divide-line rounded-lg border border-line">
            {PREVIEW_ROWS.map((row) => (
              <li key={row.symbol} className="grid grid-cols-[1fr_auto] items-center gap-x-4 gap-y-1 px-4 py-3.5 text-sm sm:grid-cols-[3.5rem_10.5rem_7.500rem_1fr]">
                <span className="flex items-center gap-2 sm:contents">
                  <span className="num font-semibold">{row.symbol}</span>
                  <span><CategoryBadge category={row.kind} /></span>
                </span>
                <span className="num text-right font-semibold">{row.difference}</span>
                <span className="text-ink-2 max-sm:col-span-2 sm:pl-2">{row.cause}</span>
              </li>
            ))}
          </ul>
        </div>
      </Reveal>
    </section>
  )
}
