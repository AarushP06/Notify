import { render, screen, within } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import App from './App'

it.each(['CLIENT', 'EMPLOYEE', 'MANAGER', 'guest'])('protects the support route for %s', async role => {
  window.history.replaceState({}, '', '/support/new')
  vi.stubGlobal('fetch', vi.fn().mockImplementation((url: string) => Promise.resolve(new Response(
    JSON.stringify(url === '/api/me' ? { name: 'Synthetic', role } : { application: 'UP', database: 'UP' }),
    { status: role === 'guest' ? 401 : 200, headers: { 'Content-Type': 'application/json' } },
  ))))
  render(<App />)
  const title = role === 'CLIENT' ? 'Submit a support ticket' : role === 'guest' ? 'Client sign in required' : 'Access denied'
  expect(await screen.findByRole('heading', { name: title })).toBeInTheDocument()
  if (role === 'CLIENT') {
    expect(within(screen.getByRole('navigation', { name: 'Public navigation' }))
      .getByRole('link', { name: title })).toHaveAttribute('href', '/support/new')
  } else expect(screen.queryByLabelText(/Subject/)).not.toBeInTheDocument()
})
