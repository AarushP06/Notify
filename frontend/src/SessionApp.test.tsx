import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import SessionApp from './SessionApp'
import { readSession, saveSession } from './session'

const generatedPassword = `Aa1${crypto.randomUUID()}`
const staffToken = `t-${crypto.randomUUID()}`

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

/** A backend where /api/me answers for `token` only, and /api/auth/sign-in returns `signIn`. */
function mockBackend(token: string, signIn: Response = json(200, { accessToken: token, expiresIn: 3600 })) {
  const fetch = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/auth/sign-in') return Promise.resolve(signIn.clone())
    if (url === '/api/me') {
      const authorization = (init?.headers as Record<string, string> | undefined)?.Authorization
      return Promise.resolve(authorization === `Bearer ${token}`
        ? json(200, { name: 'Marie Dubois', role: 'EMPLOYEE' })
        : json(401))
    }
    if (url === '/api/status') return Promise.resolve(json(200, { application: 'UP', database: 'UP' }))
    return Promise.reject(new Error(`Unexpected request ${url}`))
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

function mockLocation() {
  const assign = vi.fn()
  const replace = vi.fn()
  vi.stubGlobal('location', { ...window.location, assign, replace, reload: vi.fn() })
  return { assign, replace }
}

beforeEach(() => window.history.replaceState({}, '', '/sign-in'))
afterEach(() => {
  window.localStorage.clear()
  vi.useRealTimers()
})

describe('SessionApp (NTF-57 seamless sign-in)', () => {
  it('signs a staff member in on Notify and opens their dashboard', async () => {
    const fetch = mockBackend(staffToken)
    render(<SessionApp />)

    fireEvent.change(await screen.findByLabelText('Email'), { target: { value: 'marie.dubois@sunlife.com' } })
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: generatedPassword } })
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('heading', { name: 'Home', level: 1 })).toBeInTheDocument()
    expect(screen.getByText('Marie Dubois')).toBeInTheDocument()
    expect(window.location.pathname).toBe('/')
    expect(fetch).toHaveBeenCalledWith('/api/me', expect.objectContaining({
      headers: { Authorization: `Bearer ${staffToken}` },
    }))
    expect(readSession()?.accessToken).toBe(staffToken)
  })

  it('stays on the sign-in page after wrong credentials, without a session', async () => {
    mockBackend(staffToken, json(401, { detail: 'The email or password is incorrect.' }))
    render(<SessionApp />)

    fireEvent.change(await screen.findByLabelText('Email'), { target: { value: 'marie.dubois@sunlife.com' } })
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: generatedPassword } })
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The email or password is incorrect.')
    expect(window.location.pathname).toBe('/sign-in')
    expect(readSession()).toBeNull()
  })

  it('does not get stuck on "Signing in…" when Notify refuses the new token', async () => {
    // Auth0 accepts the password, but /api/me answers 401 (e.g. a wrong AUTH0_AUDIENCE).
    mockBackend(`other-${staffToken}`, json(200, { accessToken: staffToken, expiresIn: 3600 }))
    render(<SessionApp />)

    fireEvent.change(await screen.findByLabelText('Email'), { target: { value: 'marie.dubois@sunlife.com' } })
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: generatedPassword } })
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Your sign-in worked, but Notify could not open your account.')
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled()
    expect(window.location.pathname).toBe('/sign-in')
    expect(readSession()).toBeNull()
  })

  it('keeps a staff member signed in after a reload', async () => {
    window.history.replaceState({}, '', '/')
    saveSession({ accessToken: staffToken, expiresAt: Date.now() + 60_000 })
    mockBackend(staffToken)
    render(<SessionApp />)

    expect(await screen.findByRole('heading', { name: 'Home', level: 1 })).toBeInTheDocument()
  })

  it('signs out to the Notify sign-in page and forgets the token', async () => {
    window.history.replaceState({}, '', '/')
    saveSession({ accessToken: staffToken, expiresAt: Date.now() + 60_000 })
    mockBackend(staffToken)
    const location = mockLocation()
    render(<SessionApp />)

    fireEvent.click(await screen.findByRole('button', { name: 'Sign out' }))

    expect(readSession()).toBeNull()
    expect(location.replace).toHaveBeenCalledExactlyOnceWith('/sign-in')
  })
})

describe('SessionApp session expiry', () => {
  it('clears the token and goes to /sign-in when it expires', () => {
    vi.useFakeTimers()
    window.history.replaceState({}, '', '/')
    saveSession({ accessToken: staffToken, expiresAt: Date.now() + 5_000 })
    mockBackend(staffToken)
    const location = mockLocation()
    render(<SessionApp />)

    act(() => { vi.advanceTimersByTime(4_999) })
    expect(location.assign).not.toHaveBeenCalled()
    act(() => { vi.advanceTimersByTime(1) })
    expect(location.assign).toHaveBeenCalledExactlyOnceWith('/sign-in')
    expect(window.localStorage.getItem('notify.session')).toBeNull()
  })
})
