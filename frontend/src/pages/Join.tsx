import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { api, unwrap, unwrapEmpty } from '../api/client'
import { Button, ErrorBox, Field, Input, Spinner } from '../components/ui'
import { useAuth } from '../state/auth'
import { Artwork } from './Login'

const MIN_PASSWORD = 12

/**
 * Where the link in an invitation leads: /join#<secret>. The secret is after the
 * "#", which browsers never send to a server, so it stays out of every log.
 */
export function JoinPage() {
  const auth = useAuth()
  const navigate = useNavigate()
  const [token] = useState(() => location.hash.substring(1))
  const person = useQuery({
    queryKey: ['auth', 'invite'],
    queryFn: () => unwrap(api.POST('/api/auth/invite/check', { body: { token } })),
    enabled: token !== '',
    retry: false,
    staleTime: Infinity,
    gcTime: 0,
  })
  const [password, setPassword] = useState('')
  const [repeat, setRepeat] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<unknown>(null)

  let problem: string | null = null
  if (password && password.length < MIN_PASSWORD) problem = `At least ${MIN_PASSWORD} characters`
  else if (repeat && password !== repeat) problem = 'The two passwords differ'

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!person.data) return
    setBusy(true)
    setError(null)
    try {
      await unwrapEmpty(api.POST('/api/auth/invite/accept', { body: { token, password } }))
    } catch (err) {
      setError(err)
      setBusy(false)
      return
    }
    try {
      await auth.signIn(person.data.username, password)
      navigate('/dashboard', { replace: true })
    } catch {
      // The password is set; only signing in failed. They can do that themselves.
      navigate('/login', { replace: true })
    }
  }

  return (
    <div className="grid min-h-full max-lg:grid-rows-[auto_1fr] lg:grid-cols-2">
      <Artwork />
      <div className="flex flex-col items-center px-4 py-10 lg:justify-center">
        <div className="page-in w-full max-w-md">
          <h1 className="display text-[28px] leading-tight font-semibold sm:text-[34px]">Choose your password</h1>

          {person.isFetching && <Spinner label="Checking your link" />}
          {(token === '' || person.error) && (
            <div className="mt-6 space-y-4">
              {token === '' ? (
                <p className="text-ink-2">This address is missing part of the link. Open the link from your email again.</p>
              ) : (
                <ErrorBox error={person.error} />
              )}
              <Link to="/login" className="inline-block font-medium text-accent-text hover:underline">
                Go to sign in
              </Link>
            </div>
          )}

          {person.data && (
            <>
              <p className="mt-1.5 mb-6 text-ink-2">
                Hello {person.data.displayName}. This is for your account at {person.data.companyName}.
              </p>
              <form onSubmit={submit} className="space-y-4 rounded-lg border border-line bg-surface p-5 sm:p-8">
                <Field label="Your username" hint="You sign in with this.">
                  <Input readOnly autoComplete="username" value={person.data.username} />
                </Field>
                <Field label="Password" hint={`At least ${MIN_PASSWORD} characters. A few unrelated words work well.`}>
                  <Input autoFocus type="password" autoComplete="new-password" value={password} onChange={(e) => setPassword(e.target.value)} />
                </Field>
                <Field label="Password again" hint={problem ?? undefined}>
                  <Input type="password" autoComplete="new-password" value={repeat} onChange={(e) => setRepeat(e.target.value)} />
                </Field>
                {error !== null && <ErrorBox error={error} />}
                <Button
                  type="submit"
                  variant="primary"
                  className="w-full"
                  busy={busy}
                  disabled={password.length < MIN_PASSWORD || password !== repeat}
                >
                  Save and sign in
                </Button>
              </form>
            </>
          )}
        </div>
      </div>
    </div>
  )
}
