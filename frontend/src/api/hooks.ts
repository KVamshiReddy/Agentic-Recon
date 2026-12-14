import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import {
  api,
  ApiError,
  unwrap,
  updateProfile,
  uploadSettlement,
  type AuditEntry,
  type Break,
  type BreakCategory,
  type BreakStatus,
  type Paged,
  type Trade,
  type Run,
} from './client'
import type { RoundingRule } from '../lib/decimal'
import { DEFAULT_PRECISION, type Precision } from '../lib/precision'

export const OPEN_STATUSES: BreakStatus[] = ['DETECTED', 'UNDER_REVIEW', 'ESCALATED']

// ---------------------------------------------------------------- queries

export function useSettings() {
  return useQuery({
    queryKey: ['settings'],
    queryFn: () => unwrap(api.GET('/api/settings')),
    staleTime: 5 * 60_000,
  })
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

export type BreakAction = 'review' | 'escalate' | 'close'

export function useBreakAction() {
  return useWrite(
    (v: { breakId: string; action: BreakAction; actor: string; note: string }) => {
      const body = { actor: v.actor, note: v.note }
      const params = { path: { breakId: v.breakId } }
      switch (v.action) {
        case 'review':
          return unwrap(api.POST('/api/breaks/{breakId}/review', { params, body }))
        case 'escalate':
          return unwrap(api.POST('/api/breaks/{breakId}/escalate', { params, body }))
        case 'close':
          return unwrap(api.POST('/api/breaks/{breakId}/close', { params, body }))
      }
    },
    {
      success: (b, v) =>
        `${b.symbol}: ${v.action === 'review' ? 'under review' : v.action === 'escalate' ? 'escalated' : 'closed'}`,
    },
  )
}
