import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useNavigate } from 'react-router'
import {
  BookOpen,
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  Compass,
  Database,
  House,
  LogOut,
  GitCompareArrows,
  LayoutDashboard,
  ListChecks,
  Monitor,
  Moon,
  Scale,
  ScrollText,
  SlidersHorizontal,
  Sun,
  User,
  WifiOff,
  Workflow,
} from 'lucide-react'
import { useOverview, useSettings } from '../api/hooks'
import { ApiError } from '../api/client'
import { useSession, type ThemePreference } from '../state/session'
import { useAuth } from '../state/auth'
import { longDate, nextBusinessDay } from '../lib/calendar'
import { count } from '../lib/format'
import { Button, Segmented, clsx } from './ui'
import { InfoTip } from './help'

interface NavItem {
  to: string
  label: string
  icon: typeof LayoutDashboard
  hint: string
}

const NAV_GROUPS: { title: string; items: NavItem[] }[] = [
  {
    title: 'Daily work',
    items: [
      { to: '/dashboard', label: 'Dashboard', icon: LayoutDashboard, hint: 'Where things stand and what to do next' },
      { to: '/breaks', label: 'Breaks', icon: GitCompareArrows, hint: 'Differences that need a person' },
    ],
  },
  {
    title: 'The data',
    items: [
      { to: '/positions', label: 'Positions', icon: Scale, hint: 'Our ledger next to the settlement file' },
      { to: '/trades', label: 'Trades', icon: ScrollText, hint: 'Every fill in our ledger' },
      { to: '/settlement', label: 'Settlement', icon: ListChecks, hint: 'The clearing house file' },
      { to: '/runs', label: 'Runs', icon: Workflow, hint: 'History of every comparison' },
    ],
  },
  {
    title: 'Setup',
    items: [
      { to: '/profile', label: 'Profile', icon: SlidersHorizontal, hint: 'Precision, rounding and thresholds' },
    ],
  },
  {
    title: 'Learn',
    items: [
      { to: '/tour', label: 'Guided tour', icon: Compass, hint: 'Step-by-step demo with explanations' },
      { to: '/', label: 'About this app', icon: House, hint: 'What it does, in plain words' },
    ],
  },
]

const NAV = NAV_GROUPS.flatMap((g) => g.items)

export function Layout() {
  const { tradeDate } = useSession()
  const { user } = useAuth()
  const overview = useOverview(tradeDate)
  const openAll = overview.data?.openBreaksAllDates

  return (
    <div className="flex min-h-full">
      <aside className="sticky top-0 hidden h-screen w-56 shrink-0 flex-col border-r border-line bg-surface md:flex">
        <Link to="/" className="flex items-center gap-2.5 px-5 pt-5 pb-5">
          <img src="/favicon.svg" alt="" className="size-7" />
          <div className="leading-tight">
            <div className="text-sm font-semibold">Agentic Recon</div>
            <div className="text-[11px] text-ink-2">{user ? user.company.name : 'Fractional-share reconciliation'}</div>
          </div>
        </Link>
        <nav className="flex-1 space-y-5 overflow-y-auto px-3" aria-label="Main">
          {NAV_GROUPS.map((group) => (
            <div key={group.title}>
              <div className="px-2.5 pb-1 text-[11px] font-medium tracking-wide text-ink-2 uppercase">{group.title}</div>
              <div className="space-y-0.5">
                {group.items.map(({ to, label, icon: Icon, hint }) => (
                  <NavLink
                    key={to}
                    to={to}
                    end
                    title={hint}
                    className={({ isActive }) =>
                      clsx(
                        'flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-sm',
                        isActive ? 'bg-accent-wash font-medium text-ink' : 'text-ink-2 hover:bg-wash hover:text-ink',
                      )
                    }
                  >
                    <Icon className="size-4" aria-hidden />
                    <span className="flex-1">{label}</span>
                    {to === '/breaks' && !!openAll && (
                      <span className="num rounded-full bg-[color-mix(in_srgb,var(--warning)_25%,transparent)] px-1.5 text-[11px] text-ink" title="Open breaks, all dates">
                        {count(openAll)}
                      </span>
                    )}
                  </NavLink>
                ))}
              </div>
            </div>
          ))}
        </nav>
        <div className="space-y-0.5 border-t border-line px-3 py-3">
          <ExternalLink href="/swagger-ui.html" icon={BookOpen} label="API docs" />
          <ExternalLink href="/h2-console" icon={Database} label="H2 console" />
          <div className="px-2.5 pt-2">
            <ThemeToggle />
          </div>
        </div>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <TopBar />
        <nav className="flex gap-1 overflow-x-auto border-b border-line bg-surface px-3 py-2 md:hidden" aria-label="Main">
          {NAV.map(({ to, label }) => (
            <NavLink
              key={to}
              to={to}
              end
              className={({ isActive }) =>
                clsx('rounded-md px-2.5 py-1.5 text-sm whitespace-nowrap', isActive ? 'bg-accent-wash font-medium' : 'text-ink-2')
              }
            >
              {label}
            </NavLink>
          ))}
        </nav>
        <BackendBanner />
        <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 sm:px-8">
          <Outlet />
        </main>
      </div>
    </div>
  )
}

