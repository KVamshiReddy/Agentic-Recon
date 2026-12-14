import { describe, expect, it } from 'vitest'
import { isBusinessDay, nextBusinessDay, previousBusinessDay, whyNotBusinessDay } from './calendar'

const holidays = ['2026-12-25', '2027-01-01']

describe('business days', () => {
  it('skips weekends', () => {
    expect(isBusinessDay('2026-12-12', holidays)).toBe(false) // Saturday
    expect(nextBusinessDay('2026-12-11', holidays)).toBe('2026-12-14') // Fri -> Mon
    expect(previousBusinessDay('2026-12-14', holidays)).toBe('2026-12-11')
  })
  it('skips holidays', () => {
    expect(nextBusinessDay('2026-12-24', holidays)).toBe('2026-12-28')
    expect(previousBusinessDay('2027-01-04', holidays)).toBe('2026-12-31')
  })
  it('explains why a date is not a business day', () => {
    expect(whyNotBusinessDay('2026-12-13', holidays)).toContain('weekend')
    expect(whyNotBusinessDay('2026-12-25', holidays)).toContain('holiday')
    expect(whyNotBusinessDay('2026-12-14', holidays)).toBeNull()
  })
})
