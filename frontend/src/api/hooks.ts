import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import {
  api,
  ApiError,
  unwrap,
  unwrapEmpty,
  previewSettlement,
  recordTrade,
  updateProfile,
  uploadSettlement,
  type AuditEntry,
  type Break,
  type BreakCategory,
  type BreakStatus,
  type Invite,
  type ProposedFix,
  type Paged,
  type Trade,
  type Run,
  type Role,
} from './client'
import type { RoundingRule } from '../lib/decimal'
import { DEFAULT_PRECISION, type Precision } from '../lib/precision'

// ---------------------------------------------------------------- queries

export function useSettings() {
  return useQuery({
    queryKey: ['settings'],
    queryFn: () => unwrap(api.GET('/api/settings')),
    staleTime: 5 * 60_000,
  })
}

/** Whether the Swagger pages are served. A public server switches them off. */
export function useApiDocs(): boolean {
  const settings = useSettings()
  return settings.data?.apiDocsEnabled === true
}

/**
 * The precision the engine is working at. Falls back to the defaults
 * (8dp ledger, 2dp settlement) until the settings have loaded.
 */
export function usePrecision(): Precision {
  const settings = useSettings()
  if (!settings.data) return DEFAULT_PRECISION
  return {
    ledger: settings.data.ledgerScale,
    settlement: settings.data.settlementScale,
    rounding: settings.data.settlementRounding as RoundingRule,
  }
}

export function useProfile() {
  return useQuery({
    queryKey: ['profile'],
    queryFn: () => unwrap(api.GET('/api/profile')),
  })
}

export function useProfileHistory() {
  return useQuery({
    queryKey: ['profile-history'],
    queryFn: () => unwrap(api.GET('/api/profile/history')) as Promise<AuditEntry[]>,
  })
}

export function useOverview(tradeDate: string | undefined) {
  return useQuery({
    queryKey: ['overview', tradeDate],
    queryFn: () => unwrap(api.GET('/api/overview', { params: { query: { tradeDate } } })),
    enabled: !!tradeDate,
    placeholderData: keepPreviousData,
  })
}

export function usePositions(tradeDate: string | undefined) {
  return useQuery({
    queryKey: ['positions', tradeDate],
    queryFn: () => unwrap(api.GET('/api/positions', { params: { query: { tradeDate } } })),
    enabled: !!tradeDate,
  })
}

export interface BreakQuery {
  statuses?: BreakStatus[]
  open?: boolean
  category?: BreakCategory
  symbol?: string
  runId?: string
  tradeDate?: string
  page: number
  size: number
  sort: string
}

export function useBreaks(q: BreakQuery) {
  return useQuery({
    queryKey: ['breaks', q],
    queryFn: () =>
      unwrap(
        api.GET('/api/breaks', {
          params: {
            query: {
              status: q.statuses?.length ? q.statuses : undefined,
              open: q.open || undefined,
              category: q.category,
              symbol: q.symbol || undefined,
              runId: q.runId,
              tradeDate: q.tradeDate,
              page: q.page,
              size: q.size,
              sort: [q.sort],
            },
          },
        }),
      ) as Promise<Paged<Break>>,
    placeholderData: keepPreviousData,
  })
}

export function useBreak(breakId: string | null) {
  return useQuery({
    queryKey: ['break', breakId],
    queryFn: () => unwrap(api.GET('/api/breaks/{breakId}', { params: { path: { breakId: breakId! } } })),
    enabled: !!breakId,
  })
}

export function useAudit(breakId: string | null) {
  return useQuery({
    queryKey: ['audit', breakId],
    queryFn: () =>
      unwrap(api.GET('/api/breaks/{breakId}/audit', { params: { path: { breakId: breakId! } } })) as Promise<
        AuditEntry[]
      >,
    enabled: !!breakId,
  })
}

export function useRuns(page: number, size: number, tradeDate?: string) {
  return useQuery({
    queryKey: ['runs', page, size, tradeDate],
    queryFn: () =>
      unwrap(
        api.GET('/api/runs', { params: { query: { page, size, tradeDate, sort: ['id,desc'] } } }),
      ) as Promise<Paged<Run>>,
    placeholderData: keepPreviousData,
  })
}

export function useRun(runId: string | undefined) {
  return useQuery({
    queryKey: ['run', runId],
    queryFn: () => unwrap(api.GET('/api/runs/{runId}', { params: { path: { runId: runId! } } })),
    enabled: !!runId,
  })
}

export function useSettlements(tradeDate: string | undefined) {
  return useQuery({
    queryKey: ['settlements', tradeDate],
    queryFn: () => unwrap(api.GET('/api/settlements', { params: { query: { tradeDate } } })),
    enabled: !!tradeDate,
  })
}

