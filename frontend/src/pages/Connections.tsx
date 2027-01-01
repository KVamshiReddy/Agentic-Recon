import { useState } from 'react'
import { CircleAlert, CircleCheck, Send, Unplug } from 'lucide-react'
import type { Connections } from '../api/client'
import { useConnections, useConnectSlack, useDisconnectSlack, useSwitchAi, useTestSlack } from '../api/hooks'
import { HowToRead } from '../components/help'
import { Button, Card, Checkbox, ErrorBox, Field, Input, PageHeader, Spinner } from '../components/ui'
import { dateTime } from '../lib/format'
import { useAuth } from '../state/auth'

/** What the company is connected to: its Slack channel, and whether the AI may read its breaks. */
export function ConnectionsPage() {
  const { isAdmin } = useAuth()
  const connections = useConnections(isAdmin)

  if (!isAdmin) {
    return (
      <>
        <PageHeader title="Connections" />
        <p className="text-sm text-ink-2">Only an admin of your company can see and change its connections.</p>
      </>
    )
  }

  return (
    <>
      <PageHeader title="Connections" subtitle="Where your company’s alerts go, and whether the AI may help." />
      <HowToRead>
        <p>
          <strong>Slack:</strong> in Slack, create an app with an <em>incoming webhook</em> for the channel you want, then
          paste its address here. It is stored encrypted and never shown again.
        </p>
        <p>
          <strong>AI:</strong> it suggests why a break happened and which columns of a settlement file to use. It never
          closes a break or changes the ledger. Switched off, everything else works the same.
        </p>
      </HowToRead>
      {connections.isPending && <Spinner />}
      {connections.error && <ErrorBox error={connections.error} onRetry={() => void connections.refetch()} />}
      {connections.data && (
        <div className="space-y-6">
          <div className="grid items-start gap-6 lg:grid-cols-2">
            <SlackCard connections={connections.data} />
            <AiCard connections={connections.data} />
          </div>
          {connections.data.server && <ServerCard server={connections.data.server} />}
        </div>
      )}
    </>
  )
}

function State({ on, children }: { on: boolean; children: string }) {
  return (
    <p className={`flex items-center gap-2 text-sm font-medium ${on ? 'text-good-text' : 'text-ink-2'}`}>
      {on ? <CircleCheck className="size-4" aria-hidden /> : <CircleAlert className="size-4" aria-hidden />}
      {children}
    </p>
  )
}

function SlackCard({ connections }: { connections: Connections }) {
  const connect = useConnectSlack()
  const test = useTestSlack()
  const disconnect = useDisconnectSlack()
  const [address, setAddress] = useState('')
  const [replacing, setReplacing] = useState(false)
  const connected = connections.slackConnected

  return (
    <Card title="Slack" subtitle="Failed runs, serious breaks and ageing breaks are posted to your channel.">
      <div className="space-y-4">
        {connected ? (
          <div>
            <State on>Connected</State>
            <p className="mt-1 text-xs text-ink-2">
              {dateTime(connections.slackSetAt)} by {connections.slackSetBy}
            </p>
          </div>
        ) : (
          <State on={false}>Not connected</State>
        )}

        {connections.slackProblem && (
          <div role="alert" className="rounded-md border border-line border-l-[3px] border-l-critical p-3 text-sm">
            The last message didn’t arrive: {connections.slackProblem}. Alerts wait and are tried again.
          </div>
        )}

        {!connections.slackAvailable && (
          <p className="text-sm text-ink-2">
            This server can’t store a Slack address safely yet. Whoever runs it needs to set{' '}
            <code className="font-mono text-xs">SECRETS_KEY</code>.
          </p>
        )}

        {connections.slackAvailable && (!connected || replacing) && (
          <form
            className="space-y-3"
            onSubmit={(e) => {
              e.preventDefault()
              connect.mutate(
                { webhookUrl: address.trim() },
                {
                  onSuccess: () => {
                    setAddress('')
                    setReplacing(false)
                  },
                },
              )
            }}
          >
            <Field label="Webhook address" hint="Starts with https://hooks.slack.com/services/. We post a hello there to check it.">
              <Input
                type="password"
                autoComplete="off"
                spellCheck={false}
                value={address}
                onChange={(e) => setAddress(e.target.value)}
              />
            </Field>
            {connect.error && <ErrorBox error={connect.error} />}
            <div className="flex gap-2">
              <Button type="submit" variant="primary" busy={connect.isPending} disabled={!address.trim()}>
                Connect Slack
              </Button>
              {replacing && (
                <Button variant="ghost" onClick={() => setReplacing(false)}>
                  Cancel
                </Button>
              )}
            </div>
          </form>
        )}

        {connected && !replacing && (
          <div className="flex flex-wrap gap-2">
            <Button icon={<Send className="size-4" aria-hidden />} busy={test.isPending} onClick={() => test.mutate(undefined)}>
              Send test
            </Button>
            {connections.slackAvailable && <Button onClick={() => setReplacing(true)}>Use another address</Button>}
            <Button
              variant="danger"
              icon={<Unplug className="size-4" aria-hidden />}
              busy={disconnect.isPending}
              onClick={() => {
                if (confirm('Disconnect Slack? Alerts then go to the server log only.')) disconnect.mutate(undefined)
              }}
            >
              Disconnect
            </Button>
          </div>
        )}
      </div>
    </Card>
  )
}

function AiCard({ connections }: { connections: Connections }) {
  const change = useSwitchAi()
  const on = connections.aiOnServer && connections.aiAllowed
  return (
    <Card title="AI assistance" subtitle="Suggests causes for breaks and columns for settlement files. A person decides.">
      <div className="space-y-4">
        <State on={on}>{on ? 'On' : 'Off'}</State>
        {!connections.aiOnServer && (
          <p className="text-sm text-ink-2">AI isn’t set up on this server, so this switch has no effect yet.</p>
        )}
        <Checkbox
          checked={connections.aiAllowed}
          onChange={(enabled) => change.mutate({ enabled })}
          label="Let the AI read our breaks"
          hint="It gets a symbol’s figures and fills (Amazon Bedrock), never client ids or names."
        />
      </div>
    </Card>
  )
}

/** For the platform admin: what the server itself still needs. Names of settings, never their values. */
function ServerCard({ server }: { server: NonNullable<Connections['server']> }) {
  return (
    <Card title="This server" subtitle="Only you see this, as the platform admin. Change these in the server’s .env file, then restart.">
      <dl className="grid gap-4 sm:grid-cols-3">
        <ServerItem name="AI" missing={server.missingForAi} />
        <ServerItem name="Email" missing={server.missingForEmail} />
        <ServerItem name="Storing Slack addresses" missing={server.missingForSlack} />
      </dl>
    </Card>
  )
}

function ServerItem({ name, missing }: { name: string; missing: string[] }) {
  return (
    <div>
      <dt className="mb-1 text-xs font-medium text-ink-2">{name}</dt>
      <dd>
        <State on={missing.length === 0}>{missing.length === 0 ? 'Set up' : 'Not set up'}</State>
        {missing.length > 0 && (
          <p className="mt-1 text-xs text-ink-2">
            Missing: <code className="font-mono">{missing.join(', ')}</code>
          </p>
        )}
      </dd>
    </div>
  )
}
