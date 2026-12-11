import { act, fireEvent, render, screen } from '@testing-library/react'
import { OAuthError, useAuth0 } from '@auth0/auth0-react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import Auth0App from './Auth0App'

vi.mock('@auth0/auth0-react', async (importOriginal) => ({
  ...await importOriginal<typeof import('@auth0/auth0-react')>(),
  useAuth0: vi.fn(),
}))

function mockAuth0(state: { isAuthenticated?: boolean; isLoading?: boolean; error?: Error }) {
  const auth0 = {
    isLoading: false,
    isAuthenticated: false,
    error: undefined,
    getAccessTokenSilently: vi.fn().mockResolvedValue('access-token'),
    loginWithRedirect: vi.fn().mockResolvedValue(undefined),
    logout: vi.fn().mockResolvedValue(undefined),
    ...state,
  }
  vi.mocked(useAuth0).mockReturnValue(auth0 as unknown as ReturnType<typeof useAuth0>)
  return auth0
}

function mockMe(status: number, body?: unknown) {
  const fetch = vi.fn((url: string) => Promise.resolve(url === '/api/me'
    ? new Response(body ? JSON.stringify(body) : null, { status, headers: { 'Content-Type': 'application/json' } })
    : new Response(JSON.stringify({ application: 'UP', database: 'UP' }), { status: 200 })))
  vi.stubGlobal('fetch', fetch)
  return fetch
}

beforeEach(() => window.history.replaceState({}, '', '/'))

describe('Auth0App (NTF-21 sign-in, NTF-16 sign-out)', () => {
  it('waits for Auth0 to restore the session after a refresh', () => {
    mockAuth0({ isLoading: true })
    render(<Auth0App />)
    expect(screen.getByRole('status')).toHaveTextContent('Loading your account…')
  })

  it('keeps the session after a refresh and loads the user with the access token', async () => {
    mockAuth0({ isAuthenticated: true })
    const fetch = mockMe(200, { name: 'Marie Dubois', role: 'EMPLOYEE' })
    render(<Auth0App />)

    expect(await screen.findByText('Marie Dubois')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/me', expect.objectContaining({
      headers: { Authorization: 'Bearer access-token' },
    }))
  })

  it('sends staff to Auth0 Universal Login with the email pre-filled', async () => {
    window.history.replaceState({}, '', '/sign-in')
    const auth0 = mockAuth0({})
    mockMe(401)
    render(<Auth0App />)

    fireEvent.change(await screen.findByLabelText('Email'), { target: { value: 'marie.dubois@sunlife.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(auth0.loginWithRedirect).toHaveBeenCalledExactlyOnceWith({
      authorizationParams: { login_hint: 'marie.dubois@sunlife.com', prompt: 'login' },
    })
  })

  it('shows a failed Auth0 sign-in on the sign-in page', async () => {
    window.history.replaceState({}, '', '/?error=access_denied&error_description=Denied&state=abc')
    mockAuth0({ error: new OAuthError('access_denied', 'Denied') })
    const fetch = mockMe(401)
    render(<Auth0App />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Sign-in was cancelled or access was denied.')
    expect(window.location.pathname).toBe('/sign-in')
    expect(fetch).toHaveBeenCalledWith('/api/me', expect.not.objectContaining({ headers: expect.anything() }))
  })

  it('ends the Auth0 session and returns a staff member to the sign-in page', async () => {
    const auth0 = mockAuth0({ isAuthenticated: true })
    mockMe(200, { name: 'Marie Dubois', role: 'EMPLOYEE' })
    render(<Auth0App />)

    fireEvent.click(await screen.findByRole('button', { name: 'Sign out' }))
    expect(auth0.logout).toHaveBeenCalledExactlyOnceWith({
      logoutParams: { returnTo: `${window.location.origin}/sign-in` },
    })
  })

  it('reloads a page restored by the Back button so it checks the session again', () => {
    mockAuth0({ isLoading: true })
    const reload = vi.fn()
    const original = window.location
    Object.defineProperty(window, 'location', { configurable: true, value: { ...original, reload } })
    try {
      render(<Auth0App />)
      act(() => {
        window.dispatchEvent(new Event('pageshow'))
        const restored = new Event('pageshow') as PageTransitionEvent
        Object.defineProperty(restored, 'persisted', { value: true })
        window.dispatchEvent(restored)
      })
      expect(reload).toHaveBeenCalledTimes(1)
    } finally {
      Object.defineProperty(window, 'location', { configurable: true, value: original })
    }
  })
})
