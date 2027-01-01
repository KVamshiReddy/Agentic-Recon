import { useEffect, useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import * as Dialog from '@radix-ui/react-dialog'
import { BadgeCheck, ChevronRight, CircleArrowUp, CircleCheckBig, Copy, Eye, NotebookPen, Sparkles, X } from 'lucide-react'
import { toast } from 'sonner'
import type { AuditEntry, Break, BreakStatus, ProposedFix } from '../api/client'
import {
  useApproveFix,
  useAudit,
  useBreak,
  useBreakAction,
  useFixes,
  usePositions,
  usePrecision,
  useSettings,
  useTriageBreak,
  type BreakAction,
} from '../api/hooks'
import { CATEGORY_LABEL, STATUS_LABEL, breakSentence, canMoveTo, categoryHelp, isOpen } from '../lib/breaks'
import { longDate } from '../lib/calendar'
import { dateTime, shortId } from '../lib/format'
import { latestFinding } from '../lib/triageNote'
import { useAuth } from '../state/auth'
import { useSession } from '../state/session'
import { MatchedArt, ReadingArt } from './art'
import { CategoryBadge, Chip, StatusBadge } from './badges'
import { DifferenceFigure, DroppedDigitsKey, LedgerFigure, SettledFigure } from './figures'
import { Button, ErrorBox, Field, Spinner, clsx } from './ui'

/** A fix that was approved and cleared the break, with the figures from before it. */
interface Cleared {
  before: Break
  fix: ProposedFix
}

/** Side sheet for one break: the figures, the likely cause, the fix, the actions and the history. */
export function BreakPanel({ breakId, onClose }: { breakId: string | null; onClose: () => void }) {
  const brk = useBreak(breakId)
  const [cleared, setCleared] = useState<Cleared | null>(null)

  useEffect(() => setCleared(null), [breakId])

  return (
    <Dialog.Root open={!!breakId} onOpenChange={(open) => !open && onClose()}>
      <Dialog.Portal>
        <Dialog.Overlay className="fade-in fixed inset-0 z-40 bg-[color-mix(in_srgb,var(--plane)_70%,transparent)]" />
        <Dialog.Content
          className="sheet-in fixed inset-y-0 right-0 z-50 w-full max-w-[600px] overflow-y-auto border-l border-axis bg-surface px-4 py-5 shadow-sheet focus:outline-none sm:px-8 sm:py-7"
          aria-describedby={undefined}
        >
          <Dialog.Close asChild>
            <Button
              aria-label="Close panel"
              icon={<X className="size-4" />}
              className="absolute top-4 right-4 w-10 !px-0 sm:top-6 sm:right-8"
            />
          </Dialog.Close>
          {!brk.data && <Dialog.Title className="display text-2xl font-semibold">Break</Dialog.Title>}
          {brk.isPending && <Spinner />}
          {brk.error && <ErrorBox error={brk.error} onRetry={() => void brk.refetch()} />}
          {brk.data && cleared && <ClearedBody cleared={cleared} onClose={onClose} />}
          {brk.data && !cleared && <BreakBody brk={brk.data} onCleared={setCleared} />}
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}

function BreakBody({ brk, onCleared }: { brk: Break; onCleared: (cleared: Cleared) => void }) {
  const precision = usePrecision()
  const open = isOpen(brk.status)
  return (
    <div className="space-y-5">
      <header className="border-b border-line pb-5">
        <div className="flex min-h-10 flex-wrap items-center gap-2 pr-14">
          <span className="num text-xl font-semibold">{brk.symbol}</span>
          <CategoryBadge category={brk.category} />
          <StatusBadge status={brk.status} />
        </div>
        <Dialog.Title className="display mt-2 text-2xl leading-tight font-semibold text-balance">{breakSentence(brk)}</Dialog.Title>
        <p className="mt-2 text-sm text-ink-2">{categoryHelp(brk.category, precision)}</p>
      </header>

      <Figures brk={brk} />

      <LikelyCause brk={brk} />

      {open && <ProposedFixes brk={brk} onCleared={onCleared} />}

      {open ? (
        <Actions brk={brk} />
      ) : (
        <div className="rounded-lg bg-wash px-4 py-3 text-sm">
          <div className="font-semibold">{STATUS_LABEL[brk.status]}</div>
          {brk.resolutionNote && <div className="mt-1 text-ink-2">{brk.resolutionNote}</div>}
        </div>
      )}

      <History brk={brk} />
    </div>
  )
}

/** The two quantities side by side, and the difference under them. */
function Figures({ brk }: { brk: Break }) {
  return (
    <dl className="rounded-lg border border-line bg-plane p-4 sm:p-6">
      <div className="grid gap-4 sm:grid-cols-2">
        <Side label="Our ledger" bar="bg-ledger">
          <LedgerFigure value={brk.internalPosition} />
        </Side>
        <Side label="Clearing house" bar="bg-house">
          <SettledFigure value={brk.settlementPosition} />
        </Side>
      </div>
      <div className="mt-4 flex items-center justify-between gap-4 border-t border-line pt-4">
        <dt className="text-sm font-semibold">Difference</dt>
        <dd>
          <DifferenceFigure value={brk.difference} className="font-semibold !text-critical-text" />
        </dd>
      </div>
      {brk.internalPosition && (
        <div className="mt-2">
          <DroppedDigitsKey />
        </div>
      )}
    </dl>
  )
}

function Side({ label, bar, children }: { label: string; bar: string; children: ReactNode }) {
  return (
    <div>
      <dt className="flex items-center gap-2 text-xs font-semibold text-ink-2">
        <span className={clsx('h-1.5 w-4 rounded-sm', bar)} aria-hidden />
        {label}
      </dt>
      <dd className="mt-1.5 text-[22px] leading-tight font-semibold break-all">{children}</dd>
    </div>
  )
}

// -------------------------------------------------------- likely cause

/**
 * What the AI thinks happened: an opinion, so it has a dashed border and says
 * so. Shows the latest finding on record, whoever or whatever asked for it.
 * The AI may escalate a break but never closes it or changes the ledger.
 */
function LikelyCause({ brk }: { brk: Break }) {
  const settings = useSettings()
  const audit = useAudit(brk.breakId)
  const triage = useTriageBreak()
  const finding = latestFinding(audit.data ?? [])
  const canAsk = settings.data?.aiEnabled === true && isOpen(brk.status)
  const aiProblem = settings.data?.aiProblem

  if (!finding && (!settings.data || !isOpen(brk.status))) return null
  const ask = () => triage.mutate({ breakId: brk.breakId })

  if (triage.isPending) {
    return (
      <section className="fade-in rounded-lg border border-dashed border-axis p-4 sm:p-6" role="status">
        <ReadingArt className="h-5 w-48" />
        <p className="mt-3 text-sm text-ink-2">The AI is reading the fills, the settlement and earlier breaks…</p>
      </section>
    )
  }
  if (!finding) {
    return (
      <section className="flex flex-wrap items-center justify-between gap-4 rounded-lg border border-dashed border-axis p-4 sm:p-6">
        <div className="min-w-0 flex-1 basis-64">
          <h3 className="font-semibold">What happened here?</h3>
          <p className="mt-1 text-sm text-ink-2">
            {aiProblem ??
              'The AI can look for the likely cause. It gets this symbol’s figures and fills (Amazon Bedrock), never client ids or names.'}
          </p>
        </div>
        <Button icon={<Sparkles className="size-4" aria-hidden />} disabled={!canAsk} onClick={ask}>
          Ask the AI
        </Button>
      </section>
    )
  }
  return (
    <section className="stagger rounded-lg border border-dashed border-axis p-4 sm:p-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="flex items-center gap-1.5 text-xs font-semibold text-ink-2">
          <Sparkles className="size-3.5" aria-hidden /> AI suggestion. Check before acting.
        </span>
        <span className="rounded-full border border-axis px-2.5 py-0.5 text-xs font-semibold">Confidence: {finding.confidence}</span>
      </div>
      <h3 className="mt-3 text-lg leading-snug font-semibold break-words">
        <span className="sr-only">Likely cause: </span>
        {finding.cause}
      </h3>
      <p className="mt-2 text-sm leading-relaxed break-words whitespace-pre-line text-ink-2">{finding.evidence}</p>
      <p className="mt-3 text-sm leading-relaxed break-words">
        <span className="font-semibold">Next step:</span> {finding.nextStep}
      </p>
      {canAsk && (
        <button type="button" onClick={ask} className="mt-3 text-xs font-semibold text-ink-2 underline underline-offset-4 hover:text-ink">
          Ask again
        </button>
      )}
    </section>
  )
}

// -------------------------------------------------------- proposed fix

/**
 * Changes to our ledger that would clear this break, worked out and checked by
 * the app. A person approves one in two clicks; the app makes it and
 * reconciles again.
 */
function ProposedFixes({ brk, onCleared }: { brk: Break; onCleared: (cleared: Cleared) => void }) {
  const fixes = useFixes(brk.breakId)
  if (!fixes.data || fixes.data.length === 0) return null
  return (
    <div className="space-y-3">
      {fixes.data.map((fix) => (
        <FixCard key={`${fix.kind} ${fix.fillId} ${fix.tradeDate} ${fix.moveTo}`} brk={brk} fix={fix} onCleared={onCleared} />
      ))}
    </div>
  )
}

function fixTitle(fix: ProposedFix): string {
  if (fix.moveTo) {
    return `Move fill ${fix.fillId} from ${longDate(fix.tradeDate)} to ${longDate(fix.moveTo)}`
  }
  return `Cancel fill ${fix.fillId}`
}

function FixCard({ brk, fix, onCleared }: { brk: Break; fix: ProposedFix; onCleared: (cleared: Cleared) => void }) {
  const [confirming, setConfirming] = useState(false)
  const approve = useApproveFix()

  const makeChange = () => {
    approve.mutate(
      { breakId: brk.breakId, fix },
      {
        onSuccess: (result) => {
          if (result.cleared) onCleared({ before: brk, fix })
        },
        onSettled: () => setConfirming(false),
      },
    )
  }

  return (
    <section className="rise rounded-lg border-2 border-ledger p-4 sm:p-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-xs font-semibold text-accent-text">Proposed fix</h3>
        <Chip tone="good" icon={BadgeCheck} label="Checked against the figures" />
      </div>
      <p className="mt-3 leading-snug font-semibold break-words">{fixTitle(fix)}</p>
      <p className="mt-1 text-sm break-words text-ink-2">{fix.explanation}</p>
      {confirming ? (
        <div className="fade-in mt-4 space-y-3">
          <p className="text-sm">
            This changes your ledger, then reconciles {fix.moveTo ? 'both dates' : 'the date'} again. The original fill
            stays listed as cancelled, with your name.
          </p>
          <div className="flex flex-wrap gap-2">
            <Button variant="primary" className="flex-1" busy={approve.isPending} onClick={makeChange}>
              Yes, make this change
            </Button>
            <Button disabled={approve.isPending} onClick={() => setConfirming(false)}>
              Not now
            </Button>
          </div>
        </div>
      ) : (
        <Button variant="primary" className="mt-4 w-full" onClick={() => setConfirming(true)}>
          Approve fix
        </Button>
      )}
    </section>
  )
}

// ------------------------------------------------------------- cleared

/** After a fix cleared the break: the figures before and after, and who approved it. */
function ClearedBody({ cleared, onClose }: { cleared: Cleared; onClose: () => void }) {
  const { user } = useAuth()
  const { before, fix } = cleared
  const positions = usePositions(before.tradeDate)
  const after = positions.data?.find((p) => p.symbol === before.symbol)

  let title = `Fixed. ${before.symbol} is no longer a break.`
  if (after && after.category === null) title = `Fixed. ${before.symbol} now matches exactly.`
  if (after && after.category === 'ROUNDING') title = `Fixed. ${before.symbol} now matches to rounding.`

  return (
    <div className="space-y-5">
      <header className="border-b border-line pr-12 pb-5">
        <MatchedArt className="h-[72px]" />
        <Dialog.Title className="display mt-3 text-2xl leading-tight font-semibold text-balance">{title}</Dialog.Title>
      </header>
      <div className="stagger grid gap-4 sm:grid-cols-2">
        <FiguresBox label="Before" internal={before.internalPosition} settled={before.settlementPosition} difference={before.difference} />
        {after && !positions.isFetching && (
          <FiguresBox label="After" good internal={after.internalPosition} settled={after.settlementPosition} difference={after.difference} />
        )}
      </div>
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-lg bg-wash p-4 text-sm">
        <div className="min-w-0 flex-1 basis-56">
          <div className="font-semibold">Approved by {user?.displayName ?? 'you'}</div>
          <div className="mt-0.5 break-words text-ink-2">{fixTitle(fix)}. The ledger was reconciled again.</div>
        </div>
        <Button variant="primary" onClick={onClose}>
          Back to breaks
        </Button>
      </div>
    </div>
  )
}

function FiguresBox({
  label,
  internal,
  settled,
  difference,
  good,
}: {
  label: string
  internal: string | null
  settled: string | null
  difference: string
  good?: boolean
}) {
  return (
    <dl className={clsx('rounded-lg p-4 text-sm', good ? 'border-2 border-good' : 'border border-line bg-plane')}>
      <div className={clsx('mb-2 font-semibold', good ? 'text-good-text' : 'text-ink-2')}>{label}</div>
      <Line label="Our ledger"><LedgerFigure value={internal} /></Line>
      <Line label="Clearing house"><SettledFigure value={settled} /></Line>
      <div className="mt-2 border-t border-line pt-1">
        <Line label="Difference">
          <DifferenceFigure value={difference} className={clsx('font-semibold', good ? '!text-good-text' : '!text-critical-text')} />
        </Line>
      </div>
    </dl>
  )
}

function Line({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-x-3 py-1">
      <dt className="text-ink-2">{label}</dt>
      <dd>{children}</dd>
    </div>
  )
}

// ------------------------------------------------------------- actions

/** No target: the status stays as it is. */
const ACTIONS: { action: BreakAction; target?: BreakStatus; label: string; hint: string; icon: typeof Eye }[] = [
  { action: 'review', target: 'UNDER_REVIEW', label: 'Start review', hint: 'You’re looking into it.', icon: Eye },
  { action: 'escalate', target: 'ESCALATED', label: 'Escalate', hint: 'Someone more senior needs to decide.', icon: CircleArrowUp },
  { action: 'close', target: 'CLOSED', label: 'Close with a note', hint: 'It’s explained or fixed.', icon: CircleCheckBig },
  { action: 'note', label: 'Add a note', hint: 'The status stays the same.', icon: NotebookPen },
]

/** Start review, escalate, close, or only add a note. Each asks for the note, which goes on the record. */
function Actions({ brk }: { brk: Break }) {
  const { actor } = useSession()
  const [chosen, setChosen] = useState<BreakAction | null>(null)
  const [note, setNote] = useState('')
  const mutation = useBreakAction()

  useEffect(() => {
    setChosen(null)
    setNote('')
  }, [brk.breakId, brk.status])

  const active = ACTIONS.find((a) => a.action === chosen)
  return (
    <section>
      <div className="flex flex-wrap gap-2">
        {ACTIONS.filter((a) => !a.target || canMoveTo(brk.status, a.target)).map((a) => (
          <Button
            key={a.action}
            icon={<a.icon className="size-4" aria-hidden />}
            aria-expanded={chosen === a.action}
            className={clsx(chosen === a.action && 'border-ink bg-wash')}
            onClick={() => setChosen(chosen === a.action ? null : a.action)}
          >
            {a.label}
          </Button>
        ))}
      </div>
      {active && (
        <form
          className="rise mt-3 space-y-3 rounded-lg border border-line p-4"
          onSubmit={(e) => {
            e.preventDefault()
            mutation.mutate(
              { breakId: brk.breakId, action: active.action, note: note.trim() },
              {
                onSuccess: () => {
                  setChosen(null)
                  setNote('')
                },
              },
            )
          }}
        >
          <Field label={`${active.label}: ${active.hint}`} hint={`Required. Recorded in the history as ${actor}.`}>
            <textarea
              autoFocus
              key={active.action}
              value={note}
              onChange={(e) => setNote(e.target.value)}
              maxLength={2000}
              rows={3}
              placeholder="What did you find?"
              className="w-full rounded-md border border-axis bg-surface px-3 py-2 text-sm placeholder:text-ink-2"
            />
          </Field>
          <Button type="submit" variant="primary" busy={mutation.isPending} disabled={note.trim().length === 0}>
            {SUBMIT_LABEL[active.action]}
          </Button>
        </form>
      )}
    </section>
  )
}

const SUBMIT_LABEL: Record<BreakAction, string> = {
  review: 'Start review',
  escalate: 'Escalate',
  close: 'Close break',
  note: 'Save note',
}

// ------------------------------------------------------------- history

/** Who did what and when, and the break's details. Folded away until needed. */
function History({ brk }: { brk: Break }) {
  const audit = useAudit(brk.breakId)
  const events = audit.data?.length ?? 0
  return (
    <details className="group/history border-t border-line pt-4">
      <summary className="flex cursor-pointer list-none items-center gap-1.5 text-sm font-semibold text-ink-2 hover:text-ink [&::-webkit-details-marker]:hidden">
        <ChevronRight className="size-4 transition-transform duration-200 group-open/history:rotate-90" aria-hidden />
        History ({events} {events === 1 ? 'event' : 'events'})
      </summary>
      <div className="mt-4 space-y-5">
        {audit.isPending && <Spinner />}
        {audit.error && <ErrorBox error={audit.error} />}
        {events > 0 && (
          <ol className="stagger relative ml-1 space-y-4 border-l border-axis pl-5">
            {audit.data?.map((e, i) => <AuditItem key={i} entry={e} />)}
          </ol>
        )}
        <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-sm">
          <Meta label="Trade date">{longDate(brk.tradeDate)}</Meta>
          <Meta label="Run">
            <Link to={`/runs/${brk.runId}`} title={brk.runId} className="num text-xs text-accent-text underline underline-offset-4">
              {shortId(brk.runId)}
            </Link>
          </Meta>
          <Meta label="Found">{dateTime(brk.detectedAt)}</Meta>
          <Meta label="Resolved">{dateTime(brk.resolvedAt)}</Meta>
          <Meta label="Break ID">
            <CopyId id={brk.breakId} />
          </Meta>
        </dl>
      </div>
    </details>
  )
}

function Meta({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt className="text-xs text-ink-2">{label}</dt>
      <dd className="mt-0.5">{children}</dd>
    </div>
  )
}

function CopyId({ id }: { id: string }) {
  return (
    <button
      type="button"
      className="num inline-flex items-center gap-1 text-xs hover:text-accent-text"
      onClick={() => {
        void navigator.clipboard?.writeText(id)
        toast('Break ID copied')
      }}
      title={`Copy ${id}`}
    >
      {shortId(id)}
      <Copy className="size-3" aria-hidden />
    </button>
  )
}

function AuditItem({ entry }: { entry: AuditEntry }) {
  return (
    <li className="relative">
      <span className="absolute top-1.5 -left-[25px] size-2 rounded-full bg-ledger ring-2 ring-surface" aria-hidden />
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