export function useTrades(tradeDate: string | undefined, symbol: string, page: number, size: number) {
  return useQuery({
    queryKey: ['trades', tradeDate, symbol, page, size],
    queryFn: () =>
      unwrap(
        api.GET('/api/trades', {
          params: { query: { tradeDate, symbol: symbol || undefined, page, size, sort: ['id,desc'] } },
        }),
      ) as Promise<Paged<Trade>>,
    enabled: !!tradeDate,
    placeholderData: keepPreviousData,
  })
}

// -------------------------------------------------------------- mutations

/**
 * Every write can change counts on several screens, so a successful
 * mutation refreshes everything. The data set is small and local.
 */
function useWrite<TVars, TResult>(
  fn: (vars: TVars) => Promise<TResult>,
  options: { success?: (result: TResult, vars: TVars) => string | null; quiet?: boolean } = {},
) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: (result, vars) => {
      void client.invalidateQueries()
      const message = options.success?.(result, vars)
      if (message) toast.success(message)
    },
    onError: (error) => {
      if (options.quiet) return
      toast.error(error instanceof ApiError ? error.message : 'Something went wrong')
    },
  })
}

export function useSimulateTrades(options?: { quiet?: boolean }) {
  return useWrite(
    (v: { tradeDate: string; count: number }) =>
      unwrap(api.POST('/api/trades/simulate', { params: { query: { tradeDate: v.tradeDate, count: v.count } } })),
    {
      quiet: options?.quiet,
      success: (r) =>
        options?.quiet
          ? null
          : `Recorded ${r.recorded} fills` + (r.duplicates ? ` (${r.duplicates} duplicates skipped)` : ''),
    },
  )
}

/** Adds one fill by hand: one that is missing, or the right version of a cancelled one. */
export function useRecordTrade() {
  const client = useQueryClient()
  // Errors are shown inline in the form, not as a toast.
  return useMutation({
    mutationFn: recordTrade,
    onSuccess: (r) => {
      void client.invalidateQueries()
      if (r.result === 'DUPLICATE') toast.warning(`${r.fillId} is already recorded on this date, so nothing was added`)
      else toast.success(`${r.fillId} added`)
    },
  })
}

/** Cancel one fill: it stays listed, marked cancelled, and stops counting. */
export function useCancelTrade() {
  return useWrite(
    (v: { fillId: string; tradeDate: string; reason: string }) =>
      unwrap(
        api.POST('/api/trades/{fillId}/cancel', {
          params: { path: { fillId: v.fillId }, query: { tradeDate: v.tradeDate } },
          body: { reason: v.reason },
        }),
      ),
    {
      success: (r) => {
        if (r.result === 'ALREADY_CANCELLED') return `${r.fillId} was already cancelled`
        if (r.rerunNeeded) return `${r.fillId} cancelled. This date was already reconciled: run it again to update its breaks.`
        return `${r.fillId} cancelled`
      },
    },
  )
}

export interface FaultCounts {
  missing: number
  phantom: number
  tolerance: number
  critical: number
}

export function useGenerateSettlement(options?: { quiet?: boolean }) {
  return useWrite(
    (v: { tradeDate: string; replace: boolean; faults: FaultCounts }) =>
      unwrap(
        api.POST('/api/settlements/generate', {
          params: { query: { tradeDate: v.tradeDate, replace: v.replace, ...v.faults } },
        }),
      ),
    {
      quiet: options?.quiet,
      success: (r) => (options?.quiet ? null : `Settlement loaded: ${r.recordsWritten} records for ${r.tradeDate}`),
    },
  )
}

export function useUpdateProfile() {
  const client = useQueryClient()
  // Errors are shown inline next to the form, not as a toast.
  return useMutation({
    mutationFn: updateProfile,
    onSuccess: (p) => {
      void client.invalidateQueries()
      toast.success(`Profile saved: ${p.ledgerScale}dp ledger, ${p.settlementScale}dp settlement`)
    },
  })
}

/** Previews a settlement file. Saves nothing, so nothing to refresh; errors are shown inline. */
export function usePreviewSettlement() {
  return useMutation({ mutationFn: previewSettlement })
}

export function useUploadSettlement() {
  const client = useQueryClient()
  // Errors are shown inline (with line numbers), not as a toast.
  return useMutation({
    mutationFn: uploadSettlement,
    onSuccess: (r) => {
      void client.invalidateQueries()
      toast.success(`Uploaded ${r.recordsWritten} settlement records for ${r.tradeDate}`)
    },
  })
}

export function useRunReconciliation(options?: { quiet?: boolean }) {
  return useWrite(
    (v: { tradeDate: string }) =>
      unwrap(api.POST('/api/runs', { params: { query: { tradeDate: v.tradeDate } } })),
    {
      quiet: options?.quiet,
      success: (r) =>
        options?.quiet
          ? null
          : r.status === 'COMPLETED'
            ? `Run complete: ${r.breaksDetected ?? 0} breaks, ${r.autoResolved ?? 0} auto-resolved`
            : `Run ${r.status.toLowerCase()}`,
    },
  )
}

