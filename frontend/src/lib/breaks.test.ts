import { describe, expect, it } from 'vitest'
import { canMoveTo, isOpen } from './breaks'

describe('break transitions (mirror of the backend state machine)', () => {
  it('lets an operator review, escalate or close a detected break', () => {
    expect(canMoveTo('DETECTED', 'UNDER_REVIEW')).toBe(true)
    expect(canMoveTo('DETECTED', 'ESCALATED')).toBe(true)
    expect(canMoveTo('DETECTED', 'CLOSED')).toBe(true)
  })
  it('does not put a break under review twice', () => {
    expect(canMoveTo('UNDER_REVIEW', 'UNDER_REVIEW')).toBe(false)
  })
  it('lets an escalated break go back under review', () => {
    expect(canMoveTo('ESCALATED', 'UNDER_REVIEW')).toBe(true)
  })
  it('treats resolved states as final', () => {
    for (const s of ['AUTO_RESOLVED', 'CLOSED', 'SUPERSEDED'] as const) {
      expect(canMoveTo(s, 'UNDER_REVIEW')).toBe(false)
      expect(canMoveTo(s, 'CLOSED')).toBe(false)
      expect(isOpen(s)).toBe(false)
    }
  })
})
