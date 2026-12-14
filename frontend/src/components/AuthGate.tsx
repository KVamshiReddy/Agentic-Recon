import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import { useAuth } from '../state/auth'
import { Spinner } from './ui'

/**
 * Shows its pages only to someone who may see them. When sign-in is on and
 * nobody is signed in, sends them to /login and brings them back afterwards.
 * When sign-in is off (the backend has no auth endpoints), lets everyone in.
 */
export function AuthGate({ children }: { children: ReactNode }) {
  const auth = useAuth()
  const location = useLocation()

  if (auth.checking) {
    return <Spinner label="Checking sign-in" />
  }
  // If the backend could not be reached the state stays undefined; the pages
  // then show their own connection errors.
  if (auth.state === undefined) {
    return <>{children}</>
  }
  if (auth.state.status === 'signed-out') {
    const next = location.pathname + location.search
    return <Navigate to={`/login?next=${encodeURIComponent(next)}`} replace />
  }
  return <>{children}</>
}
