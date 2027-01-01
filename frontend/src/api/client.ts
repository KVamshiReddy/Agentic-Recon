import createClient from 'openapi-fetch'
import { multiply, parts, roundHalfUp } from '../lib/decimal'
import type { components, paths } from './schema'

type Schemas = components['schemas']

export type Overview = Schemas['OverviewResponse']
export type Settings = Schemas['SettingsResponse']
export type Run = Schemas['RunResponse']
export type Break = Schemas['BreakResponse']
export type AuditEntry = Schemas['AuditEntryResponse']
export type Triage = Schemas['TriageResponse']
export type ProposedFix = Schemas['ProposedFix']
export type SettlementResult = Schemas['SettlementResult']
export type SettlementPreview = Schemas['SettlementPreviewResponse']
export type ColumnMapping = Schemas['ColumnMapping']
export type MappingSource = SettlementPreview['mappingSource']
export type Trade = Schemas['TradeResponse']
export type SimulationResult = Schemas['SimulationResult']
export type Profile = Schemas['ProfileResponse']
export type UserAccount = Schemas['UserResponse']
export type ApiKeyInfo = Schemas['ApiKeyResponse']
export type CompanyInfo = Schemas['CompanyResponse']
export type Connections = Schemas['ConnectionsResponse']
export type Invite = Schemas['InviteResponse']
export type Role = UserAccount['role']
export type PersonStatus = UserAccount['status']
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

export const UNREACHABLE = 'Cannot reach the backend. Is the Spring Boot app running on port 8080?'

/** Fired on `window` when the backend answers 401: the sign-in has expired or is missing. */
export const AUTH_REQUIRED_EVENT = 'auth:required'

/**
 * The value of the XSRF-TOKEN cookie, if the backend set one. Spring
 * Security's CookieCsrfTokenRepository sets it; the token must be sent back
 * in the X-XSRF-TOKEN header on every request that changes something.
 */
export function csrfToken(cookies: string): string | null {
  const parts = cookies.split(';')
  for (const part of parts) {
    const trimmed = part.trim()
    if (trimmed.startsWith('XSRF-TOKEN=')) {
      return decodeURIComponent(trimmed.substring('XSRF-TOKEN='.length))
    }
  }
  return null
}

/**
 * Every call to the backend goes through here. It sends the session cookie,
 * adds the CSRF header to writes, reports an unreachable backend as an
 * ApiError with status 0, and announces a 401 so the app can show sign-in.
 */
export async function apiFetch(request: Request): Promise<Response> {
  const headers = new Headers(request.headers)
  if (request.method !== 'GET' && request.method !== 'HEAD') {
    const token = csrfToken(document.cookie)
    if (token) headers.set('X-XSRF-TOKEN', token)
  }
  const withHeaders = new Request(request, { headers, credentials: 'same-origin' })

  let response: Response
  try {
    response = await fetch(withHeaders)
  } catch {
    throw new ApiError(0, UNREACHABLE)
  }

  // The auth endpoints answer 401 as part of their normal job; everything
  // else answering 401 means the user needs to sign in (again).
  const isAuthCall = new URL(request.url, location.origin).pathname.startsWith('/api/auth/')
  if (response.status === 401 && !isAuthCall) {
    window.dispatchEvent(new Event(AUTH_REQUIRED_EVENT))
  }
  return response
}

export const api = createClient<paths>({
  baseUrl: '',
  fetch: apiFetch,
})

export async function problemFrom(response: Response, body?: unknown): Promise<ApiError> {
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

/** For calls that answer 204 No Content: throws an ApiError unless the call succeeded. */
export async function unwrapEmpty(
  call: Promise<{ error?: unknown; response: Response }>,
): Promise<void> {
  const { error, response } = await call
  if (!response.ok) {
    throw await problemFrom(response, error)
  }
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
    `"autoResolveEnabled":${form.autoResolveEnabled}` +
    '}'

  const response = await apiFetch(
    new Request(`${location.origin}/api/profile`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body,
    }),
  )
  if (!response.ok) {
    throw await problemFrom(response)
  }
  return (await response.json()) as Profile
}

