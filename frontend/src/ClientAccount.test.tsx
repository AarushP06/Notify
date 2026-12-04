import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ClientAccount, ClientAccountUnavailable } from './ClientAccount'
import { readAuth0Config } from './auth0Config'

const auth0 = vi.hoisted(() => ({
  isLoading: false,
  isAuthenticated: false,
  user: undefined as { email?: string } | undefined,
  loginWithRedirect: vi.fn(),
  logout: vi.fn(),
  getAccessTokenSilently: vi.fn(),
}))

vi.mock('@auth0/auth0-react', () => ({ useAuth0: () => auth0 }))

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const account = { id: 7, firstName: 'Alex', lastName: 'Tremblay', phoneNumber: null, createdAt: '2026-12-04T00:00:00Z' }

function signIn() {
  auth0.isAuthenticated = true
  auth0.user = { email: 'alex@example.test' }
}

beforeEach(() => {
  auth0.isLoading = false
  auth0.isAuthenticated = false
  auth0.user = undefined
  auth0.getAccessTokenSilently.mockResolvedValue('test-token')
})

describe('visitor who is not signed in', () => {
  it('links to the registration page', () => {
    render(<ClientAccount />)
    expect(screen.getByRole('link', { name: 'Create account' })).toHaveAttribute('href', '/register')
  })

  it('can sign in with an existing account', () => {
    render(<ClientAccount />)
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(auth0.loginWithRedirect).toHaveBeenCalledWith()
  })
})

describe('signed-in client', () => {
  it('sees their account, loaded with their Auth0 token', async () => {
    signIn()
    const fetch = vi.fn().mockResolvedValue(json(200, account))
    vi.stubGlobal('fetch', fetch)
    render(<ClientAccount />)
    expect(await screen.findByText('Welcome, Alex')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/clients/me', expect.objectContaining({
      headers: expect.objectContaining({ Authorization: 'Bearer test-token' }),
    }))
    fireEvent.click(screen.getByRole('button', { name: 'Sign out' }))
    expect(auth0.logout).toHaveBeenCalled()
  })

  it('is sent to registration when the sign-in has no client account', async () => {
    signIn()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 404 })))
    render(<ClientAccount />)
    expect(await screen.findByText('No client account for this sign-in')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Create account' })).toHaveAttribute('href', '/register')
  })

  it('offers a retry when the account cannot be loaded', async () => {
    signIn()
    const fetch = vi.fn()
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(json(200, account))
    vi.stubGlobal('fetch', fetch)
    render(<ClientAccount />)
    const alert = await screen.findByRole('alert')
    expect(within(alert).getByText('We could not load your account')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('Welcome, Alex')).toBeInTheDocument()
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2))
  })

  it('asks to sign in again when Auth0 cannot provide a token', async () => {
    signIn()
    auth0.getAccessTokenSilently.mockRejectedValue(Object.assign(new Error('Missing Refresh Token'), { error: 'missing_refresh_token' }))
    const fetch = vi.fn()
    vi.stubGlobal('fetch', fetch)
    render(<ClientAccount />)
    expect(await screen.findByText('Your session has ended')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Sign in again' }))
    expect(auth0.loginWithRedirect).toHaveBeenCalledWith()
    expect(fetch).not.toHaveBeenCalled()
  })
})

describe('configuration', () => {
  it('explains when Auth0 is not configured', () => {
    render(<ClientAccountUnavailable />)
    expect(screen.getByText('Registration is not configured')).toBeInTheDocument()
  })

  it('reads Auth0 settings only when all are present', () => {
    expect(readAuth0Config({})).toBeNull()
    expect(readAuth0Config({ VITE_AUTH0_DOMAIN: 'notify.ca.auth0.com', VITE_AUTH0_CLIENT_ID: 'abc' })).toBeNull()
    expect(readAuth0Config({
      VITE_AUTH0_DOMAIN: 'notify.ca.auth0.com', VITE_AUTH0_CLIENT_ID: 'abc', VITE_AUTH0_AUDIENCE: 'https://api.notify.local',
    })).toEqual({ domain: 'notify.ca.auth0.com', clientId: 'abc', audience: 'https://api.notify.local' })
  })
})
