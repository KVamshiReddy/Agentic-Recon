import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { LogIn } from 'lucide-react'
import { Button, ErrorBox, Field, Input, Spinner } from '../components/ui'
import { ThemeToggle } from '../components/Layout'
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
    <div className="flex min-h-full flex-col items-center justify-center bg-plane px-4 py-12">
      <div className="w-full max-w-sm">
        <div className="mb-6 flex flex-col items-center gap-3 text-center">
          <img src="/favicon.svg" alt="" className="size-10" />
          <h1 className="text-xl font-semibold">Sign in to Agentic Recon</h1>
        </div>

        {auth.state.status === 'disabled' ? (
          <div className="rounded-xl border border-line bg-surface p-6 text-sm leading-relaxed">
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
          <form onSubmit={submit} className="space-y-4 rounded-xl border border-line bg-surface p-6">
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
              className="w-full justify-center"
              busy={auth.signingIn}
              disabled={username.trim() === '' || password === ''}
              icon={<LogIn className="size-4" aria-hidden />}
            >
              Sign in
            </Button>
          </form>
        )}

        <div className="mt-6 flex justify-center">
          <ThemeToggle />
        </div>
      </div>
    </div>
  )
}
