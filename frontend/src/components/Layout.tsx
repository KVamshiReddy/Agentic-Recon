import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import {
  BookOpen,
  Building2,
  CalendarDays,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Compass,
  House,
  KeyRound,
  LogOut,
  GitCompareArrows,
  LayoutDashboard,
  ListChecks,
  Scale,
  ScrollText,
  SlidersHorizontal,
  WifiOff,
  Workflow,
} from 'lucide-react'
import { useApiDocs, useOverview, useSettings } from '../api/hooks'
import { ApiError } from '../api/client'
import { useSession } from '../state/session'
import { useAuth } from '../state/auth'
import { longDate, settlementDate } from '../lib/calendar'
import { count } from '../lib/format'
import { Button, clsx } from './ui'
import { InfoTip } from './help'

interface NavItem {
  to: string
  label: string
  icon: typeof LayoutDashboard
  hint: string
  /** Shown only to the platform admin. */
  platformAdminOnly?: boolean
}

/** The everyday pages: always visible as tabs along the top. */
const MAIN_NAV: NavItem[] = [
  { to: '/dashboard', label: 'Dashboard', icon: LayoutDashboard, hint: 'Where things stand and what to do next' },
  { to: '/breaks', label: 'Breaks', icon: GitCompareArrows, hint: 'Differences that need a person' },
  { to: '/positions', label: 'Positions', icon: Scale, hint: 'Our ledger next to the settlement file' },
  { to: '/trades', label: 'Trades', icon: ScrollText, hint: 'Every fill in our ledger' },
  { to: '/settlement', label: 'Settlement', icon: ListChecks, hint: 'The clearing house file' },
  { to: '/runs', label: 'Runs', icon: Workflow, hint: 'History of every comparison' },
]

