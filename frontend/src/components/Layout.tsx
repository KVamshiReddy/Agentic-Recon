import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import {
  BookOpen,
  Building2,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Compass,
  House,
  KeyRound,
  Plug,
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
import { Brand } from './art'

interface NavItem {
  to: string
  label: string
  icon: typeof LayoutDashboard
  hint: string
  /** Shown only to admins. */
  adminOnly?: boolean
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
      { to: '/connections', label: 'Connections', icon: Plug, hint: 'Slack alerts and AI assistance', adminOnly: true },
      { to: '/companies', label: 'Companies', icon: Building2, hint: 'Companies on this platform', platformAdminOnly: true },
    ],
  },
  {
    title: 'Learn',
    items: [
      { to: '/tour', label: 'Guided tour', icon: Compass, hint: 'Step-by-step demo with explanations' },
      { to: '/', label: 'About this app', icon: House, hint: 'The public home page' },
    ],
  },
]

/** The "More" menu this person sees: some pages are only for admins. */
function visibleMoreGroups(admin: boolean, platformAdmin: boolean): { title: string; items: NavItem[] }[] {
  const groups: { title: string; items: NavItem[] }[] = []
  for (const group of MORE_NAV) {
    const items: NavItem[] = []
    for (const item of group.items) {
      if (item.adminOnly && !admin) continue
      if (item.platformAdminOnly && !platformAdmin) continue
      items.push(item)
    }
    groups.push({ title: group.title, items })
  }
  return groups
}

export function Layout() {
  const location = useLocation()

  return (
    <div className="flex min-h-full flex-col">
      <header className="sticky top-0 z-30 border-b border-line bg-surface">
        <MainBar />
        <DateBar />
      </header>
      <BackendBanner />
      <main className="mx-auto w-full max-w-[1280px] flex-1 px-4 py-6 sm:px-8 sm:py-8">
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
  const location = useLocation()
  const tabs = useRef<HTMLElement>(null)

  // On a phone the tabs scroll sideways: keep the current one in view.
  useEffect(() => {
    tabs.current?.querySelector('[aria-current="page"]')?.scrollIntoView({ block: 'nearest', inline: 'center' })
  }, [location.pathname])

  return (
    <div className="mx-auto flex max-w-[1280px] flex-wrap items-center gap-x-6 px-4 sm:px-8 lg:h-14 lg:flex-nowrap">
      <Link to="/" className="group flex h-12 shrink-0 items-center" aria-label="Agentic Recon: about this app">
        <Brand />
      </Link>

      {/* On a phone the tabs get a row of their own and scroll sideways. */}
      <div className="order-last -mx-4 flex w-[calc(100%+2rem)] min-w-0 items-center border-t border-line px-3 py-1 sm:-mx-8 sm:w-[calc(100%+4rem)] sm:px-6 lg:order-none lg:mx-0 lg:w-auto lg:flex-1 lg:border-0 lg:p-0">
      <nav ref={tabs} className="flex min-w-0 items-center gap-1 overflow-x-auto [scrollbar-width:none]" aria-label="Main">
        {MAIN_NAV.map(({ to, label, hint }) => (
          <NavLink
            key={to}
            to={to}
            end
            title={hint}
            className={({ isActive }) =>
              clsx(
                'flex h-9 items-center gap-2 rounded-md px-3 text-sm font-medium whitespace-nowrap transition-colors duration-150',
                isActive ? 'bg-accent-wash text-accent-text' : 'text-ink-2 hover:bg-wash hover:text-ink',
              )
            }
          >
            {label}
            {to === '/breaks' && !!openAll && (
              <span
                key={openAll}
                className="num fade-in rounded-full bg-serious px-1.5 text-[11px] leading-[18px] font-semibold text-white"
                title="Open breaks, all dates"
              >
                {count(openAll)}
              </span>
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
  const { isAdmin, isPlatformAdmin } = useAuth()
  const groups = visibleMoreGroups(isAdmin, isPlatformAdmin)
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
    <div ref={box} className="relative shrink-0">
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
        className={clsx(
          'flex h-9 items-center gap-1 rounded-md px-3 text-sm font-medium whitespace-nowrap transition-colors',
          activeHere || open ? 'bg-accent-wash text-accent-text' : 'text-ink-2 hover:bg-wash hover:text-ink',
        )}
      >
        More
        <ChevronDown className={clsx('size-3.5 transition-transform duration-200', open && 'rotate-180')} aria-hidden />
      </button>
      {open && (
        <div
          role="menu"
          className="rise absolute top-full right-0 z-40 mt-1 w-64 rounded-lg border border-axis bg-surface p-2 shadow-lg lg:right-auto lg:left-0"
          style={{ animationDuration: '180ms' }}
        >
          {groups.map((group) => (
            <div key={group.title} className="py-1">
              <div className="px-2.5 pb-1 text-xs font-semibold text-ink-2">{group.title}</div>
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
    <div className="border-t border-line bg-plane">
    <div className="mx-auto flex max-w-[1280px] flex-wrap items-center gap-x-5 gap-y-1 px-4 py-1 sm:px-8">
      <div className="flex items-center gap-2">
        <span className="hidden items-center gap-1 text-xs font-medium text-ink-2 sm:flex">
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
              'num h-8 rounded-md border bg-surface px-2 text-[13px] transition-colors hover:border-ink-2',
              problem ? 'border-critical' : 'border-axis',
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
          <Button size="sm" onClick={() => setTradeDate(currentTradeDate)}>
            Today
          </Button>
        )}
      </div>
      <div className={clsx('text-xs text-ink-2', !problem && 'hidden md:block')}>
        {problem ? (
          <span className="text-critical-text">{problem}. Pick a business day.</span>
        ) : tradeDate ? (
          <>
            Settles on {longDate(settlementDate(tradeDate, settlementHolidays))} (T+1)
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
    <div className="ml-auto flex shrink-0 items-center gap-1 text-xs">
      <Link to="/account" className="flex items-center gap-2 rounded-md px-1.5 py-1 leading-tight hover:bg-wash" title="Your account">
        <span className="flex size-7 items-center justify-center rounded-full bg-ledger text-[11px] font-semibold text-white" aria-hidden>
          {initials(user.displayName)}
        </span>
        <span className="hidden xl:block">
          <span className="block text-sm font-medium text-ink">{user.displayName}</span>
          <span className="block text-ink-2">{user.company.name}</span>
        </span>
      </Link>
      <Button size="sm" variant="ghost" busy={busy} icon={<LogOut className="size-4" aria-hidden />} onClick={() => void onSignOut()}>
        <span className="sr-only sm:not-sr-only">Sign out</span>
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
