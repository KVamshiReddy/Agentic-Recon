/**
 * Sign-in, as the UI expects the backend to provide it. The full contract is
 * in frontend/AUTH.md.
 *
 * Until the backend has these endpoints, GET /api/auth/me answers 404 and the
 * app runs with sign-in switched off, exactly as it did before.
 */
import { ApiError, apiFetch, problemFrom } from './client'

export interface Company {
  /** Stable identifier, e.g. "ACME". */
  code: string
  /** Shown in the UI, e.g. "Acme Brokerage". */
  name: string
}

export interface AuthUser {
  /** Login name. Also what the audit trail records as the actor. */
  username: string
  /** Shown in the UI. */
  displayName: string
  /** The company this user belongs to. Every screen shows only its data. */
  company: Company
  /** e.g. ["OPERATOR"] or ["ADMIN"]. Not used by the UI yet. */
  roles: string[]
}

/**
 * - disabled: the backend has no sign-in (GET /api/auth/me is 404)
 * - signed-out: sign-in is on and nobody is signed in (401)
 * - signed-in: someone is signed in (200)
 */
export type AuthState =
  | { status: 'disabled' }
  | { status: 'signed-out' }
  | { status: 'signed-in'; user: AuthUser }

/** What an answer from GET /api/auth/me means. */
export function authStateFrom(httpStatus: number, user: AuthUser | null): AuthState {
  if (httpStatus === 200 && user) {
    return { status: 'signed-in', user }
  }
  if (httpStatus === 401 || httpStatus === 403) {
    return { status: 'signed-out' }
  }
  if (httpStatus === 404) {
    return { status: 'disabled' }
  }
  throw new ApiError(httpStatus, `Could not check who is signed in (${httpStatus})`)
}

function url(path: string): string {
  return `${location.origin}${path}`
}

export async function fetchAuthState(): Promise<AuthState> {
  const response = await apiFetch(new Request(url('/api/auth/me')))
  let user: AuthUser | null = null
  if (response.status === 200) {
    user = (await response.json()) as AuthUser
  }
  return authStateFrom(response.status, user)
}

export async function signIn(username: string, password: string): Promise<AuthUser> {
  const response = await apiFetch(
    new Request(url('/api/auth/login'), {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username, password }),
    }),
  )
  if (response.status === 401) {
    throw new ApiError(401, 'Wrong username or password.')
  }
  if (!response.ok) {
    throw await problemFrom(response)
  }
  return (await response.json()) as AuthUser
}

export async function signOut(): Promise<void> {
  const response = await apiFetch(new Request(url('/api/auth/logout'), { method: 'POST' }))
  if (!response.ok && response.status !== 401) {
    throw await problemFrom(response)
  }
}
