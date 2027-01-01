import { useState } from 'react'
import { Copy, KeyRound, Save, ShieldOff, UserPlus } from 'lucide-react'
import type { ApiKeyInfo, Invite, Role, UserAccount } from '../api/client'
import {
  useApiKeys,
  useChangeEmail,
  useChangePassword,
  useCreateApiKey,
  useCreateUser,
  useInviteUser,
  useRevokeApiKey,
  useSetUserPassword,
  useUpdateUser,
  useUsers,
} from '../api/hooks'
import { HowToRead } from '../components/help'
import { LinkToPassOn, PersonStatusText, SendLinkForm } from '../components/invite'
import { Button, Card, Checkbox, Empty, ErrorBox, Field, Input, PageHeader, Select, Spinner, Table, Td, Th } from '../components/ui'
import { dateTime } from '../lib/format'
import { useAuth } from '../state/auth'

const MIN_PASSWORD = 12

const ROLE_TEXT: Record<Role, string> = {
  ADMIN: 'Admin: everything, plus the profile, people and API keys',
  OPERATOR: 'Operator: record, load, run, and work breaks',
  AGENT: 'Agent: read, add notes, review and escalate; never close',
}

export function AccountPage() {
  const { isAdmin } = useAuth()
  return (
    <>
      <PageHeader title="Account & access" subtitle="Your password, the people of your company, and keys for agents." />
      <HowToRead>
        <p>
          Everyone signs in with their own username, and the audit trail records it for everything they do. An{' '}
          <strong>admin</strong> can also change the profile and manage the people and API keys below.
        </p>
        <p>
          <strong>Agents</strong> and other programs don't sign in. They send an API key with every request. An agent
          key can read everything, add notes, and put breaks under review or escalate them, but it can never close a
          break: a person makes the final call.
        </p>
      </HowToRead>
      <div className="space-y-6">
        <YourAccount />
        {isAdmin && <People />}
        {isAdmin && <ApiKeys />}
      </div>
    </>
  )
}

// ---------------------------------------------------------------- your account

function YourAccount() {
  const { user } = useAuth()
  const change = useChangePassword()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [repeat, setRepeat] = useState('')
  if (!user) return null

  let problem: string | null = null
  if (next && next.length < MIN_PASSWORD) problem = `At least ${MIN_PASSWORD} characters`
  else if (repeat && next !== repeat) problem = 'The two new passwords differ'

  const submit = () => {
    change.mutate(
      { currentPassword: current, newPassword: next },
      {
        onSuccess: () => {
          setCurrent('')
          setNext('')
          setRepeat('')
        },
      },
    )
  }

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <Card title="You">
        <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-2 text-sm">
          <dt className="text-ink-2">Name</dt>
          <dd>{user.displayName}</dd>
          <dt className="text-ink-2">Username</dt>
          <dd className="font-mono text-[13px]">{user.username}</dd>
          <dt className="text-ink-2">Company</dt>
          <dd>
            {user.company.name} <span className="text-ink-2">({user.company.code})</span>
          </dd>
          <dt className="text-ink-2">Access</dt>
          <dd>{user.roles.join(', ')}</dd>
          <dt className="text-ink-2">Email</dt>
          <dd className="min-w-0 break-words">{user.email ?? <span className="text-ink-2">None. Add one, or “Forgot password?” can’t reach you.</span>}</dd>
        </dl>
        <ChangeEmail email={user.email} />
      </Card>
      <Card title="Change your password" subtitle={`At least ${MIN_PASSWORD} characters. A few unrelated words work well.`}>
        <form
          className="space-y-3"
          onSubmit={(e) => {
            e.preventDefault()
            submit()
          }}
        >
          <Field label="Current password">
            <Input type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} />
          </Field>
          <Field label="New password">
            <Input type="password" autoComplete="new-password" value={next} onChange={(e) => setNext(e.target.value)} />
          </Field>
          <Field label="New password again" hint={problem ?? undefined}>
            <Input type="password" autoComplete="new-password" value={repeat} onChange={(e) => setRepeat(e.target.value)} />
          </Field>
          {change.error && <ErrorBox error={change.error} />}
          <Button
            type="submit"
            variant="primary"
            icon={<Save className="size-4" aria-hidden />}
            busy={change.isPending}
            disabled={!current || !next || next !== repeat || next.length < MIN_PASSWORD}
          >
            Change password
          </Button>
        </form>
      </Card>
    </div>
  )
}

