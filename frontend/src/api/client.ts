import createClient from 'openapi-fetch'
import type { components, paths } from './schema'

type Schemas = components['schemas']

export type Overview = Schemas['OverviewResponse']
export type Settings = Schemas['SettingsResponse']
export type Run = Schemas['RunResponse']
export type Break = Schemas['BreakResponse']
export type AuditEntry = Schemas['AuditEntryResponse']
export type Position = Schemas['PositionView']
export type SettlementRow = Schemas['SettlementRecordResponse']
export type SettlementResult = Schemas['SettlementResult']
export type Trade = Schemas['TradeResponse']
export type SimulationResult = Schemas['SimulationResult']
export type AutoResolution = Schemas['AutoResolutionResult']
export type Profile = Schemas['ProfileResponse']
export type PageMeta = Schemas['PageMetadata']
export type BreakCategory = Break['category']
export type BreakStatus = Break['status']
export type RunStatus = Run['status']

export interface Paged<T> {
  content: T[]
  page: PageMeta
}

/**
 * A failed API call. The backend answers errors with RFC 7807 problem
 * details: {status, title, detail, errors?}. Status 0 means the backend
 * could not be reached at all.
 */
export class ApiError extends Error {
  readonly status: number
  readonly errors: string[]

  constructor(status: number, message: string, errors: string[] = []) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.errors = errors
  }
}

const UNREACHABLE = 'Cannot reach the backend. Is the Spring Boot app running on port 8080?'

export const api = createClient<paths>({
  baseUrl: '',
  fetch: async (request: Request) => {
    try {
      return await fetch(request)
    } catch {
      throw new ApiError(0, UNREACHABLE)
    }
  },
})

async function problemFrom(response: Response, body?: unknown): Promise<ApiError> {
  let problem = body
  if (problem === undefined) {
    try {
      problem = await response.clone().json()
    } catch {
      problem = undefined
    }
  }
  if (problem && typeof problem === 'object') {
    const p = problem as { detail?: unknown; title?: unknown; errors?: unknown }
    const detail = typeof p.detail === 'string' ? p.detail : typeof p.title === 'string' ? p.title : null
    const errors = Array.isArray(p.errors) ? p.errors.map(String) : []
    if (detail) {
      return new ApiError(response.status, detail, errors)
    }
  }
  // A 5xx with no problem body usually means the Vite proxy has nothing to talk to.
  if (response.status >= 500 && response.status < 600 && !response.headers.get('content-type')) {
    return new ApiError(0, UNREACHABLE)
  }
  return new ApiError(response.status, `Request failed (${response.status} ${response.statusText})`)
}

/** Returns the data of an openapi-fetch call, or throws an ApiError. */
export async function unwrap<T>(
  call: Promise<{ data?: T; error?: unknown; response: Response }>,
): Promise<T> {
  const { data, error, response } = await call
  if (!response.ok || data === undefined) {
    throw await problemFrom(response, error)
  }
  return data
}

export interface ProfileForm {
  name: string
  ledgerScale: number
  settlementScale: number
  settlementRounding: string
  /** Plain decimal strings, sent as exact JSON numbers. */
  roundingThreshold: string
  criticalThreshold: string
  autoResolveEnabled: boolean
  actor: string
}

const DECIMAL = /^\d+(\.\d+)?$/

/**
 * Saves the reconciliation profile. Built by hand rather than with
 * JSON.stringify so the thresholds go out exactly as typed: turning
 * "0.000000000000000001" into a JavaScript number would change it.
 */
export async function updateProfile(form: ProfileForm): Promise<Profile> {
  const problems: string[] = []
  if (!DECIMAL.test(form.roundingThreshold)) problems.push('Rounding threshold must be a plain decimal number, like 0.005')
  if (!DECIMAL.test(form.criticalThreshold)) problems.push('Critical threshold must be a plain decimal number, like 0.1')
  if (problems.length > 0) {
    throw new ApiError(400, 'Invalid profile', problems)
  }

  const body =
    '{' +
    `"name":${JSON.stringify(form.name)},` +
    `"ledgerScale":${form.ledgerScale},` +
    `"settlementScale":${form.settlementScale},` +
    `"settlementRounding":${JSON.stringify(form.settlementRounding)},` +
    `"roundingThreshold":${form.roundingThreshold},` +
    `"criticalThreshold":${form.criticalThreshold},` +
    `"autoResolveEnabled":${form.autoResolveEnabled},` +
    `"actor":${JSON.stringify(form.actor)}` +
    '}'

  let response: Response
  try {
    response = await fetch('/api/profile', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body,
    })
  } catch {
    throw new ApiError(0, UNREACHABLE)
  }
  if (!response.ok) {
    throw await problemFrom(response)
  }
  return (await response.json()) as Profile
}

/** Settlement CSV upload: multipart, so it uses fetch directly. */
export async function uploadSettlement(params: {
  file: File
  tradeDate: string
  replace: boolean
  actor: string
}): Promise<SettlementResult> {
  const form = new FormData()
  form.append('file', params.file)
  const query = new URLSearchParams({
    tradeDate: params.tradeDate,
    replace: String(params.replace),
    actor: params.actor,
  })
  let response: Response
  try {
    response = await fetch(`/api/settlements/upload?${query}`, { method: 'POST', body: form })
  } catch {
    throw new ApiError(0, UNREACHABLE)
  }
  if (!response.ok) {
    throw await problemFrom(response)
  }
  return (await response.json()) as SettlementResult
}
