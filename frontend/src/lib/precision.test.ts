import { describe, expect, it } from 'vitest'
import { DEFAULT_PRECISION, exampleTrade, placesText } from './precision'

describe('exampleTrade', () => {
  it('matches the classic 8dp against 2dp example', () => {
    expect(exampleTrade(DEFAULT_PRECISION)).toEqual({
      ledger: '0.26392188',
      settled: '0.26',
      difference: '0.00392188',
    })
  })
  it('follows a 6dp ledger settling at 2dp, rounding down', () => {
    expect(exampleTrade({ ledger: 6, settlement: 2, rounding: 'DOWN' })).toEqual({
      ledger: '0.263922',
      settled: '0.26',
      difference: '0.003922',
    })
  })
  it('follows whole-share settlement', () => {
    expect(exampleTrade({ ledger: 4, settlement: 0, rounding: 'HALF_UP' }, '500.00')).toEqual({
      ledger: '2.6392',
      settled: '3',
      difference: '-0.3608',
    })
  })
})

describe('placesText', () => {
  it('reads naturally', () => {
    expect(placesText(8)).toBe('8 decimal places')
    expect(placesText(1)).toBe('1 decimal place')
    expect(placesText(0)).toBe('whole shares')
  })
})
