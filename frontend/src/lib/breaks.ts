import type { Break, BreakCategory, BreakStatus } from '../api/client'
import { group, isNegative } from './decimal'
import { placesText, type Precision } from './precision'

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

/** What a category means, with the live precision in the rounding explanation. */
export function categoryHelp(category: BreakCategory, p: Precision): string {
  switch (category) {
    case 'ROUNDING':
      return `The difference is within the rounding threshold: the ledger keeps ${placesText(p.ledger)} and settlement keeps ${placesText(p.settlement)}. Safe to auto-resolve.`
    case 'TOLERANCE_EXCEEDED':
      return 'The difference is larger than rounding can explain, but below the critical threshold. Needs a look.'
    case 'CRITICAL':
      return 'The difference is at or above the critical threshold. Investigate first.'
    case 'MISSING_SETTLEMENT':
      return 'The ledger has a position for this symbol, but the clearing house settled nothing.'
    case 'MISSING_INTERNAL':
      return 'The clearing house settled shares in a symbol the ledger has no position in.'
  }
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

/** What the engine does with each kind of break the moment it is found. */
export const CATEGORY_ACTION: Record<BreakCategory, string> = {
  ROUNDING: 'Closed automatically',
  TOLERANCE_EXCEEDED: 'Put under review',
  CRITICAL: 'Escalated',
  MISSING_SETTLEMENT: 'Escalated',
  MISSING_INTERNAL: 'Escalated',
}

/** One-line, plain-language summary of a category, using the live thresholds. */
export function categoryRule(category: BreakCategory, rounding: string, critical: string): string {
  switch (category) {
    case 'ROUNDING':
      return `Off by ${rounding} shares or less: just the decimals settlement drops.`
    case 'TOLERANCE_EXCEEDED':
      return `Off by more than ${rounding} but no more than ${critical} shares: more than rounding can explain.`
    case 'CRITICAL':
      return `Off by more than ${critical} shares.`
    case 'MISSING_SETTLEMENT':
      return 'We hold the symbol, but the clearing house settled none of it.'
    case 'MISSING_INTERNAL':
      return 'The clearing house settled a symbol we have no trades in.'
  }
}

/** "10.00000000" reads better as "10" in a sentence, and "-0.5" as "0.5" when the words give the direction. */
function amount(value: string): string {
  let text = value.replace('-', '')
  if (text.includes('.')) {
    text = text.replace(/0+$/, '').replace(/\.$/, '')
  }
  return group(text)
}

/** The break in one plain sentence. */
export function breakSentence(b: Pick<Break, 'internalPosition' | 'settlementPosition' | 'difference'>): string {
  if (b.settlementPosition === null) {
    return `The clearing house settled none of our ${amount(b.internalPosition ?? '0')} shares.`
  }
  if (b.internalPosition === null) {
    return `The clearing house settled ${amount(b.settlementPosition)} shares we have no trades for.`
  }
  const direction = isNegative(b.difference) ? 'fewer' : 'more'
  return `Our ledger has ${amount(b.difference)} ${direction} shares than were settled.`
}
