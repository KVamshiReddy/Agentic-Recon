import { useEffect, useState } from 'react'
import { History, RotateCcw, Save } from 'lucide-react'
import type { AuditEntry, Profile, ProfileForm } from '../api/client'
import { useProfile, useProfileHistory, useUpdateProfile } from '../api/hooks'
import { HowToRead, Term } from '../components/help'
import { Button, Card, Checkbox, ErrorBox, Field, Input, PageHeader, Select, Spinner } from '../components/ui'
import type { RoundingRule } from '../lib/decimal'
import { dateTime } from '../lib/format'
import { ROUNDING_RULES, exampleTrade, placesText, roundingLabel, type Precision } from '../lib/precision'
import { useSession } from '../state/session'
import { useAuth } from '../state/auth'

const MAX_SCALE = 18

/** Ready-made settings for common kinds of firm. Picking one only fills the form. */
const PRESETS: { label: string; values: Omit<ProfileForm, 'name'> }[] = [
  {
    label: 'Fractional broker: 8 decimals vs 2 (default)',
    values: { ledgerScale: 8, settlementScale: 2, settlementRounding: 'HALF_UP', roundingThreshold: '0.005', criticalThreshold: '0.1', autoResolveEnabled: true },
  },
  {
    label: 'Broker keeping 6 decimals, clearer truncating to 2',
    values: { ledgerScale: 6, settlementScale: 2, settlementRounding: 'DOWN', roundingThreshold: '0.01', criticalThreshold: '0.5', autoResolveEnabled: true },
  },
  {
    label: 'Whole-share clearing: 4 decimals vs 0',
    values: { ledgerScale: 4, settlementScale: 0, settlementRounding: 'HALF_UP', roundingThreshold: '0.5', criticalThreshold: '2', autoResolveEnabled: true },
  },
  {
    label: 'Crypto: 18 decimals vs 8',
    values: { ledgerScale: 18, settlementScale: 8, settlementRounding: 'HALF_EVEN', roundingThreshold: '0.00000001', criticalThreshold: '0.0001', autoResolveEnabled: true },
  },
]

function formFrom(profile: Profile): ProfileForm {
  return {
    name: profile.name,
    ledgerScale: profile.ledgerScale,
    settlementScale: profile.settlementScale,
    settlementRounding: profile.settlementRounding,
    roundingThreshold: profile.roundingThreshold,
    criticalThreshold: profile.criticalThreshold,
    autoResolveEnabled: profile.autoResolveEnabled,
  }
}

function isScale(n: number): boolean {
  return Number.isInteger(n) && n >= 0 && n <= MAX_SCALE
}

export function ProfilePage() {
  const profile = useProfile()

  return (
    <>
      <PageHeader
        title="Profile"
        subtitle="How precise each side is, how the clearing house rounds, and when a difference counts as a problem."
      />
      <HowToRead id="profile">
        <p>
          Every firm keeps different precision. A fractional-share broker might keep 8 decimal places and settle at 2; a
          crypto venue might keep 18. These settings tell the engine how <em>your</em> firm works. They are the{' '}
          <Term k="profile">profile</Term>.
        </p>
        <p>
          A change applies from the next trade, settlement and run onwards. Data already recorded is kept exactly as it
          was, every change is recorded below with who made it, and each run remembers the settings it used.
        </p>
      </HowToRead>
      {profile.isPending && <Spinner />}
      {profile.error && <ErrorBox error={profile.error} onRetry={() => void profile.refetch()} />}
      {profile.data && (
        <div className="grid gap-6 lg:grid-cols-[1.4fr_1fr]">
          <ProfileEditor profile={profile.data} />
          <div className="space-y-6">
            <Current profile={profile.data} />
            <ChangeHistory />
          </div>
        </div>
      )}
    </>
  )
}