export function useAutoResolve() {
  return useWrite(
    (v: { runId: string }) =>
      unwrap(api.POST('/api/runs/{runId}/auto-resolve', { params: { path: { runId: v.runId } } })),
    { success: (r) => `Auto-resolved ${r.autoResolved} of ${r.candidates} rounding breaks` },
  )
}

export type BreakAction = 'note' | 'review' | 'escalate' | 'close'

const ACTION_DONE: Record<BreakAction, string> = {
  note: 'note added',
  review: 'under review',
  escalate: 'escalated',
  close: 'closed',
}

export function useBreakAction() {
  return useWrite(
    (v: { breakId: string; action: BreakAction; note: string }) => {
      const body = { note: v.note }
      const params = { path: { breakId: v.breakId } }
      switch (v.action) {
        case 'note':
          return unwrap(api.POST('/api/breaks/{breakId}/notes', { params, body }))
        case 'review':
          return unwrap(api.POST('/api/breaks/{breakId}/review', { params, body }))
        case 'escalate':
          return unwrap(api.POST('/api/breaks/{breakId}/escalate', { params, body }))
        case 'close':
          return unwrap(api.POST('/api/breaks/{breakId}/close', { params, body }))
      }
    },
    {
      success: (b, v) => `${b.symbol}: ${ACTION_DONE[v.action]}`,
    },
  )
}

/** AI triage of one open break: a note, and an escalation if the AI recommends one. */
export function useTriageBreak() {
  return useWrite(
    (v: { breakId: string }) =>
      unwrap(api.POST('/api/breaks/{breakId}/triage', { params: { path: { breakId: v.breakId } } })),
    { success: (r) => `${r.symbol}: AI triage recorded${r.escalated ? ', escalated' : ''}` },
  )
}

/** Ledger changes the app has checked would clear this break. Often none. */
export function useFixes(breakId: string) {
  return useQuery({
    queryKey: ['fixes', breakId],
    queryFn: () => unwrap(api.GET('/api/breaks/{breakId}/fixes', { params: { path: { breakId } } })),
  })
}

/** Makes a proposed fix, then reconciles again. */
export function useApproveFix() {
  return useWrite(
    (v: { breakId: string; fix: ProposedFix }) =>
      unwrap(
        api.POST('/api/breaks/{breakId}/fixes/approve', {
          params: { path: { breakId: v.breakId } },
          body: { kind: v.fix.kind, fillId: v.fix.fillId, tradeDate: v.fix.tradeDate, moveTo: v.fix.moveTo },
        }),
      ),
    {
      success: (r) => {
        if (r.cleared) return null // The break panel shows this itself.
        if (!r.reconciled) return `${r.symbol}: fixed, but the new run didn’t finish. Run the date again.`
        return `${r.symbol}: fixed and reconciled again, but a break is still open`
      },
    },
  )
}

/** AI triage of a trade date's open breaks that need it, a few per click. */
export function useTriageDate() {
  return useWrite(
    (v: { tradeDate: string }) =>
      unwrap(api.POST('/api/breaks/triage', { params: { query: { tradeDate: v.tradeDate } } })),
    {
      success: (r) => {
        const parts = [`AI triaged ${r.triaged.length} ${r.triaged.length === 1 ? 'break' : 'breaks'}`]
        if (r.failed.length) parts.push(`${r.failed.length} failed`)
        if (r.leftForLater) parts.push(`${r.leftForLater} left: click again to continue`)
        return parts.join(' · ')
      },
    },
  )
}

// ---------------------------------------------------------------- accounts

/** The signed-in person changes their own password. */
export function useChangePassword() {
  return useWrite(
    (v: { currentPassword: string; newPassword: string }) =>
      unwrapEmpty(api.POST('/api/auth/password', { body: v })),
    { success: () => 'Password changed' },
  )
}

export function useChangeEmail() {
  return useWrite(
    (v: { email: string; currentPassword: string }) => unwrapEmpty(api.PUT('/api/auth/email', { body: v })),
    { success: () => 'Email saved' },
  )
}

/** The company's Slack channel and AI switch. Only fetched for admins. */
export function useConnections(enabled: boolean) {
  return useQuery({
    queryKey: ['admin', 'connections'],
    queryFn: () => unwrap(api.GET('/api/admin/connections')),
    enabled,
  })
}

export function useSwitchAi() {
  return useWrite(
    (v: { enabled: boolean }) => unwrap(api.PUT('/api/admin/connections/ai', { body: v })),
    { success: (c) => (c.aiAllowed ? 'AI assistance is on for your company' : 'AI assistance is off for your company') },
  )
}

