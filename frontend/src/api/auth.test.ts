import { describe, expect, it } from 'vitest'
import { authStateFrom, type AuthUser } from './auth'
import { csrfToken } from './client'

const alice: AuthUser = {
  username: 'alice',
  displayName: 'Alice Ng',
  company: { code: 'ACME', name: 'Acme Brokerage' },
  roles: ['OPERATOR'],
}

describe('authStateFrom', () => {
  it('treats a missing endpoint as sign-in switched off', () => {
    expect(authStateFrom(404, null)).toEqual({ status: 'disabled' })
  })
  it('treats 401 and 403 as signed out', () => {
    expect(authStateFrom(401, null)).toEqual({ status: 'signed-out' })
    expect(authStateFrom(403, null)).toEqual({ status: 'signed-out' })
  })
  it('reads the user from a 200', () => {
    expect(authStateFrom(200, alice)).toEqual({ status: 'signed-in', user: alice })
  })
  it('refuses to guess on anything else', () => {
    expect(() => authStateFrom(500, null)).toThrow()
  })
})

describe('csrfToken', () => {
  it('finds the XSRF-TOKEN cookie among others', () => {
    expect(csrfToken('theme=dark; XSRF-TOKEN=abc%3D123; other=1')).toBe('abc=123')
  })
  it('is null when the backend set none', () => {
    expect(csrfToken('theme=dark')).toBeNull()
    expect(csrfToken('')).toBeNull()
  })
})
