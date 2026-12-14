import type { BreakCategory, BreakStatus } from '../api/client'

export const CATEGORIES: BreakCategory[] = [
  'CRITICAL',
  'TOLERANCE_EXCEEDED',
  'MISSING_SETTLEMENT',
  'MISSING_INTERNAL',
  'ROUNDING',
]

export const CATEGORY_LABEL: Record<BreakCategory, string> = {
  ROUNDING: 'Rounding',
  TOLERANCE_EXCEEDED: 'Tolerance exceeded',
  CRITICAL: 'Critical',
  MISSING_SETTLEMENT: 'Missing settlement',
  MISSING_INTERNAL: 'Missing internal',
}

export const CATEGORY_HELP: Record<BreakCategory, string> = {
  ROUNDING:
    'The difference is within the rounding threshold: the ledger keeps 8 decimal places and settlement keeps 2. Safe to auto-resolve.',
  TOLERANCE_EXCEEDED:
    'The difference is larger than rounding can explain, but below the critical threshold. Needs a look.',
  CRITICAL: 'The difference is at or above the critical threshold. Investigate first.',
  MISSING_SETTLEMENT: 'The ledger has a position for this symbol, but the clearing house settled nothing.',
  MISSING_INTERNAL: 'The clearing house settled shares in a symbol the ledger has no position in.',
}

export const STATUSES: BreakStatus[] = [
  'DETECTED',
  'UNDER_REVIEW',
  'ESCALATED',
  'AUTO_RESOLVED',
  'CLOSED',
  'SUPERSEDED',
]

export const STATUS_LABEL: Record<BreakStatus, string> = {
  DETECTED: 'Detected',
  UNDER_REVIEW: 'Under review',
  ESCALATED: 'Escalated',
  AUTO_RESOLVED: 'Auto-resolved',
  CLOSED: 'Closed',
  SUPERSEDED: 'Superseded',
}

/** Mirrors BreakStatus.canTransitionTo on the backend, for the operator actions. */
const TRANSITIONS: Record<BreakStatus, BreakStatus[]> = {
  DETECTED: ['UNDER_REVIEW', 'ESCALATED', 'AUTO_RESOLVED', 'CLOSED', 'SUPERSEDED'],
  UNDER_REVIEW: ['ESCALATED', 'CLOSED', 'SUPERSEDED'],
  ESCALATED: ['UNDER_REVIEW', 'CLOSED', 'SUPERSEDED'],
  AUTO_RESOLVED: [],
  CLOSED: [],
  SUPERSEDED: [],
}

export function canMoveTo(from: BreakStatus, to: BreakStatus): boolean {
  return TRANSITIONS[from].includes(to)
}

export function isOpen(status: BreakStatus): boolean {
  return status === 'DETECTED' || status === 'UNDER_REVIEW' || status === 'ESCALATED'
}