/** Needs the password, because whoever gets the links can choose a new one. */
function ChangeEmail({ email: current }: { email: string | null | undefined }) {
  const change = useChangeEmail()
  const [open, setOpen] = useState(false)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')

  if (!open) {
    return (
      <Button size="sm" className="mt-4" onClick={() => setOpen(true)}>
        {current ? 'Change email' : 'Add email'}
      </Button>
    )
  }
  return (
    <form
      className="mt-4 space-y-3 border-t border-line pt-4"
      onSubmit={(e) => {
        e.preventDefault()
        change.mutate(
          { email: email.trim(), currentPassword: password },
          {
            onSuccess: () => {
              setEmail('')
              setPassword('')
              setOpen(false)
            },
          },
        )
      }}
    >
      <Field label="New email">
        <Input autoFocus type="email" autoComplete="email" value={email} maxLength={254} onChange={(e) => setEmail(e.target.value)} />
      </Field>
      <Field label="Your password" hint="To make sure it’s you.">
        <Input type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
      </Field>
      {change.error && <ErrorBox error={change.error} />}
      <div className="flex gap-2">
        <Button type="submit" variant="primary" busy={change.isPending} disabled={!email.trim() || !password}>
          Save email
        </Button>
        <Button variant="ghost" onClick={() => setOpen(false)}>
          Cancel
        </Button>
      </div>
    </form>
  )
}

// ---------------------------------------------------------------- people

function People() {
  const users = useUsers(true)
  return (
    <Card title="People" subtitle="Everyone who can sign in to your company. Usernames cannot be changed.">
      <div className="space-y-6">
        {users.isPending && <Spinner />}
        {users.error && <ErrorBox error={users.error} onRetry={() => void users.refetch()} />}
        {users.data && (
          <Table>
            <thead>
              <tr>
                <Th>Username</Th>
                <Th>Name</Th>
                <Th>Role</Th>
                <Th>Can sign in</Th>
                <Th>Added</Th>
                <Th />
              </tr>
            </thead>
            <tbody>
              {users.data.map((u) => (
                <PersonRow key={u.username} person={u} />
              ))}
            </tbody>
          </Table>
        )}
        <AddPerson />
      </div>
    </Card>
  )
}

function PersonRow({ person }: { person: UserAccount }) {
  const { user } = useAuth()
  const update = useUpdateUser()
  const setPassword = useSetUserPassword()
  const [displayName, setDisplayName] = useState(person.displayName)
  const [role, setRole] = useState<Role>(person.role)
  const [enabled, setEnabled] = useState(person.enabled)
  const [newPassword, setNewPassword] = useState<string | null>(null)
  const invite = useInviteUser()
  const [sending, setSending] = useState(false)
  const [toPassOn, setToPassOn] = useState<Invite | null>(null)

  const isMe = user?.username === person.username
  const changed = displayName.trim() !== person.displayName || role !== person.role || enabled !== person.enabled

  return (
    <>
      <tr>
        <Td numeric>
          {person.username}
          {person.platformAdmin && <span className="ml-2 text-xs text-ink-2">platform admin</span>}
          <div className="font-sans">
            {person.email && <div className="text-xs text-ink-2">{person.email}</div>}
            <PersonStatusText status={person.status} />
          </div>
        </Td>
        <Td>
          <Input value={displayName} maxLength={200} onChange={(e) => setDisplayName(e.target.value)} aria-label="Name" className="h-8 w-44 min-w-36" />
        </Td>
        <Td>
          <Select value={role} onChange={(e) => setRole(e.target.value as Role)} aria-label="Role" className="h-8 w-36 min-w-28" disabled={isMe}>
            <option value="OPERATOR">Operator</option>
            <option value="ADMIN">Admin</option>
          </Select>
        </Td>
        <Td>
          {isMe ? (
            <span className="text-xs text-ink-2">You</span>
          ) : (
            <Checkbox checked={enabled} onChange={setEnabled} label={enabled ? 'Yes' : 'No'} />
          )}
        </Td>
        <Td>{dateTime(person.createdAt)}</Td>
        <Td align="right">
          <div className="flex justify-end gap-2">
            <Button
              size="sm"
              variant="primary"
              disabled={!changed || !displayName.trim()}
              busy={update.isPending}
              onClick={() => update.mutate({ username: person.username, displayName: displayName.trim(), role, enabled })}
            >
              Save
            </Button>
            {!isMe && person.enabled && (
              <Button size="sm" onClick={() => setSending(!sending)}>
                Send link
              </Button>
            )}
            <Button size="sm" onClick={() => setNewPassword(newPassword === null ? '' : null)}>
              Set password
            </Button>
          </div>
        </Td>
      </tr>
      {sending && (
        <tr>
          <td colSpan={6} className="border-b border-line bg-wash px-4 py-3">
            <SendLinkForm
              username={person.username}
              email={person.email}
              busy={invite.isPending}
              error={invite.error}
              onCancel={() => setSending(false)}
              onSend={(email) =>
                invite.mutate(
                  { username: person.username, email },
                  {
                    onSuccess: (result) => {
                      setSending(false)
                      setToPassOn(result.emailed ? null : result)
                    },
                  },
                )
              }
            />
          </td>
        </tr>
      )}
      {toPassOn && (
        <tr>
          <td colSpan={6} className="border-b border-line px-4 py-3">
            <LinkToPassOn invite={toPassOn} onDone={() => setToPassOn(null)} />
          </td>
        </tr>
      )}
      {newPassword !== null && (
        <tr>
          <td colSpan={6} className="border-b border-line bg-wash px-4 py-3">
            <div className="flex flex-wrap items-end gap-3">
              <Field label={`New password for ${person.username}`} hint={`At least ${MIN_PASSWORD} characters. Tell them to change it after signing in.`}>
                <Input type="password" autoComplete="new-password" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} className="w-64" />
              </Field>
              <Button
                variant="primary"
                disabled={newPassword.length < MIN_PASSWORD}
                busy={setPassword.isPending}
                onClick={() =>
                  setPassword.mutate(
                    { username: person.username, password: newPassword },
                    { onSuccess: () => setNewPassword(null) },
                  )
                }
              >
                Set password
              </Button>
              <Button variant="ghost" onClick={() => setNewPassword(null)}>
                Cancel
              </Button>
            </div>
          </td>
        </tr>
      )}
    </>
  )
}

