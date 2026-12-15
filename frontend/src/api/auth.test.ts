import { describe, expect, it } from 'vitest'
import { authStateFrom, type AuthUser, isAdmin, isOperator, isPlatformAdmin } from './auth'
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

describe('roles', () => {
  const person = (roles: string[]) => ({
    username: 'u',
    displayName: 'U',
    company: { code: 'ACME', name: 'Acme' },
    roles,
  })

  it('treats an admin as an operator too', () => {
    expect(isAdmin(person(['ADMIN']))).toBe(true)
    expect(isOperator(person(['ADMIN']))).toBe(true)
  })

  it('gives an operator no admin rights', () => {
    expect(isOperator(person(['OPERATOR']))).toBe(true)
    expect(isAdmin(person(['OPERATOR']))).toBe(false)
  })

  it('gives an agent key neither', () => {
    expect(isOperator(person(['AGENT']))).toBe(false)
    expect(isAdmin(person(['AGENT']))).toBe(false)
  })

  it('knows the platform admin', () => {
    expect(isPlatformAdmin(person(['ADMIN', 'PLATFORM_ADMIN']))).toBe(true)
    expect(isPlatformAdmin(person(['ADMIN']))).toBe(false)
    expect(isPlatformAdmin(null)).toBe(false)
  })
})
