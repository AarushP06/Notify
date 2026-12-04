import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'

function response(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

function mockApi(role: 'EMPLOYEE' | 'MANAGER' | 'CLIENT') {
  const names = { EMPLOYEE: 'Marie Dubois', MANAGER: 'Luc Bergeron', CLIENT: 'Casey Client' }
  const fetch = vi.fn((url: string) => {
    if (url === '/api/me') return Promise.resolve(response(200, { name: names[role], role }))
    if (url === '/api/status') return Promise.resolve(response(200, { application: 'UP', database: 'UP' }))
    return Promise.reject(new Error('Unexpected request'))
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

beforeEach(() => window.history.replaceState({}, '', '/'))

describe('NTF-11 app shell', () => {
  it('shows a client their My account placeholder', async () => {
    mockApi('CLIENT')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'My account' })).toBeInTheDocument()
    expect(screen.getByText('Coming soon')).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Main navigation' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Investigations' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Users' })).not.toBeInTheDocument()
  })

  it.each(['/investigations', '/accounts', '/transfers'])('redirects a client from %s to My account', async (path) => {
    window.history.replaceState({}, '', path)
    mockApi('CLIENT')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'My account' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/')
    expect(screen.queryByRole('link', { name: 'Investigations' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Users' })).not.toBeInTheDocument()
  })

  it('sends an employee from /accounts to access denied', async () => {
    window.history.replaceState({}, '', '/accounts')
    mockApi('EMPLOYEE')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/access-denied')
    expect(screen.queryByRole('link', { name: 'Users' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Back to home' })).toHaveAttribute('href', '/')
  })

  it('lets a manager open /accounts', async () => {
    window.history.replaceState({}, '', '/accounts')
    mockApi('MANAGER')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Users' })).toBeInTheDocument()
    expect(screen.getByText('Coming soon')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Users' })).toHaveClass('active')
  })

  it('shows Users in the manager menu only', async () => {
    mockApi('EMPLOYEE')
    render(<App />)
    expect(await screen.findByText('Marie Dubois')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Users' })).not.toBeInTheDocument()
    expect(screen.getByText('INSIGHTS')).toBeInTheDocument()

    cleanup()
    mockApi('MANAGER')
    render(<App />)
    expect(await screen.findByText('Luc Bergeron')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Users' })).toBeInTheDocument()
    expect(screen.getByText('ADMIN')).toBeInTheDocument()
  })

  it('shows a sign-in message after /api/me returns 401', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(401)))
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Please sign in' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Main navigation' })).not.toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'My account' })).not.toBeInTheDocument()
  })

  it('offers retry after /api/me fails and recovers', async () => {
    const fetch = vi.fn()
      .mockRejectedValueOnce(new TypeError('Network error'))
      .mockResolvedValueOnce(response(200, { name: 'Marie Dubois', role: 'EMPLOYEE' }))
      .mockResolvedValue(response(200, { application: 'UP', database: 'UP' }))
    vi.stubGlobal('fetch', fetch)
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Could not load your account' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('heading', { name: 'Home' })).toBeInTheDocument()
  })

  it('shows the retry state for a /api/me server error', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(500)))
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Could not load your account' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('stops waiting when /api/me times out', async () => {
    vi.useFakeTimers()
    try {
      vi.stubGlobal('fetch', vi.fn((_url: string, options: RequestInit) => new Promise((_resolve, reject) => {
        options.signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')))
      })))
      render(<App />)
      await act(async () => { await vi.advanceTimersByTimeAsync(5000) })
      expect(screen.getByRole('heading', { name: 'Could not load your account' })).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('shows page not found for an unknown path', async () => {
    window.history.replaceState({}, '', '/does-not-exist')
    mockApi('EMPLOYEE')
    render(<App />)
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  })

  it('keeps the status check and disabled sign-out control', async () => {
    const fetch = mockApi('EMPLOYEE')
    render(<App />)
    expect(await screen.findByText('System connected')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/status', expect.objectContaining({ cache: 'no-store' }))
    expect(screen.getByRole('button', { name: /sign out/i })).toBeDisabled()
    expect(screen.getByTitle('Sign-out comes with sign-in (NTF-21)')).toBeInTheDocument()
  })
})