function AddPerson() {
  const create = useCreateUser()
  const [username, setUsername] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<Role>('OPERATOR')
  const [toPassOn, setToPassOn] = useState<Invite | null>(null)

  const ready = username.trim().length >= 3 && displayName.trim() && email.trim()

  return (
    <div className="space-y-4">
      <form
        className="rounded-lg border border-line p-4"
        onSubmit={(e) => {
          e.preventDefault()
          create.mutate(
            { username: username.trim(), displayName: displayName.trim(), email: email.trim(), role },
            {
              onSuccess: (created) => {
                setToPassOn(created.invite && !created.invite.emailed ? created.invite : null)
                setUsername('')
                setDisplayName('')
                setEmail('')
                setRole('OPERATOR')
              },
            },
          )
        }}
      >
        <div className="mb-3 text-sm font-medium">Add a person</div>
        <div className="grid gap-3 md:grid-cols-4">
          <Field label="Username" hint="Lower-case letters, digits, . - _">
            <Input value={username} maxLength={100} autoComplete="off" onChange={(e) => setUsername(e.target.value)} />
          </Field>
          <Field label="Name">
            <Input value={displayName} maxLength={200} onChange={(e) => setDisplayName(e.target.value)} />
          </Field>
          <Field label="Email" hint="They get a link to choose their password">
            <Input type="email" autoComplete="off" value={email} maxLength={254} onChange={(e) => setEmail(e.target.value)} />
          </Field>
          <Field label="Role" hint={ROLE_TEXT[role]}>
            <Select value={role} onChange={(e) => setRole(e.target.value as Role)}>
              <option value="OPERATOR">Operator</option>
              <option value="ADMIN">Admin</option>
            </Select>
          </Field>
        </div>
        {create.error && <div className="mt-3"><ErrorBox error={create.error} /></div>}
        <Button type="submit" variant="primary" className="mt-3" icon={<UserPlus className="size-4" aria-hidden />} busy={create.isPending} disabled={!ready}>
          Add person
        </Button>
      </form>
      {toPassOn && <LinkToPassOn invite={toPassOn} onDone={() => setToPassOn(null)} />}
    </div>
  )
}

// ---------------------------------------------------------------- API keys