function ExternalLink({ href, icon: Icon, label }: { href: string; icon: typeof BookOpen; label: string }) {
  return (
    <a
      href={href}
      target="_blank"
      rel="noreferrer"
      className="flex items-center gap-2.5 rounded-lg px-2.5 py-1.5 text-sm text-ink-2 hover:bg-wash hover:text-ink"
    >
      <Icon className="size-4" aria-hidden />
      {label}
    </a>
  )
}

export function ThemeToggle() {
  const { theme, setTheme } = useSession()
  return (
    <Segmented<ThemePreference>
      label="Theme"
      value={theme}
      onChange={setTheme}
      options={[
        { value: 'light', label: <Sun className="size-3.5" aria-label="Light" /> },
        { value: 'system', label: <Monitor className="size-3.5" aria-label="System" /> },
        { value: 'dark', label: <Moon className="size-3.5" aria-label="Dark" /> },
      ]}
    />
  )
}

function TopBar() {
  const { tradeDate, currentTradeDate, holidays, setTradeDate, stepTradeDate, actor, actorEditable, setActor } = useSession()
  const [draft, setDraft] = useState(tradeDate ?? '')
  const [problem, setProblem] = useState<string | null>(null)
  const [actorDraft, setActorDraft] = useState(actor)

  useEffect(() => {
    setDraft(tradeDate ?? '')
    setProblem(null)
  }, [tradeDate])

  return (
    <header className="sticky top-0 z-20 flex flex-wrap items-center gap-x-6 gap-y-2 border-b border-line bg-surface/90 px-4 py-2.5 backdrop-blur sm:px-8">
      <div className="flex items-center gap-2">
        <CalendarDays className="size-4 text-ink-2" aria-hidden />
        <span className="flex items-center gap-1 text-xs text-ink-2">
          Showing trades from <InfoTip text="Every screen works on one trade date at a time. The arrows skip weekends and market holidays." />
        </span>
        <div className="flex items-center">
          <Button
            size="sm"
            variant="ghost"
            aria-label="Previous business day"
            icon={<ChevronLeft className="size-4" />}
            onClick={() => stepTradeDate(-1)}
            disabled={!tradeDate}
          />
          <input
            type="date"
            value={draft}
            aria-label="Trade date"
            aria-invalid={!!problem}
            onChange={(e) => {
              setDraft(e.target.value)
              if (e.target.value) setProblem(setTradeDate(e.target.value))
            }}
            className={clsx(
              'num h-8 rounded-lg border bg-surface px-2 text-sm',
              problem ? 'border-critical' : 'border-line',
            )}
          />
          <Button
            size="sm"
            variant="ghost"
            aria-label="Next business day"
            icon={<ChevronRight className="size-4" />}
            onClick={() => stepTradeDate(1)}
            disabled={!tradeDate}
          />
        </div>
        {currentTradeDate && tradeDate !== currentTradeDate && (
          <Button size="sm" variant="ghost" onClick={() => setTradeDate(currentTradeDate)}>
            Today
          </Button>
        )}
      </div>
      <div className="text-xs text-ink-2">
        {problem ? (
          <span className="text-critical-text">{problem}. Pick a business day.</span>
        ) : tradeDate ? (
          <>
            {longDate(tradeDate)} · settles on {longDate(nextBusinessDay(tradeDate, holidays))} (T+1)
          </>
        ) : null}
      </div>
      {actorEditable ? (
        <label className="ml-auto flex items-center gap-2 text-xs text-ink-2">
          <User className="size-4" aria-hidden />
          <span className="flex items-center gap-1">
            Your name <InfoTip text="Recorded in the audit trail for every action you take on a break." />
          </span>
          <input
            value={actorDraft}
            maxLength={100}
            onChange={(e) => setActorDraft(e.target.value)}
            onBlur={() => {
              const name = actorDraft.trim()
              if (name) setActor(name)
              else setActorDraft(actor)
            }}
            className="h-8 w-32 rounded-lg border border-line bg-surface px-2 text-sm text-ink"
            aria-label="Your name"
          />
        </label>
      ) : (
        <SignedInUser />
      )}
    </header>
  )
}

/** Who is signed in, for which company, and a way to sign out. */
function SignedInUser() {
  const { user, signOut } = useAuth()
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  if (!user) return null

  const onSignOut = async () => {
    setBusy(true)
    try {
      await signOut()
    } finally {
      setBusy(false)
      navigate('/login', { replace: true })
    }
  }

  return (
    <div className="ml-auto flex items-center gap-3 text-xs">
      <User className="size-4 text-ink-2" aria-hidden />
      <div className="leading-tight">
        <div className="text-sm text-ink">{user.displayName}</div>
        <div className="text-ink-2">{user.company.name}</div>
      </div>
      <Button size="sm" variant="ghost" busy={busy} icon={<LogOut className="size-4" aria-hidden />} onClick={() => void onSignOut()}>
        Sign out
      </Button>
    </div>
  )
}

function BackendBanner() {
  const calendar = useSettings()
  const err = calendar.error
  if (!(err instanceof ApiError) || err.status !== 0) return null
  return (
    <div role="alert" className="flex items-center gap-2 border-b border-line bg-[color-mix(in_srgb,var(--critical)_10%,transparent)] px-4 py-2 text-sm sm:px-8">
      <WifiOff className="size-4 text-critical" aria-hidden />
      <span>{err.message}</span>
      <Button size="sm" className="ml-auto" onClick={() => void calendar.refetch()}>
        Retry
      </Button>
    </div>
  )
}