export interface TradeForm {
  fillId: string
  userId: string
  symbol: string
  side: 'BUY' | 'SELL'
  /** Plain decimal strings, sent as exact JSON numbers. */
  shares: string
  price: string
  tradeDate: string
}

/** The most decimal places the ledger can store. */
const MAX_PLACES = 18

/** "007.5" is a decimal a person may type, but not a JSON number. */
function jsonNumber(value: string): string {
  return value.replace(/^0+(?=\d)/, '')
}

/** Records one fill. Built by hand for the same reason as updateProfile: quantities must arrive exactly as typed. */
export async function recordTrade(form: TradeForm): Promise<Schemas['TradeIngestResponse']> {
  const problems: string[] = []
  if (!DECIMAL.test(form.shares)) problems.push('Shares must be a plain decimal number, like 0.25')
  if (!DECIMAL.test(form.price)) problems.push('Price must be a plain decimal number, like 189.45')
  if (problems.length > 0) {
    throw new ApiError(400, 'Invalid trade', problems)
  }

  let notional = multiply(form.shares, form.price)
  if (parts(notional).frac.length > MAX_PLACES) {
    notional = roundHalfUp(notional, MAX_PLACES)
  }
  const body =
    '{' +
    `"fillId":${JSON.stringify(form.fillId)},` +
    `"userId":${JSON.stringify(form.userId)},` +
    `"symbol":${JSON.stringify(form.symbol)},` +
    `"side":${JSON.stringify(form.side)},` +
    `"shares":${jsonNumber(form.shares)},` +
    `"price":${jsonNumber(form.price)},` +
    `"notional":${jsonNumber(notional)},` +
    `"tradeDate":${JSON.stringify(form.tradeDate)}` +
    '}'

  const response = await apiFetch(
    new Request(`${location.origin}/api/trades`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body,
    }),
  )
  if (!response.ok) {
    throw await problemFrom(response)
  }
  return (await response.json()) as Schemas['TradeIngestResponse']
}

function addMapping(query: URLSearchParams, mapping: ColumnMapping | null | undefined) {
  if (!mapping) return
  if (mapping.symbolColumn) query.set('symbolColumn', mapping.symbolColumn)
  if (mapping.quantityColumn) query.set('quantityColumn', mapping.quantityColumn)
  if (mapping.tradeDateColumn) query.set('tradeDateColumn', mapping.tradeDateColumn)
}

/** Posts a settlement CSV as multipart (so fetch directly, not openapi-fetch). */
async function postSettlementFile<T>(path: string, file: File, query: URLSearchParams): Promise<T> {
  const form = new FormData()
  form.append('file', file)
  const response = await apiFetch(
    new Request(`${location.origin}${path}?${query}`, { method: 'POST', body: form }),
  )
  if (!response.ok) {
    throw await problemFrom(response)
  }
  return (await response.json()) as T
}

/**
 * What a settlement file would load, without saving anything. With no
 * mapping the backend finds the columns (saved, recognised, or suggested by
 * the AI); with one it uses the columns given.
 */
export function previewSettlement(params: {
  file: File
  tradeDate: string
  mapping?: ColumnMapping | null
}): Promise<SettlementPreview> {
  const query = new URLSearchParams({ tradeDate: params.tradeDate })
  addMapping(query, params.mapping)
  return postSettlementFile<SettlementPreview>('/api/settlements/upload/preview', params.file, query)
}

/**
 * Loads a settlement file. After a preview, pass its mapping, mappingSource
 * and fileHash: the backend then reads exactly the columns that were checked,
 * and refuses the file if it is not the one that was previewed.
 */
export function uploadSettlement(params: {
  file: File
  tradeDate: string
  replace: boolean
  mapping?: ColumnMapping | null
  mappingSource?: MappingSource
  fileHash?: string
}): Promise<SettlementResult> {
  const query = new URLSearchParams({
    tradeDate: params.tradeDate,
    replace: String(params.replace),
  })
  addMapping(query, params.mapping)
  if (params.mappingSource) query.set('mappingSource', params.mappingSource)
  if (params.fileHash) query.set('fileHash', params.fileHash)
  return postSettlementFile<SettlementResult>('/api/settlements/upload', params.file, query)
}
