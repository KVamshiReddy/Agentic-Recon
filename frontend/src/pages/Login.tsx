import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { LogIn } from 'lucide-react'
import { Button, ErrorBox, Field, Input, Spinner } from '../components/ui'
import { Wordmark } from '../components/Layout'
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
    <div className="grid min-h-full lg:grid-cols-[1.15fr_1fr]">
      <LedgerSheet />
      <div className="flex flex-col items-center justify-center px-4 py-12">
      <div className="page-in w-full max-w-sm">
        <div className="mb-7">
          <div className="flex items-center gap-3">
            <img src="/favicon.svg" alt="" className="size-9" />
            <Wordmark className="text-[24px]" />
          </div>
          <h1 className="display mt-6 text-[2.1rem] leading-tight font-[450]">Sign in</h1>
          <p className="mt-1 text-sm text-ink-2">Pick up today’s breaks where you left them.</p>
        </div>

        {auth.state.status === 'disabled' ? (
          <div className="rounded-lg border border-line bg-surface p-6 text-sm leading-relaxed shadow-paper">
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
          <form onSubmit={submit} className="space-y-4 rounded-lg border border-line bg-surface p-6 shadow-paper">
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
      </div>
      </div>
    </div>
  )
}

/** One ledger line: the symbol, our figure (dropped digits struck), theirs. */
const SHEET_LINES = [
  { symbol: 'AAPL', kept: '13.19', dropped: '41409', settled: '13.19', ok: true },
  { symbol: 'AMZN', kept: '21.47', dropped: '16068', settled: '21.52', ok: false },
  { symbol: 'MSFT', kept: '8.04', dropped: '99812', settled: '8.04', ok: true },
  { symbol: 'NVDA', kept: '42.11', dropped: '00375', settled: '42.11', ok: true },
  { symbol: 'GOOGL', kept: '31.60', dropped: '76020', settled: '32.61', ok: false },
]

/**
 * The left half of the sign-in page: a ledger page whose lines write
 * themselves in, showing the whole idea of the app in five rows.
 */
function LedgerSheet() {
  return (
    <aside
      aria-hidden
      className="relative hidden overflow-hidden border-r border-line bg-[color-mix(in_srgb,var(--surface)_55%,transparent)] lg:flex lg:flex-col lg:justify-center"
    >
      <div className="relative mx-auto w-full max-w-xl px-20 py-16">
        <p className="ledger-label rise">Daily reconciliation · T+1</p>
        <p className="display rise mt-4 text-[3.4rem] leading-[1.02] font-[400]" style={{ animationDelay: '80ms' }}>
          Every share,
          <br />
          <span className="display-italic text-critical-text">accounted for.</span>
        </p>
        <p className="rise mt-5 max-w-md text-[15px] leading-relaxed text-ink-2" style={{ animationDelay: '160ms' }}>
          Our ledger counts fractions to ten places. The clearing house settles to two. Rounding is closed for you; the
          rest is waiting for a person.
        </p>

        <div className="ruled mt-10 font-mono text-[13.5px]">
          <div className="grid grid-cols-[4.5rem_1fr_5rem_4.5rem] items-end gap-3 pb-1 leading-8 ledger-label">
            <span>Symbol</span>
            <span className="text-right">Our ledger</span>
            <span className="text-right">Settled</span>
            <span className="text-right">Result</span>
          </div>
          {SHEET_LINES.map((line, i) => (
            <div
              key={line.symbol}
              className="write grid grid-cols-[4.5rem_1fr_5rem_4.5rem] items-center gap-3 leading-8"
              style={{ animationDelay: `${450 + i * 260}ms` }}
            >
              <span className="font-semibold">{line.symbol}</span>
              <span className="num text-right">
                {line.kept}
                <span className="dropped-digits text-ink-2">
                  <span>{line.dropped}</span>
                </span>
              </span>
              <span className="num text-right">{line.settled}</span>
              <span className="text-right">
                {line.ok ? (
                  <span className="text-good-text">✓ round</span>
                ) : (
                  <span
                    className="stamp inline-block rounded-[3px] border-[1.5px] border-critical/80 px-1 text-[10px] font-semibold tracking-[0.1em] text-critical-text uppercase"
                    style={{ ['--stamp-delay' as string]: `${900 + i * 260}ms` }}
                  >
                    Break
                  </span>
                )}
              </span>
            </div>
          ))}
        </div>
      </div>
    </aside>
  )
}
