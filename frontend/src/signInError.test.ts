import { OAuthError } from '@auth0/auth0-react'
import { describe, expect, it } from 'vitest'
import { signInErrorMessage } from './signInError'

describe('NTF-21 sign-in error messages', () => {
  it('has no message without an error', () => {
    expect(signInErrorMessage(undefined)).toBeNull()
  })

  it.each([
    ['access_denied', 'Sign-in was cancelled or access was denied.'],
    ['unauthorized', 'This account is blocked.'],
    ['login_required', 'Sign-in was not completed.'],
    ['temporarily_unavailable', 'Sign-in is unavailable right now.'],
  ])('explains the Auth0 error %s', (code, start) => {
    expect(signInErrorMessage(new OAuthError(code, 'technical detail'))).toMatch(new RegExp('^' + start))
  })

  it('does not show Auth0 technical descriptions', () => {
    const message = signInErrorMessage(new OAuthError('invalid_request', 'Parameter redirect_uri is invalid'))
    expect(message).toBe('We could not sign you in. Please try again.')
  })

  it('explains an expired or reused sign-in', () => {
    expect(signInErrorMessage(new Error('Invalid state'))).toBe('Your sign-in session expired. Please try again.')
  })
})
