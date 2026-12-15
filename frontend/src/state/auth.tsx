import { createContext, useContext, useEffect, type ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { AUTH_REQUIRED_EVENT } from '../api/client'
import {
  fetchAuthState,
  isAdmin,
  isOperator,
  isPlatformAdmin,
  signIn,
  signOut,
  type AuthState,
  type AuthUser,
} from '../api/auth'

interface Auth {
  /** Undefined while the first check is in flight, or if the backend could not be reached. */
  state: AuthState | undefined
  /** True while the first check is in flight. */
  checking: boolean
  /** The signed-in user, or null when sign-in is off or nobody is signed in. */
  user: AuthUser | null
  signIn: (username: string, password: string) => Promise<AuthUser>
  signOut: () => Promise<void>
  signingIn: boolean
  /** May change the profile and manage people and API keys. */
  isAdmin: boolean
  /** May record, load, run and close breaks. */
  isOperator: boolean
  /** May create companies. */
  isPlatformAdmin: boolean
}

const AuthContext = createContext<Auth | null>(null)

const AUTH_KEY = ['auth', 'me']

export function AuthProvider({ children }: { children: ReactNode }) {
  const client = useQueryClient()
  const query = useQuery({
    queryKey: AUTH_KEY,
    queryFn: fetchAuthState,
    staleTime: 5 * 60_000,
    retry: false,
  })

  // Any other call answering 401 means the session has expired.
  useEffect(() => {
    const onAuthRequired = () => {
      client.setQueryData<AuthState>(AUTH_KEY, { status: 'signed-out' })
    }
    window.addEventListener(AUTH_REQUIRED_EVENT, onAuthRequired)
    return () => window.removeEventListener(AUTH_REQUIRED_EVENT, onAuthRequired)
  }, [client])

  const login = useMutation({
    mutationFn: (v: { username: string; password: string }) => signIn(v.username, v.password),
    onSuccess: (user) => {
      // Everything cached so far belonged to nobody (or someone else): reload it.
      client.removeQueries({ predicate: (q) => q.queryKey[0] !== 'auth' })
      client.setQueryData<AuthState>(AUTH_KEY, { status: 'signed-in', user })
    },
  })

  const logout = useMutation({
    mutationFn: signOut,
    onSettled: () => {
      client.removeQueries({ predicate: (q) => q.queryKey[0] !== 'auth' })
      client.setQueryData<AuthState>(AUTH_KEY, { status: 'signed-out' })
    },
  })

  let user: AuthUser | null = null
  if (query.data && query.data.status === 'signed-in') {
    user = query.data.user
  }

  const value: Auth = {
    state: query.data,
    checking: query.isPending && !query.isError,
    user,
    signIn: (username, password) => login.mutateAsync({ username, password }),
    signOut: () => logout.mutateAsync(),
    signingIn: login.isPending,
    isAdmin: isAdmin(user),
    isOperator: isOperator(user),
    isPlatformAdmin: isPlatformAdmin(user),
  }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): Auth {
  const a = useContext(AuthContext)
  if (!a) throw new Error('useAuth must be used inside AuthProvider')
  return a
}