/** Setup and learning pages: under "More", out of the way. */
const MORE_NAV: { title: string; items: NavItem[] }[] = [
  {
    title: 'Setup',
    items: [
      { to: '/profile', label: 'Profile', icon: SlidersHorizontal, hint: 'Precision, rounding and thresholds' },
      { to: '/account', label: 'Account & access', icon: KeyRound, hint: 'Your password, people and API keys' },
      { to: '/companies', label: 'Companies', icon: Building2, hint: 'Companies on this platform', platformAdminOnly: true },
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

/** The "More" menu this person sees: the Companies page only for the platform admin. */
function visibleMoreGroups(platformAdmin: boolean): { title: string; items: NavItem[] }[] {
  const groups: { title: string; items: NavItem[] }[] = []
  for (const group of MORE_NAV) {
    const items: NavItem[] = []
    for (const item of group.items) {
      if (!item.platformAdminOnly || platformAdmin) {
        items.push(item)
      }
    }
    groups.push({ title: group.title, items })
  }
  return groups
}

export function Layout() {
  const location = useLocation()

  return (
    <div className="flex min-h-full flex-col">
      <header className="sticky top-0 z-30 border-b border-line bg-surface/95 backdrop-blur-md">
        <MainBar />
        <DateBar />
      </header>
      <BackendBanner />
      <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-8 sm:px-8">
        <div key={location.pathname} className="page-in">
          <Outlet />
        </div>
      </main>
    </div>
  )
}

/** Name on the left, the everyday pages as tabs, "More" and the person on the right. */
function MainBar() {
  const { tradeDate } = useSession()
  const overview = useOverview(tradeDate)
  const openAll = overview.data?.openBreaksAllDates

  return (
    <div className="mx-auto flex h-14 max-w-7xl items-stretch gap-6 px-4 sm:px-8">
      <Link to="/" className="group flex shrink-0 items-center gap-2.5">
        <img src="/favicon.svg" alt="" className="size-7 transition-transform duration-300 group-hover:-rotate-6" />
        <Wordmark />
      </Link>

      <div className="flex min-w-0 flex-1 items-stretch">
      <nav className="-mb-px flex min-w-0 items-stretch gap-1 overflow-x-auto" aria-label="Main">
        {MAIN_NAV.map(({ to, label, hint }) => (
          <NavLink
            key={to}
            to={to}
            end
            title={hint}
            className={({ isActive }) =>
              clsx(
                'group/tab relative flex items-center gap-1.5 px-3 text-sm whitespace-nowrap transition-colors duration-200',
                isActive ? 'font-medium text-ink' : 'text-ink-2 hover:text-ink',
              )
            }
          >
            {({ isActive }) => (
              <>
                {label}
                {to === '/breaks' && !!openAll && (
                  <span
                    className="num rounded-full bg-critical px-1.5 text-[10.5px] leading-[18px] font-semibold text-white"
                    title="Open breaks, all dates"
                  >
                    {count(openAll)}
                  </span>
                )}
                <span
                  aria-hidden
                  className={clsx(
                    'absolute inset-x-2 bottom-0 h-[2.5px] origin-center rounded-t-full bg-ink transition-transform duration-300',
                    isActive ? 'scale-x-100' : 'scale-x-0 group-hover/tab:scale-x-50 group-hover/tab:bg-axis',
                  )}
                />
              </>
            )}
          </NavLink>
        ))}
      </nav>
      <MoreMenu />
      </div>

      <SignedInUser />
    </div>
  )
}

/** A small drop-down for the setup and learning pages. */
function MoreMenu() {
  const { isPlatformAdmin } = useAuth()
  const groups = visibleMoreGroups(isPlatformAdmin)
  const location = useLocation()
  const [open, setOpen] = useState(false)
  const box = useRef<HTMLDivElement>(null)
  const apiDocs = useApiDocs()

  // Is the current page one of the pages in this menu?
  let activeHere = false
  for (const group of groups) {
    for (const item of group.items) {
      if (item.to === location.pathname) {
        activeHere = true
      }
    }
  }

  useEffect(() => setOpen(false), [location.pathname])

  useEffect(() => {
    if (!open) return
    const onClick = (e: MouseEvent) => {
      if (box.current && !box.current.contains(e.target as Node)) {
        setOpen(false)
      }
    }
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpen(false)
      }
    }
    document.addEventListener('mousedown', onClick)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onClick)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  return (
    <div ref={box} className="relative flex items-stretch">
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
        className={clsx(
          'relative flex items-center gap-1 px-3 text-sm whitespace-nowrap transition-colors',
          activeHere || open ? 'font-medium text-ink' : 'text-ink-2 hover:text-ink',
        )}
      >
        More
        <ChevronDown className={clsx('size-3.5 transition-transform duration-200', open && 'rotate-180')} aria-hidden />
        {activeHere && <span aria-hidden className="absolute inset-x-2 bottom-0 h-[2.5px] rounded-t-full bg-ink" />}
      </button>
      {open && (
        <div
          role="menu"
          className="rise absolute top-full left-0 z-40 mt-1 w-64 rounded-lg border border-line bg-surface p-2 shadow-paper"
          style={{ animationDuration: '180ms' }}
        >
          {groups.map((group) => (
            <div key={group.title} className="py-1">
              <div className="ledger-label px-2.5 pb-1">{group.title}</div>
              {group.items.map(({ to, label, icon: Icon, hint }) => (
                <NavLink
                  key={to}
                  to={to}
                  end
                  role="menuitem"
                  className={({ isActive }) =>
                    clsx(
                      'flex items-start gap-2.5 rounded-md px-2.5 py-2 text-sm transition-colors',
                      isActive ? 'bg-accent-wash text-ink' : 'text-ink hover:bg-wash',
                    )
                  }
                >
                  <Icon className="mt-0.5 size-4 shrink-0 text-ink-2" aria-hidden />
                  <span>
                    <span className="block font-medium">{label}</span>
                    <span className="block text-xs text-ink-2">{hint}</span>
                  </span>
                </NavLink>
              ))}
            </div>
          ))}
          {apiDocs && (
            <div className="mt-1 border-t border-line pt-2">
              <a
                href="/swagger-ui.html"
                target="_blank"
                rel="noreferrer"
                role="menuitem"
                className="flex items-center gap-2.5 rounded-md px-2.5 py-2 text-sm text-ink hover:bg-wash"
              >
                <BookOpen className="size-4 text-ink-2" aria-hidden />
                API docs
              </a>
            </div>
          )}
        </div>
      )}
    </div>
  )
}

/** "Agentic Recon", set like a masthead: upright serif, the second word in italic. */
export function Wordmark({ className }: { className?: string }) {
  return (
    <div className={clsx('display text-[19px] leading-none font-[550] text-ink', className)}>
      Agentic <span className="display-italic font-[450] text-critical-text">Recon</span>
    </div>
  )
}

/** The trade date every screen works on, in a slim strip under the main bar. */
function DateBar() {
  const { tradeDate, currentTradeDate, settlementHolidays, setTradeDate, stepTradeDate } = useSession()
  const [draft, setDraft] = useState(tradeDate ?? '')
  const [problem, setProblem] = useState<string | null>(null)

  useEffect(() => {
    setDraft(tradeDate ?? '')
    setProblem(null)
  }, [tradeDate])

  return (
    <div className="border-t border-line bg-plane/90">
    <div className="mx-auto flex max-w-7xl flex-wrap items-center gap-x-5 gap-y-1 px-4 py-1.5 sm:px-8">
      <div className="flex items-center gap-2">
        <CalendarDays className="size-4 text-ink-2" aria-hidden />
        <span className="flex items-center gap-1 text-xs text-ink-2">
          Trade date <InfoTip text="Every screen works on one trade date at a time. The arrows skip weekends and market holidays." />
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
              'num h-8 rounded-md border bg-surface px-2 text-[13px] transition-colors hover:border-axis',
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
            {longDate(tradeDate)} · settles on {longDate(settlementDate(tradeDate, settlementHolidays))} (T+1)
          </>
        ) : null}
      </div>
    </div>
    </div>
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
    <div className="ml-auto flex shrink-0 items-center gap-2 text-xs">
      <Link to="/account" className="flex items-center gap-2 rounded-md px-1.5 py-1 leading-tight hover:bg-wash" title="Your account">
        <span className="flex size-7 items-center justify-center rounded-full bg-ink text-[11px] font-semibold text-white" aria-hidden>
          {initials(user.displayName)}
        </span>
        <span className="hidden lg:block">
          <span className="block text-sm text-ink">{user.displayName}</span>
          <span className="block text-ink-2">{user.company.name}</span>
        </span>
      </Link>
      <Button size="sm" variant="ghost" busy={busy} icon={<LogOut className="size-4" aria-hidden />} onClick={() => void onSignOut()}>
        Sign out
      </Button>
    </div>
  )
}

/** "Platform admin" becomes "PA". */
function initials(name: string): string {
  const words = name.trim().split(/\s+/)
  let out = ''
  for (const word of words) {
    if (word.length > 0 && out.length < 2) {
      out += word.charAt(0).toUpperCase()
    }
  }
  return out === '' ? '?' : out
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
