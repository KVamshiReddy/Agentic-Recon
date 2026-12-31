import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import * as Dialog from '@radix-ui/react-dialog'
import { CircleArrowUp, CircleCheckBig, Copy, Eye, Sparkles, Wrench, X } from 'lucide-react'
import { toast } from 'sonner'
import type { AuditEntry, Break, BreakStatus, ProposedFix, Triage } from '../api/client'
import {
  useApproveFix,
  useAudit,
  useBreak,
  useBreakAction,
  useFixes,
  usePrecision,
  useSettings,
  useTriageBreak,
  type BreakAction,
} from '../api/hooks'
import { STATUS_LABEL, canMoveTo, categoryHelp, isOpen } from '../lib/breaks'
import { placesShort } from '../lib/precision'
import { longDate } from '../lib/calendar'
import { dateTime, shortId } from '../lib/format'
import { InfoTip } from './help'
import { CATEGORY_LABEL } from '../lib/breaks'
import { useSession } from '../state/session'
import { CategoryBadge, StatusBadge } from './badges'
import { DifferenceFigure, DroppedDigitsKey, LedgerFigure, SettledFigure } from './figures'
import { Button, ErrorBox, Field, Spinner, clsx } from './ui'

/** Side sheet with a break's figures, the operator actions and its audit trail. */
export function BreakPanel({ breakId, onClose }: { breakId: string | null; onClose: () => void }) {
  const brk = useBreak(breakId)
  return (
    <Dialog.Root open={!!breakId} onOpenChange={(open) => !open && onClose()}>
      <Dialog.Portal>
        <Dialog.Overlay className="fade-in fixed inset-0 z-40 bg-[color-mix(in_srgb,var(--ink)_28%,transparent)] backdrop-blur-[2px]" />
        <Dialog.Content
          className="sheet-in fixed inset-y-0 right-0 z-50 flex w-full max-w-lg flex-col border-l border-line bg-surface shadow-2xl focus:outline-none"
          aria-describedby={undefined}
        >
          <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4">
            <div className="min-w-0">
              <Dialog.Title className="display text-[28px] leading-tight font-[500]">
                {brk.data ? `${brk.data.symbol} break` : 'Break'}
              </Dialog.Title>
              {breakId && <BreakIdLine breakId={breakId} />}
            </div>
            <Dialog.Close asChild>
              <Button size="sm" variant="ghost" aria-label="Close panel" icon={<X className="size-4" />} />
            </Dialog.Close>
          </div>
          <div className="flex-1 overflow-y-auto px-6 py-5">
            {brk.isPending && <Spinner />}
            {brk.error && <ErrorBox error={brk.error} onRetry={() => void brk.refetch()} />}
            {brk.data && <BreakBody brk={brk.data} />}
          </div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}

function BreakIdLine({ breakId }: { breakId: string }) {
  return (
    <button
      type="button"
      className="mt-0.5 inline-flex items-center gap-1 font-mono text-xs text-ink-2 hover:text-ink"
      onClick={() => {
        void navigator.clipboard?.writeText(breakId)
        toast('Break ID copied')
      }}
      title="Copy break ID"
    >
      {breakId}
      <Copy className="size-3" aria-hidden />
    </button>
  )
}

function BreakBody({ brk }: { brk: Break }) {
  const precision = usePrecision()
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center gap-2">
        <CategoryBadge category={brk.category} />
        <StatusBadge status={brk.status} />
      </div>
      <p className="text-sm text-ink-2">{categoryHelp(brk.category, precision)}</p>

      <dl className="divide-y divide-line rounded-lg border border-line">
        <Row label={`Our ledger (${placesShort(precision.ledger)})`}>
          <LedgerFigure value={brk.internalPosition} />
        </Row>
        <Row label={`Clearing house (${placesShort(precision.settlement)})`}>
          <SettledFigure value={brk.settlementPosition} />
        </Row>
        <Row label={<>Difference <InfoTip text="Our ledger minus the clearing house. Positive: we think we hold more than was settled." /></>} strong>
          <DifferenceFigure value={brk.difference} />
        </Row>
      </dl>
      {brk.internalPosition && <DroppedDigitsKey />}

      <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-sm">
        <Meta label="Trade date">{longDate(brk.tradeDate)}</Meta>
        <Meta label="Run">
          <Link to={`/runs/${brk.runId}`} title={brk.runId} className="font-mono text-xs text-accent-text hover:underline">
            {shortId(brk.runId)}
          </Link>
        </Meta>
        <Meta label="Detected">{dateTime(brk.detectedAt)}</Meta>
        <Meta label="Resolved">{dateTime(brk.resolvedAt)}</Meta>
      </dl>

      {isOpen(brk.status) && <ProposedFixes brk={brk} />}

      {isOpen(brk.status) && <AiTriage brk={brk} />}

      {isOpen(brk.status) ? (
        <ActionForm brk={brk} />
      ) : (
        <div className="rounded-lg bg-wash px-4 py-3 text-sm">
          <div className="font-medium">{STATUS_LABEL[brk.status]}</div>
          {brk.resolutionNote && <div className="mt-1 text-ink-2">{brk.resolutionNote}</div>}
        </div>
      )}

      <AuditTrail breakId={brk.breakId} />
    </div>
  )
}

