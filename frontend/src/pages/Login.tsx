import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { Button, ErrorBox, Field, Input, Spinner } from '../components/ui'
import { Brand, TwoSides } from '../components/art'
import { useAuth } from '../state/auth'
import { ApiError, UNREACHABLE } from '../api/client'

/** Only follow `next` to a page inside this app, never to another site. */
function safeNext(next: string | null): string {
  if (next && next.startsWith('/') && !next.startsWith('//')) {
    return next
  }
  return '/dashboard'
}

export function LoginPage() {
  const auth = useAuth()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const next = safeNext(params.get('next'))

  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<unknown>(null)

  if (auth.checking) {
    return <Spinner label="Checking sign-in" />
  }
  if (auth.state === undefined) {
    return (
      <div className="mx-auto max-w-sm px-4 py-12">
        <ErrorBox error={new ApiError(0, UNREACHABLE)} />
      </div>
    )
  }
  if (auth.state.status === 'signed-in') {
    return <Navigate to={next} replace />
  }

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await auth.signIn(username.trim(), password)
      navigate(next, { replace: true })
    } catch (err) {
      setError(err)
      setPassword('')
    }
  }

  return (
    <div className="grid min-h-full max-lg:grid-rows-[auto_1fr] lg:grid-cols-2">
      <Artwork />
      <div className="flex flex-col items-center px-4 py-10 lg:justify-center">
      <div className="page-in w-full max-w-md">
        <h1 className="display text-[28px] leading-tight font-semibold sm:text-[34px]">Sign in</h1>
        <p className="mt-1.5 mb-6 text-ink-2">See today’s breaks and approve fixes.</p>

        {auth.state.status === 'disabled' ? (
          <div className="rounded-lg border border-line bg-surface p-6 text-sm leading-relaxed">
            <p className="font-medium">Sign-in isn’t switched on yet.</p>
            <p className="mt-2 text-ink-2">
              The backend has no sign-in endpoints, so everyone uses the app without an account. See{' '}
              <code className="font-mono">frontend/AUTH.md</code> for what the backend needs to provide.
            </p>
            <Link to="/dashboard" className="mt-4 inline-block font-medium text-accent-text hover:underline">
              Go to the dashboard
            </Link>
          </div>
        ) : (
          <form onSubmit={submit} className="space-y-4 rounded-lg border border-line bg-surface p-5 sm:p-8">
            <Field label="Username">
              <Input
                autoFocus
                autoComplete="username"
                value={username}
                maxLength={100}
                onChange={(e) => setUsername(e.target.value)}
              />
            </Field>
            <Field label="Password">
              <Input
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </Field>
            {error !== null && <ErrorBox error={error} />}
            <Button
              type="submit"
              variant="primary"
              className="w-full"
              busy={auth.signingIn}
              disabled={username.trim() === '' || password === ''}
            >
              Sign in
            </Button>
            <Link to="/forgot" className="inline-block text-sm font-medium text-accent-text hover:underline">
              Forgot password?
            </Link>
          </form>
        )}
      </div>
      </div>
    </div>
  )
}

/** The dark half of the page: the two sides, drifting apart and lining up again. */
export function Artwork() {
  return (
    <aside className="relative flex flex-col justify-between gap-6 overflow-hidden bg-[#2a090f] p-5 text-white sm:p-8 lg:p-12">
      <Link to="/" className="group w-fit" aria-label="Agentic Recon: home page">
        <Brand onDark />
      </Link>
      <TwoSides onDark className="mx-auto w-full max-w-2xl max-lg:absolute max-lg:inset-y-0 max-lg:right-0 max-lg:w-3/5 max-lg:opacity-40" />
      <p className="display text-2xl leading-tight font-semibold max-lg:relative max-sm:text-xl lg:text-[40px]">
        Every share,
        <br />
        accounted for.
      </p>
    </aside>
  )
}
