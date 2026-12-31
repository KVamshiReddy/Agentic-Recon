import { describe, expect, it } from 'vitest'
import { group, isNegative, isZero, multiply, roundDecimal, roundHalfUp, signed, splitAtSettlement, subtract } from './decimal'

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
  it('works at other precisions', () => {
    expect(splitAtSettlement('1.123456', 6, 2)).toEqual({ kept: '1.12', dropped: '3456' })
    expect(splitAtSettlement('3.4', 4, 0)).toEqual({ kept: '3', dropped: '4000' })
    expect(splitAtSettlement('1.25', 2, 4)).toEqual({ kept: '1.2500', dropped: '' })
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

describe('roundHalfUp', () => {
  it('rounds to 2dp like the clearing house', () => {
    expect(roundHalfUp('54.07827894', 2)).toBe('54.08')
    expect(roundHalfUp('49.19292692', 2)).toBe('49.19')
    expect(roundHalfUp('0.26392188', 2)).toBe('0.26')
  })
  it('rounds a 5 up, away from zero', () => {
    expect(roundHalfUp('1.005', 2)).toBe('1.01')
    expect(roundHalfUp('-1.005', 2)).toBe('-1.01')
    expect(roundHalfUp('9.995', 2)).toBe('10.00')
  })
  it('handles whole numbers and zero', () => {
    expect(roundHalfUp('7', 2)).toBe('7.00')
    expect(roundHalfUp('0.004', 2)).toBe('0.00')
    expect(roundHalfUp('-0.004', 2)).toBe('0.00')
  })
})

describe('roundDecimal', () => {
  it('follows each rounding rule like Java BigDecimal', () => {
    expect(roundDecimal('1.125', 2, 'UP')).toBe('1.13')
    expect(roundDecimal('1.129', 2, 'DOWN')).toBe('1.12')
    expect(roundDecimal('-1.121', 2, 'CEILING')).toBe('-1.12')
    expect(roundDecimal('-1.121', 2, 'FLOOR')).toBe('-1.13')
    expect(roundDecimal('1.125', 2, 'HALF_DOWN')).toBe('1.12')
    expect(roundDecimal('1.125', 2, 'HALF_EVEN')).toBe('1.12')
    expect(roundDecimal('1.135', 2, 'HALF_EVEN')).toBe('1.14')
  })
  it('rounds to whole numbers', () => {
    expect(roundDecimal('3.4', 0, 'HALF_UP')).toBe('3')
    expect(roundDecimal('7.5', 0, 'HALF_UP')).toBe('8')
  })
  it('pads when the value is already precise enough', () => {
    expect(roundDecimal('2.5', 4, 'DOWN')).toBe('2.5000')
  })
})

describe('subtract', () => {
  it('is exact at the given precision', () => {
    expect(subtract('0.26392188', '0.26', 8)).toBe('0.00392188')
    expect(subtract('7.5', '8', 4)).toBe('-0.5000')
  })
})

describe('multiply', () => {
  it('is exact', () => {
    expect(multiply('0.26392188', '189.45')).toBe('50.0000001660')
    expect(multiply('0.1', '3')).toBe('0.3')
    expect(multiply('2', '3')).toBe('6')
  })
})