function Row({ label, children, strong }: { label: React.ReactNode; children: React.ReactNode; strong?: boolean }) {
  return (
    <div className="flex items-center justify-between gap-4 px-4 py-2.5">
      <dt className={clsx('flex items-center gap-1.5 text-sm', strong ? 'font-medium' : 'text-ink-2')}>{label}</dt>
      <dd className="text-right text-[15px]">{children}</dd>
    </div>
  )
}

function Meta({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <dt className="text-xs text-ink-2">{label}</dt>
      <dd className="mt-0.5">{children}</dd>
    </div>
  )
}

/**
 * Changes to our ledger that would clear this break, worked out by the app.
 * A person approves one in two clicks; the app makes it and reconciles again.
 */
function ProposedFixes({ brk }: { brk: Break }) {
  const fixes = useFixes(brk.breakId)
  if (!fixes.data || fixes.data.length === 0) return null
  return (
    <div className="space-y-3">
      {fixes.data.map((fix) => (
        <FixCard key={`${fix.kind} ${fix.fillId} ${fix.tradeDate} ${fix.moveTo}`} brk={brk} fix={fix} />
      ))}
    </div>
  )
}

function FixCard({ brk, fix }: { brk: Break; fix: ProposedFix }) {
  const [confirming, setConfirming] = useState(false)
  const approve = useApproveFix()
  const change = fix.moveTo
    ? `Move fill ${fix.fillId} from ${longDate(fix.tradeDate)} to ${longDate(fix.moveTo)}`
    : `Cancel fill ${fix.fillId}`
  return (
    <div className="space-y-3 rounded-lg border border-line p-4">
      <div>
        <div className="display-italic text-[17px]">Proposed fix</div>
        <p className="mt-1 text-sm font-medium break-words">{change}</p>
        <p className="mt-1 text-sm break-words text-ink-2">{fix.explanation}</p>
      </div>
      {confirming ? (
        <div className="space-y-2">
          <p className="text-xs text-ink-2">
            This changes your ledger, then reconciles {fix.moveTo ? 'both dates' : 'the date'} again. The original fill
            stays listed as cancelled, with your name.
          </p>
          <div className="flex flex-wrap gap-2">
            <Button
              variant="primary"
              busy={approve.isPending}
              onClick={() => approve.mutate({ breakId: brk.breakId, fix }, { onSettled: () => setConfirming(false) })}
            >
              Yes, make this change
            </Button>
            <Button variant="ghost" disabled={approve.isPending} onClick={() => setConfirming(false)}>
              Not now
            </Button>
          </div>
        </div>
      ) : (
        <Button icon={<Wrench className="size-4" aria-hidden />} onClick={() => setConfirming(true)}>
          Approve fix
        </Button>
      )}
    </div>
  )
}

/**
 * Asks the AI to look into the break. It reads the break's fills, settlement,
 * history and earlier breaks for the symbol, writes a note, and may escalate.
 * It never closes a break. Shown only when the AI is switched on.
 */
