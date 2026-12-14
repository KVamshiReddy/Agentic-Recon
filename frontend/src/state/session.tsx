import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { useSettings } from '../api/hooks'
import { useAuth } from './auth'
import type { Settings } from '../api/client'
import { nextBusinessDay, previousBusinessDay, whyNotBusinessDay } from '../lib/calendar'

export type ThemePreference = 'system' | 'light' | 'dark'

interface Session {
  /** The trade date every screen works on. Undefined until the calendar loads. */
  tradeDate: string | undefined
  currentTradeDate: string | undefined
  holidays: string[]
  setTradeDate: (iso: string) => string | null
  stepTradeDate: (direction: 1 | -1) => void
  /**
   * The name recorded in the audit trail. The signed-in username when sign-in
   * is on; otherwise whatever name the user typed in the top bar.
   */
  actor: string
  /** False when the actor comes from the sign-in and cannot be typed over. */
  actorEditable: boolean
  setActor: (name: string) => void
  theme: ThemePreference
  setTheme: (t: ThemePreference) => void
  /** Engine settings (thresholds etc.), once loaded. */
  settings: Settings | undefined
}

const SessionContext = createContext<Session | null>(null)

const TRADE_DATE_KEY = 'tradeDate'
const ACTOR_KEY = 'actor'
const THEME_KEY = 'theme'

function applyTheme(pref: ThemePreference) {
  const dark = pref === 'dark' || (pref === 'system' && matchMedia('(prefers-color-scheme: dark)').matches)
  document.documentElement.dataset.theme = dark ? 'dark' : 'light'
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const calendar = useSettings()
  const holidays = useMemo(() => calendar.data?.holidays ?? [], [calendar.data])
  const currentTradeDate = calendar.data?.currentTradeDate

  const [chosen, setChosen] = useState<string | null>(() => sessionStorage.getItem(TRADE_DATE_KEY))
  const tradeDate = chosen ?? currentTradeDate

  const setTradeDate = useCallback(
    (iso: string) => {
      const problem = whyNotBusinessDay(iso, holidays)
      if (problem) return problem
      sessionStorage.setItem(TRADE_DATE_KEY, iso)
      setChosen(iso)
      return null
    },
    [holidays],
  )

  const stepTradeDate = useCallback(
    (direction: 1 | -1) => {
      if (!tradeDate) return
      setTradeDate(direction === 1 ? nextBusinessDay(tradeDate, holidays) : previousBusinessDay(tradeDate, holidays))
    },
    [tradeDate, holidays, setTradeDate],
  )

  // A date saved in an earlier session may no longer be valid (e.g. a holiday was added).
  useEffect(() => {
    if (chosen && calendar.data && whyNotBusinessDay(chosen, holidays)) {
      sessionStorage.removeItem(TRADE_DATE_KEY)
      setChosen(null)
    }
  }, [chosen, calendar.data, holidays])

  const auth = useAuth()
  const [typedActor, setActorState] = useState(() => localStorage.getItem(ACTOR_KEY) || 'operator')
  let actor = typedActor
  let actorEditable = true
  if (auth.user) {
    actor = auth.user.username
    actorEditable = false
  }
  const setActor = useCallback((name: string) => {
    setActorState(name)
    localStorage.setItem(ACTOR_KEY, name)
  }, [])

  const [theme, setThemeState] = useState<ThemePreference>(
    () => (localStorage.getItem(THEME_KEY) as ThemePreference | null) ?? 'system',
  )
  const setTheme = useCallback((t: ThemePreference) => {
    setThemeState(t)
    localStorage.setItem(THEME_KEY, t)
  }, [])

  useEffect(() => {
    applyTheme(theme)
    if (theme !== 'system') return
    const media = matchMedia('(prefers-color-scheme: dark)')
    const onChange = () => applyTheme('system')
    media.addEventListener('change', onChange)
    return () => media.removeEventListener('change', onChange)
  }, [theme])

  const value = useMemo<Session>(
    () => ({
      tradeDate,
      currentTradeDate,
      holidays,
      setTradeDate,
      stepTradeDate,
      actor,
      actorEditable,
      setActor,
      theme,
      setTheme,
      settings: calendar.data,
    }),
    [tradeDate, currentTradeDate, holidays, setTradeDate, stepTradeDate, actor, actorEditable, setActor, theme, setTheme, calendar.data],
  )

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>
}

export function useSession(): Session {
  const s = useContext(SessionContext)
  if (!s) throw new Error('useSession must be used inside SessionProvider')
  return s
}
