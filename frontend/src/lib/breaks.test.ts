import { describe, expect, it } from 'vitest'
import { breakSentence, canMoveTo, isOpen } from './breaks'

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

describe('breakSentence', () => {
  it('says which side has more', () => {
    expect(breakSentence({ internalPosition: '0.52784376', settlementPosition: '0.26', difference: '0.26784376' })).toBe(
      'Our ledger has 0.26784376 more shares than were settled.',
    )
    expect(breakSentence({ internalPosition: '1.00000000', settlementPosition: '2.00', difference: '-1.00000000' })).toBe(
      'Our ledger has 1 fewer shares than were settled.',
    )
  })

  it('says when one side has nothing', () => {
    expect(breakSentence({ internalPosition: '1200.50000000', settlementPosition: null, difference: '1200.50000000' })).toBe(
      'The clearing house settled none of our 1,200.5 shares.',
    )
    expect(breakSentence({ internalPosition: null, settlementPosition: '10.00', difference: '-10.00' })).toBe(
      'The clearing house settled 10 shares we have no trades for.',
    )
  })
})
