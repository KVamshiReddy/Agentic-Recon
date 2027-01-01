import { useState } from 'react'
import { Copy, Send } from 'lucide-react'
import type { Invite, PersonStatus } from '../api/client'
import { Button, ErrorBox, Field, Input } from './ui'

const STATUS_TEXT: Record<PersonStatus, string> = {
  ACTIVE: 'Active',
  INVITED: 'Invited, hasn’t joined yet',
  INVITE_EXPIRED: 'Link expired, send a new one',
  DISABLED: 'Disabled',
}

/** Whether someone has joined, in words. */
export function PersonStatusText({ status }: { status: PersonStatus }) {
  let color = 'text-ink-2'
  if (status === 'ACTIVE') color = 'text-good-text'
  if (status === 'INVITE_EXPIRED') color = 'text-critical'
  return <span className={`text-xs ${color}`}>{STATUS_TEXT[status]}</span>
}

/** Asks where to send someone's link. Their email is filled in when we know it. */
export function SendLinkForm({
  username,
  email: knownEmail,
  busy,
  error,
  onSend,
  onCancel,
}: {
  username: string
  email: string | null | undefined
  busy: boolean
  error: unknown
  onSend: (email: string) => void
  onCancel: () => void
}) {
  const [email, setEmail] = useState(knownEmail ?? '')
  return (
    <form
      className="space-y-3"
      onSubmit={(e) => {
        e.preventDefault()
        onSend(email.trim())
      }}
    >
      <div className="flex flex-wrap items-end gap-3">
        <Field label={`Email for ${username}`}>
          <Input autoFocus type="email" value={email} maxLength={254} onChange={(e) => setEmail(e.target.value)} className="w-72 max-w-full" />
        </Field>
        <Button type="submit" variant="primary" icon={<Send className="size-4" aria-hidden />} busy={busy} disabled={!email.trim()}>
          Send link
        </Button>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
      <p className="text-xs whitespace-normal text-ink-2">
        They get a link to choose a password. It works once, for 3 days, and replaces any earlier link.
      </p>
      {error !== null && <ErrorBox error={error} />}
    </form>
  )
}

/** Shown when the email did not go out: the link, to pass on by hand. */
export function LinkToPassOn({ invite, onDone }: { invite: Invite; onDone: () => void }) {
  const [copied, setCopied] = useState(false)
  const link = `${location.origin}/join#${invite.token}`

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(link)
      setCopied(true)
    } catch {
      setCopied(false)
    }
  }

  return (
    <div role="status" className="rise rounded-lg border border-accent p-4 text-sm whitespace-normal">
      <div className="font-medium">
        {invite.problem} Send this link to {invite.username} yourself.
      </div>
      <p className="mt-1 text-ink-2">
        They choose their own password with it. It works once, for 3 days, and is shown only now. Anyone with the link
        can use it, so send it privately.
      </p>
      <code className="mt-3 block rounded-md bg-wash p-3 font-mono text-xs break-all">{link}</code>
      <div className="mt-3 flex gap-2">
        <Button variant="primary" icon={<Copy className="size-4" aria-hidden />} onClick={() => void copy()}>
          {copied ? 'Copied' : 'Copy link'}
        </Button>
        <Button variant="ghost" onClick={onDone}>
          Done
        </Button>
      </div>
    </div>
  )
}