function ProfileEditor({ profile }: { profile: Profile }) {
  const { actor } = useSession()
  const { isAdmin } = useAuth()
  const save = useUpdateProfile()
  const [form, setForm] = useState<ProfileForm>(() => formFrom(profile))

  // Start again from the saved values whenever they change (after a save, or on another tab).
  useEffect(() => {
    setForm(formFrom(profile))
  }, [profile])

  const set = <K extends keyof ProfileForm>(key: K, value: ProfileForm[K]) => {
    setForm((f) => ({ ...f, [key]: value }))
  }

  const applyPreset = (index: number) => {
    const preset = PRESETS[index]
    if (!preset) return
    setForm((f) => ({ ...f, ...preset.values }))
  }

  const scalesValid = isScale(form.ledgerScale) && isScale(form.settlementScale)
  const changed = JSON.stringify(form) !== JSON.stringify(formFrom(profile))

  return (
    <Card
      title="Settings"
      subtitle={
        isAdmin
          ? `Saved changes are recorded in the audit log as ${actor}.`
          : 'Only an admin of your company can change these settings. You can try values and see the preview.'
      }
    >
      <div className="space-y-5">
        <Field label="Start from a common setup" hint="Fills the form below. Nothing is saved until you press Save.">
          <Select
            defaultValue=""
            onChange={(e) => {
              applyPreset(Number(e.target.value))
              e.target.value = ''
            }}
          >
            <option value="" disabled>Choose a preset…</option>
            {PRESETS.map((p, i) => (
              <option key={p.label} value={i}>{p.label}</option>
            ))}
          </Select>
        </Field>

        <Field label="Name">
          <Input value={form.name} maxLength={200} onChange={(e) => set('name', e.target.value)} />
        </Field>

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Our ledger keeps" hint={`0 to ${MAX_SCALE} decimal places. Trades with more are rejected.`}>
            <Input
              type="number"
              min={0}
              max={MAX_SCALE}
              value={form.ledgerScale}
              onChange={(e) => set('ledgerScale', Number(e.target.value))}
            />
          </Field>
          <Field label="The clearing house settles at" hint="Decimal places. 0 means whole shares only.">
            <Input
              type="number"
              min={0}
              max={MAX_SCALE}
              value={form.settlementScale}
              onChange={(e) => set('settlementScale', Number(e.target.value))}
            />
          </Field>
        </div>

        <Field label="How the clearing house rounds" hint={ROUNDING_RULES.find((r) => r.value === form.settlementRounding)?.help}>
          <Select value={form.settlementRounding} onChange={(e) => set('settlementRounding', e.target.value)}>
            {ROUNDING_RULES.map((r) => (
              <option key={r.value} value={r.value}>{r.label}</option>
            ))}
          </Select>
        </Field>

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Rounding threshold (shares)" hint="A difference this size or smaller is rounding: closed automatically.">
            <Input
              inputMode="decimal"
              className="num font-mono"
              value={form.roundingThreshold}
              onChange={(e) => set('roundingThreshold', e.target.value.trim())}
            />
          </Field>
          <Field label="Critical threshold (shares)" hint="A difference bigger than this is critical: escalated straight away.">
            <Input
              inputMode="decimal"
              className="num font-mono"
              value={form.criticalThreshold}
              onChange={(e) => set('criticalThreshold', e.target.value.trim())}
            />
          </Field>
        </div>

        <Checkbox
          checked={form.autoResolveEnabled}
          onChange={(v) => set('autoResolveEnabled', v)}
          label="Close rounding breaks automatically"
          hint="Turn off to have a person confirm every rounding difference."
        />

        {scalesValid && (
          <Preview
            precision={{
              ledger: form.ledgerScale,
              settlement: form.settlementScale,
              rounding: form.settlementRounding as RoundingRule,
            }}
          />
        )}

        {save.error && <ErrorBox error={save.error} />}

        <div className="flex flex-wrap gap-2">
          <Button
            variant="primary"
            icon={<Save className="size-4" aria-hidden />}
            busy={save.isPending}
            disabled={!changed || !scalesValid || !isAdmin}
            title={isAdmin ? undefined : 'Only an admin can save the profile'}
            onClick={() => save.mutate({ ...form, name: form.name.trim() })}
          >
            Save
          </Button>
          <Button
            icon={<RotateCcw className="size-4" aria-hidden />}
            disabled={!changed || save.isPending}
            onClick={() => {
              save.reset()
              setForm(formFrom(profile))
            }}
          >
            Undo changes
          </Button>
        </div>
      </div>
    </Card>
  )
}

/** One order followed through the engine with the settings in the form. */
function Preview({ precision }: { precision: Precision }) {
  const example = exampleTrade(precision)
  return (
    <div className="rounded-lg border border-line bg-wash p-4 text-sm">
      <div className="mb-2 font-medium">With these settings, $50.00 of a $189.45 stock:</div>
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1">
        <dt className="text-ink-2">Our ledger records</dt>
        <dd className="num font-mono">{example.ledger}</dd>
        <dt className="text-ink-2">The clearing house settles</dt>
        <dd className="num font-mono">{example.settled}</dd>
        <dt className="text-ink-2">Difference</dt>
        <dd className="num font-mono">{example.difference}</dd>
      </dl>
    </div>
  )
}

function Current({ profile }: { profile: Profile }) {
  return (
    <Card title="In use now">
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
        <dt className="text-ink-2">Name</dt>
        <dd>{profile.name}</dd>
        <dt className="text-ink-2">Ledger</dt>
        <dd>{placesText(profile.ledgerScale)}</dd>
        <dt className="text-ink-2">Settlement</dt>
        <dd>
          {placesText(profile.settlementScale)}, {roundingLabel(profile.settlementRounding as RoundingRule).toLowerCase()}
        </dd>
        <dt className="text-ink-2">Rounding up to</dt>
        <dd className="num font-mono">{profile.roundingThreshold}</dd>
        <dt className="text-ink-2">Critical above</dt>
        <dd className="num font-mono">{profile.criticalThreshold}</dd>
        <dt className="text-ink-2">Auto-resolve</dt>
        <dd>{profile.autoResolveEnabled ? 'On' : 'Off'}</dd>
        <dt className="text-ink-2">Last changed</dt>
        <dd>
          {dateTime(profile.updatedAt)} by {profile.updatedBy}
        </dd>
      </dl>
    </Card>
  )
}

function ChangeHistory() {
  const history = useProfileHistory()

  // Newest first.
  const entries: AuditEntry[] = []
  if (history.data) {
    for (let i = history.data.length - 1; i >= 0; i--) {
      const entry = history.data[i]
      if (entry) entries.push(entry)
    }
  }

  return (
    <Card title={<span className="flex items-center gap-2"><History className="size-4 text-ink-2" aria-hidden /> Change history</span>}>
      {history.isPending && <Spinner />}
      {history.error && <ErrorBox error={history.error} />}
      {history.data && entries.length === 0 && <p className="text-sm text-ink-2">No changes since the app was set up.</p>}
      {entries.length > 0 && (
        <ol className="space-y-4">
          {entries.map((e, i) => (
            <li key={i} className="text-sm">
              <div className="flex flex-wrap items-baseline gap-x-2">
                <span className="font-medium">Changed by {e.actor}</span>
                <span className="num ml-auto text-xs text-ink-2">{dateTime(e.createdAt)}</span>
              </div>
              {e.detail && (
                <ul className="mt-1 space-y-0.5 text-xs text-ink-2">
                  {e.detail.split('; ').map((change) => (
                    <li key={change} className="font-mono">{change}</li>
                  ))}
                </ul>
              )}
            </li>
          ))}
        </ol>
      )}
    </Card>
  )
}