function ApiKeys() {
  const keys = useApiKeys(true)
  const revoke = useRevokeApiKey()

  return (
    <Card
      title="API keys"
      subtitle="For agents and other programs. Each key acts for your company only, and the audit trail shows its name."
    >
      <div className="space-y-6">
        {keys.isPending && <Spinner />}
        {keys.error && <ErrorBox error={keys.error} onRetry={() => void keys.refetch()} />}
        {keys.data && keys.data.length === 0 && (
          <Empty title="No API keys yet" icon={<KeyRound className="size-5" />}>
            Create one below for each agent or program, so you can revoke them one at a time.
          </Empty>
        )}
        {keys.data && keys.data.length > 0 && (
          <Table>
            <thead>
              <tr>
                <Th>Name</Th>
                <Th>Key starts with</Th>
                <Th>Role</Th>
                <Th>Created</Th>
                <Th>Last used</Th>
                <Th>Status</Th>
                <Th />
              </tr>
            </thead>
            <tbody>
              {keys.data.map((k: ApiKeyInfo) => (
                <tr key={k.id}>
                  <Td>{k.name}</Td>
                  <Td numeric>{k.keyPrefix}…</Td>
                  <Td>{k.role === 'AGENT' ? 'Agent' : 'Operator'}</Td>
                  <Td>
                    {dateTime(k.createdAt)} <span className="text-ink-2">by {k.createdBy}</span>
                  </Td>
                  <Td>{dateTime(k.lastUsedAt)}</Td>
                  <Td>{k.active ? 'Active' : <span className="text-ink-2">Revoked {dateTime(k.revokedAt)}</span>}</Td>
                  <Td align="right">
                    {k.active && (
                      <Button
                        size="sm"
                        variant="danger"
                        icon={<ShieldOff className="size-4" aria-hidden />}
                        busy={revoke.isPending && revoke.variables?.id === k.id}
                        onClick={() => {
                          if (confirm(`Revoke "${k.name}"? Programs using it stop working at once. This cannot be undone.`)) {
                            revoke.mutate({ id: k.id })
                          }
                        }}
                      >
                        Revoke
                      </Button>
                    )}
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
        <CreateApiKey />
      </div>
    </Card>
  )
}

function CreateApiKey() {
  const create = useCreateApiKey()
  const [name, setName] = useState('')
  const [role, setRole] = useState<Role>('AGENT')
  const [shown, setShown] = useState<{ name: string; key: string } | null>(null)

  return (
    <div className="space-y-4">
      <form
        className="rounded-lg border border-line p-4"
        onSubmit={(e) => {
          e.preventDefault()
          create.mutate(
            { name: name.trim(), role },
            {
              onSuccess: (created) => {
                setShown({ name: created.apiKey.name, key: created.key })
                setName('')
                setRole('AGENT')
              },
            },
          )
        }}
      >
        <div className="mb-3 text-sm font-medium">Create a key</div>
        <div className="grid gap-3 md:grid-cols-2">
          <Field label="Name" hint='What uses it, e.g. "triage-agent". Shown in the audit trail as apikey:name.'>
            <Input value={name} maxLength={100} onChange={(e) => setName(e.target.value)} />
          </Field>
          <Field label="Role" hint={ROLE_TEXT[role]}>
            <Select value={role} onChange={(e) => setRole(e.target.value as Role)}>
              <option value="AGENT">Agent</option>
              <option value="OPERATOR">Operator (for automated feeds)</option>
            </Select>
          </Field>
        </div>
        {create.error && <div className="mt-3"><ErrorBox error={create.error} /></div>}
        <Button type="submit" variant="primary" className="mt-3" icon={<KeyRound className="size-4" aria-hidden />} busy={create.isPending} disabled={!name.trim()}>
          Create key
        </Button>
      </form>

      {shown && <NewKey name={shown.name} apiKey={shown.key} onDone={() => setShown(null)} />}
    </div>
  )
}

/** The new key, shown this once, with how to use it. */
function NewKey({ name, apiKey, onDone }: { name: string; apiKey: string; onDone: () => void }) {
  const [copied, setCopied] = useState(false)
  const example = `curl -H "Authorization: Bearer ${apiKey}" ${location.origin}/api/breaks?open=true`

  const copy = async () => {
    await navigator.clipboard.writeText(apiKey)
    setCopied(true)
  }

  return (
    <div role="alert" className="space-y-3 rounded-lg border border-[var(--warning)] bg-[color-mix(in_srgb,var(--warning)_10%,transparent)] p-4 text-sm">
      <div className="font-medium">Copy the key for "{name}" now. It is not shown again.</div>
      <div className="flex flex-wrap items-center gap-2">
        <code className="rounded bg-surface px-2 py-1 font-mono text-[13px] break-all">{apiKey}</code>
        <Button size="sm" icon={<Copy className="size-4" aria-hidden />} onClick={() => void copy()}>
          {copied ? 'Copied' : 'Copy'}
        </Button>
      </div>
      <div>
        <div className="mb-1 text-xs text-ink-2">The program sends it with every request, for example:</div>
        <code className="block rounded bg-surface px-2 py-1 font-mono text-[12px] break-all">{example}</code>
      </div>
      <div className="text-xs text-ink-2">
        Keep it in the program's secret settings, never in code. Lost it? Revoke it and create a new one.
      </div>
      <Button size="sm" onClick={onDone}>
        I've stored it
      </Button>
    </div>
  )
}
