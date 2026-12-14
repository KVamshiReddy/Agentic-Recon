import { describe, expect, it } from 'vitest'
import { group, isNegative, isZero, signed, splitAtSettlement } from './decimal'

describe('splitAtSettlement', () => {
  it('splits an 8dp ledger figure at 2dp', () => {
    expect(splitAtSettlement('12.34567891')).toEqual({ kept: '12.34', dropped: '567891' })
  })
  it('pads short fractions', () => {
    expect(splitAtSettlement('5')).toEqual({ kept: '5.00', dropped: '000000' })
    expect(splitAtSettlement('5.1')).toEqual({ kept: '5.10', dropped: '000000' })
  })
  it('keeps the sign of negative values', () => {
    expect(splitAtSettlement('-0.00456789')).toEqual({ kept: '-0.00', dropped: '456789' })
  })
})

describe('zero and sign', () => {
  it('detects zero in any form', () => {
    expect(isZero('0')).toBe(true)
    expect(isZero('0.00000000')).toBe(true)
    expect(isZero('-0.00')).toBe(true)
    expect(isZero('0.00000001')).toBe(false)
  })
  it('treats negative zero as not negative', () => {
    expect(isNegative('-0.00')).toBe(false)
    expect(isNegative('-0.01')).toBe(true)
  })
})

describe('formatting', () => {
  it('groups thousands without touching the fraction', () => {
    expect(group('1234567.12345678')).toBe('1,234,567.12345678')
    expect(group('-1000.5')).toBe('−1,000.5')
  })
  it('adds an explicit sign to differences', () => {
    expect(signed('0.00456789')).toBe('+0.00456789')
    expect(signed('-1.00000000')).toBe('−1.00000000')
    expect(signed('0.00000000')).toBe('0.00000000')
  })
})
