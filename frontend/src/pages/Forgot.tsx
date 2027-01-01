import { useState } from 'react'
import { Link } from 'react-router'
import { useMutation } from '@tanstack/react-query'
import { api, unwrapEmpty } from '../api/client'
import { Button, ErrorBox, Field, Input } from '../components/ui'
import { Artwork } from './Login'

/** Asks for a link to choose a new password. Never says whether the account exists. */
export function ForgotPage() {
  const [username, setUsername] = useState('')
  const ask = useMutation({
    mutationFn: () => unwrapEmpty(api.POST('/api/auth/forgot', { body: { username: username.trim() } })),
  })

  return (
    <div className="grid min-h-full max-lg:grid-rows-[auto_1fr] lg:grid-cols-2">
      <Artwork />
      <div className="flex flex-col items-center px-4 py-10 lg:justify-center">
        <div className="page-in w-full max-w-md">
          <h1 className="display text-[28px] leading-tight font-semibold sm:text-[34px]">Forgot your password?</h1>
          {ask.isSuccess ? (
            <div role="status" className="mt-4 space-y-3 text-ink-2">
              <p>
                If this account has an email address, a link to choose a new password is on its way. It works for an hour.
              </p>
              <p>Nothing after a few minutes? Look in your spam folder, or ask an admin of your company.</p>
            </div>
          ) : (
            <>
              <p className="mt-1.5 mb-6 text-ink-2">We’ll email you a link to choose a new one.</p>
              <form
                className="space-y-4 rounded-lg border border-line bg-surface p-5 sm:p-8"
                onSubmit={(e) => {
                  e.preventDefault()
                  ask.mutate()
                }}
              >
                <Field label="Username">
                  <Input autoFocus autoComplete="username" value={username} maxLength={100} onChange={(e) => setUsername(e.target.value)} />
                </Field>
                {ask.error && <ErrorBox error={ask.error} />}
                <Button type="submit" variant="primary" className="w-full" busy={ask.isPending} disabled={!username.trim()}>
                  Send me a link
                </Button>
              </form>
            </>
          )}
          <Link to="/login" className="mt-6 inline-block text-sm font-medium text-accent-text hover:underline">
            Back to sign in
          </Link>
        </div>
      </div>
    </div>
  )
}