function AiTriage({ brk }: { brk: Break }) {
  const settings = useSettings()
  const triage = useTriageBreak()
  const [result, setResult] = useState<Triage | null>(null)

  useEffect(() => setResult(null), [brk.breakId])

  if (!settings.data?.aiEnabled) return null
  return (
    <div className="space-y-3 rounded-md border border-dashed border-axis p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 flex-1">
          <div className="display-italic text-[17px]">AI triage</div>
          <p className="mt-0.5 text-xs text-ink-2">
            The AI checks this break’s fills, settlement and history, then writes a note with the likely cause and a next
            step. It may escalate the break, but never closes it. Sends this symbol’s figures and fills to the AI on
            Amazon Bedrock; no client ids or names.
          </p>
        </div>
        <Button
          icon={<Sparkles className="size-4" aria-hidden />}
          busy={triage.isPending}
          onClick={() => triage.mutate({ breakId: brk.breakId }, { onSuccess: (r) => setResult(r) })}
        >
          {triage.isPending ? 'Looking into it…' : 'Ask AI to triage'}
        </Button>
      </div>
      {triage.isPending && (
        <div className="fade-in space-y-1.5" role="status">
          <div className="border-b border-line">
            <div className="pen-line" />
          </div>
          <p className="display-italic text-sm text-ink-2">Reading the fills, the settlement and earlier breaks…</p>
        </div>
      )}
      {result && (
        <dl className="rise space-y-2 rounded-r-md border-l-[3px] border-l-series-2 bg-wash px-3 py-2.5 text-sm">
          <TriageLine label="Likely cause">{result.likelyCause}</TriageLine>
          <TriageLine label="Evidence">{result.evidence}</TriageLine>
          <TriageLine label="Next step">{result.nextStep}</TriageLine>
          <TriageLine label="Confidence">
            {result.confidence.charAt(0) + result.confidence.slice(1).toLowerCase()}
            {result.escalated
              ? ' · escalated by the AI'
              : result.escalationRecommended
                ? ' · recommends escalation (already escalated)'
                : ''}
          </TriageLine>
          <p className="text-xs text-ink-2">An AI suggestion: check it before acting on it. Also in the audit trail below.</p>
        </dl>
      )}
    </div>
  )
}

function TriageLine({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <dt className="text-xs text-ink-2">{label}</dt>
      <dd className="break-words">{children}</dd>
    </div>
  )
}

const ACTIONS: { action: BreakAction; target: BreakStatus; label: string; icon: typeof Eye; variant: 'primary' | 'secondary' }[] = [
  { action: 'review', target: 'UNDER_REVIEW', label: 'Start review', icon: Eye, variant: 'secondary' },
  { action: 'escalate', target: 'ESCALATED', label: 'Escalate', icon: CircleArrowUp, variant: 'secondary' },
  { action: 'close', target: 'CLOSED', label: 'Close break', icon: CircleCheckBig, variant: 'primary' },
]

function ActionForm({ brk }: { brk: Break }) {
  const { actor } = useSession()
  const [note, setNote] = useState('')
  const [pending, setPending] = useState<BreakAction | null>(null)
  const mutation = useBreakAction()

  useEffect(() => setNote(''), [brk.breakId, brk.status])

  const run = (action: BreakAction) => {
    setPending(action)
    mutation.mutate(
      { breakId: brk.breakId, action, note: note.trim() },
      { onSettled: () => setPending(null) },
    )
  }

  const noteMissing = note.trim().length === 0
  return (
    <div className="space-y-3 rounded-lg border border-line p-4">
      <div>
        <div className="text-sm font-medium">What do you want to do?</div>
        <p className="mt-0.5 text-xs text-ink-2">
          <strong>Start review</strong>: you’re looking into it. <strong>Escalate</strong>: someone more senior needs to
          decide. <strong>Close</strong>: it’s explained or fixed.
        </p>
      </div>
      <Field label="Note" hint={`Required. Recorded in the audit log as ${actor}.`}>
        <textarea
          value={note}
          onChange={(e) => setNote(e.target.value)}
          maxLength={2000}
          rows={3}
          placeholder="What did you find, or why are you escalating?"
          className="w-full rounded-lg border border-line bg-surface px-3 py-2 text-sm placeholder:text-ink-2"
        />
      </Field>
      <div className="flex flex-wrap gap-2">
        {ACTIONS.filter((a) => canMoveTo(brk.status, a.target)).map((a) => (
          <Button
            key={a.action}
            variant={a.variant}
            icon={<a.icon className="size-4" aria-hidden />}
            busy={pending === a.action}
            disabled={noteMissing || (pending !== null && pending !== a.action)}
            onClick={() => run(a.action)}
          >
            {a.label}
          </Button>
        ))}
      </div>
    </div>
  )
}

