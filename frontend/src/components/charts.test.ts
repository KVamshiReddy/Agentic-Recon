import { describe, expect, it } from 'vitest'
import { niceTicks } from './charts'

describe('niceTicks', () => {
  it('starts at zero and covers the maximum with clean steps', () => {
    expect(niceTicks(7)).toEqual([0, 2, 4, 6, 8])
    expect(niceTicks(10)).toEqual([0, 5, 10])
    expect(niceTicks(1)).toEqual([0, 1])
    expect(niceTicks(3)).toEqual([0, 1, 2, 3])
    expect(niceTicks(0)).toEqual([0, 1])
  })
})