export function useConnectSlack() {
  return useWrite(
    (v: { webhookUrl: string }) => unwrap(api.PUT('/api/admin/connections/slack', { body: v })),
    { success: () => 'Slack is connected. Look for a hello in the channel.' },
  )
}

export function useTestSlack() {
  return useWrite(
    (_: undefined) => unwrap(api.POST('/api/admin/connections/slack/test')),
    { success: () => 'Test sent. Look in the channel.' },
  )
}

export function useDisconnectSlack() {
  return useWrite(
    (_: undefined) => unwrap(api.DELETE('/api/admin/connections/slack')),
    { success: () => 'Slack is disconnected' },
  )
}

/** People of the admin's company. Only fetched for admins. */
export function useUsers(enabled: boolean) {
  return useQuery({
    queryKey: ['admin', 'users'],
    queryFn: () => unwrap(api.GET('/api/admin/users')),
    enabled,
  })
}

/** Adds a person and emails them a link to choose their password. */
export function useCreateUser() {
  return useWrite(
    (v: { username: string; displayName: string; email: string; role: Role }) =>
      unwrap(api.POST('/api/admin/users', { body: v })),
    { success: (u) => (u.invite?.emailed ? `Added ${u.username} and emailed ${u.invite.email}` : `Added ${u.username}`) },
  )
}

/** Nothing when the email did not go out: the page then shows the link to pass on. */
function linkSent(invite: Invite): string | null {
  return invite.emailed ? `Link sent to ${invite.email}` : null
}

export function useInviteUser() {
  return useWrite(
    (v: { username: string; email: string }) =>
      unwrap(
        api.POST('/api/admin/users/{username}/invite', {
          params: { path: { username: v.username } },
          body: { email: v.email },
        }),
      ),
    { success: linkSent },
  )
}

/** The platform admin sends a company's admin a new link. */
export function useInviteCompanyAdmin() {
  return useWrite(
    (v: { code: string; username: string; email: string }) =>
      unwrap(
        api.POST('/api/admin/companies/{code}/admins/{username}/invite', {
          params: { path: { code: v.code, username: v.username } },
          body: { email: v.email },
        }),
      ),
    { success: linkSent },
  )
}

export function useUpdateUser() {
  return useWrite(
    (v: { username: string; displayName: string; role: Role; enabled: boolean }) =>
      unwrap(
        api.PUT('/api/admin/users/{username}', {
          params: { path: { username: v.username } },
          body: { displayName: v.displayName, role: v.role, enabled: v.enabled },
        }),
      ),
    { success: (u) => `Saved ${u.username}` },
  )
}

export function useSetUserPassword() {
  return useWrite(
    (v: { username: string; password: string }) =>
      unwrapEmpty(
        api.POST('/api/admin/users/{username}/password', {
          params: { path: { username: v.username } },
          body: { password: v.password },
        }),
      ),
    { success: (_r, v) => `New password set for ${v.username}` },
  )
}

/** API keys of the admin's company. Only fetched for admins. */
export function useApiKeys(enabled: boolean) {
  return useQuery({
    queryKey: ['admin', 'api-keys'],
    queryFn: () => unwrap(api.GET('/api/admin/api-keys')),
    enabled,
  })
}

/** The response holds the key itself, shown once by the caller. */
export function useCreateApiKey() {
  return useWrite((v: { name: string; role: Role }) => unwrap(api.POST('/api/admin/api-keys', { body: v })))
}

export function useRevokeApiKey() {
  return useWrite(
    (v: { id: number }) =>
      unwrap(api.POST('/api/admin/api-keys/{id}/revoke', { params: { path: { id: v.id } } })),
    { success: (k) => `Revoked ${k.name}` },
  )
}

/** Companies on the platform. Only fetched for the platform admin. */
export function useCompanies(enabled: boolean) {
  return useQuery({
    queryKey: ['admin', 'companies'],
    queryFn: () => unwrap(api.GET('/api/admin/companies')),
    enabled,
  })
}

export function useCreateCompany() {
  return useWrite(
    (v: { code: string; name: string; adminUsername: string; adminDisplayName: string; adminEmail: string }) =>
      unwrap(api.POST('/api/admin/companies', { body: v })),
    { success: (c) => (c.invite?.emailed ? `Created ${c.name} and emailed ${c.invite.email}` : `Created ${c.name}`) },
  )
}

export function useRenameCompany() {
  return useWrite(
    (v: { code: string; name: string }) =>
      unwrap(api.PUT('/api/admin/companies/{code}', { params: { path: { code: v.code } }, body: { name: v.name } })),
    { success: (c) => `Renamed to ${c.name}` },
  )
}