function AuditTrail({ breakId }: { breakId: string }) {
  const audit = useAudit(breakId)
  return (
    <div>
      <h3 className="display mb-3 text-[17px] font-semibold">Audit trail</h3>
      {audit.isPending && <Spinner />}
      {audit.error && <ErrorBox error={audit.error} />}
      {audit.data && audit.data.length === 0 && <p className="text-sm text-ink-2">No entries yet.</p>}
      {audit.data && audit.data.length > 0 && (
        <ol className="stagger relative space-y-4 border-l border-dashed border-axis pl-5">
          {audit.data.map((e, i) => (
            <AuditItem key={i} entry={e} />
          ))}
        </ol>
      )}
    </div>
  )
}

function AuditItem({ entry }: { entry: AuditEntry }) {
  return (
    <li className="relative">
      <span className="absolute top-1.5 -left-[25px] size-2 rounded-full bg-critical ring-2 ring-surface" aria-hidden />
      <div className="flex flex-wrap items-baseline gap-x-2 text-sm">
        <span className="font-medium">{humanise(entry.action)}</span>
        <span className="text-ink-2">by {entry.actor}</span>
        <span className="num ml-auto text-xs text-ink-2">{dateTime(entry.createdAt)}</span>
      </div>
      {entry.detail && <AuditDetail detail={entry.detail} />}
    </li>
  )
}

function humanise(action: string): string {
  const s = action.replace(/_/g, ' ').toLowerCase()
  return s.charAt(0).toUpperCase() + s.slice(1)
}

const STATUS_WORDS: Record<string, string> = {
  DETECTED: 'Detected',
  UNDER_REVIEW: 'Under review',
  ESCALATED: 'Escalated',
  AUTO_RESOLVED: 'Auto-resolved',
  CLOSED: 'Closed',
  SUPERSEDED: 'Superseded',
}

const FIELD_WORDS: Record<string, string> = {
  category: 'Kind',
  status: 'Status',
  internal: 'Ledger',
  settled: 'Settled',
  difference: 'Difference',
}

/**
 * Audit details are written by the backend as either "FROM -> TO: note" or
 * "key=value key=value". Both are shown in plain words; anything else as is.
 */
function AuditDetail({ detail }: { detail: string }) {
  const transition = /^([A-Z_]+) -> ([A-Z_]+):\s*([\s\S]*)$/.exec(detail)
  if (transition) {
    const [, from = '', to = '', note = ''] = transition
    return (
      <div className="mt-0.5 text-sm">
        <span className="text-ink-2">
          {STATUS_WORDS[from] ?? from} → {STATUS_WORDS[to] ?? to}
        </span>
        {note && <p className="mt-1 rounded-md bg-wash px-3 py-2 break-words">{note}</p>}
      </div>
    )
  }
  const pairs = [...detail.matchAll(/(\w+)=(\S+)/g)]
  if (pairs.length >= 2 && pairs.map((m) => m[0]).join(' ') === detail.trim()) {
    return (
      <dl className="mt-1 grid grid-cols-[auto_1fr] gap-x-4 gap-y-0.5 text-xs">
        {pairs
          .filter(([, k]) => k && k in FIELD_WORDS)
          .map(([, k = '', v = '']) => (
            <div key={k} className="contents">
              <dt className="text-ink-2">{FIELD_WORDS[k]}</dt>
              <dd className="num font-mono">
                {k === 'category' ? (CATEGORY_LABEL as Record<string, string>)[v] ?? v : k === 'status' ? STATUS_WORDS[v] ?? v : v}
              </dd>
            </div>
          ))}
      </dl>
    )
  }
  return <p className="mt-0.5 text-sm break-words whitespace-pre-line text-ink-2">{detail}</p>
}
