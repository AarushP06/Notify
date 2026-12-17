import { render, screen, within } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App'

function respond(role: string, extra: Record<string, unknown> = {}) {
  vi.stubGlobal('fetch', vi.fn().mockImplementation((url: string) => {
    const body = url === '/api/me' ? { name: 'Synthetic', role }
      : url in extra ? extra[url] : { application: 'UP', database: 'UP' }
    return Promise.resolve(new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } }))
  }))
}

afterEach(() => window.history.replaceState({}, '', '/'))

it('opens the support inbox for a manager', async () => {
  window.history.replaceState({}, '', '/support')
  respond('MANAGER', { '/api/support-tickets?view=open': [] })
  render(<App />)
  expect(await screen.findByRole('heading', { name: 'Support tickets' })).toBeInTheDocument()
})

it('tells an employee that managers answer support tickets', async () => {
  window.history.replaceState({}, '', '/support')
  respond('EMPLOYEE')
  render(<App />)
  expect(await screen.findByText('Client support tickets are answered by managers.')).toBeInTheDocument()
})

it('sends a client\'s /support to their own tickets and shows the new-reply count in the navigation', async () => {
  window.history.replaceState({}, '', '/support')
  respond('CLIENT', { '/api/clients/me/support-tickets': { unreadCount: 2, tickets: [] } })
  render(<App />)

  expect(await screen.findByRole('heading', { name: 'My support tickets' })).toBeInTheDocument()
  expect(window.location.pathname).toBe('/support/tickets')
  const nav = within(screen.getByRole('navigation', { name: 'Public navigation' }))
  expect(await nav.findByRole('link', { name: 'My support tickets, 2 with a new reply' })).toHaveAttribute('href', '/support/tickets')
})
