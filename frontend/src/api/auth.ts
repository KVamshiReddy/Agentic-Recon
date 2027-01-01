/**
 * Sign-in: a session cookie for people, with a CSRF token on every change.
 * The backend side is described in frontend/AUTH.md.
 *
 * A backend without sign-in answers GET /api/auth/me with 404; the app then
 * runs without accounts. The Agentic Recon backend always has sign-in.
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
  /**
   * The role (ADMIN, OPERATOR or AGENT), plus PLATFORM_ADMIN for the person who
   * may create companies. ADMIN may do everything OPERATOR may.
   */
  roles: string[]
  /** Where links to choose a password go, or null. */
  email?: string | null
  /** True for a program using an API key rather than a person. */
  apiKey?: boolean
}

/** ADMIN: may change the profile and manage people and API keys. */
export function isAdmin(user: AuthUser | null): boolean {
  return !!user && user.roles.includes('ADMIN')
}

/** OPERATOR or ADMIN: may record, load, run and close breaks. */
export function isOperator(user: AuthUser | null): boolean {
  return !!user && (user.roles.includes('OPERATOR') || user.roles.includes('ADMIN'))
}

/** May create companies. */
export function isPlatformAdmin(user: AuthUser | null): boolean {
  return !!user && user.roles.includes('PLATFORM_ADMIN')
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
    // "Wrong username or password", or that the account is disabled.
    const problem = await problemFrom(response)
    throw new ApiError(401, problem.message || 'Wrong username or password.')
  }
  if (response.status === 429) {
    // From nginx, which limits sign-in attempts (frontend/nginx.conf).
    throw new ApiError(429, 'Too many sign-in attempts. Wait a minute, then try again.')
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
