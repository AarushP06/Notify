import { fireEvent, render, screen } from '@testing-library/react'
import { beforeEach, expect, it, vi } from 'vitest'
import App from './App'

beforeEach(() => window.history.replaceState({}, '', '/reports'))

it.each(['EMPLOYEE', 'MANAGER'])('opens Reports with the existing %s navigation', async role => {
  vi.stubGlobal('fetch', vi.fn((url: string) => Promise.resolve(new Response(JSON.stringify(url === '/api/me'
    ? { name: 'Synthetic staff', role } : { application: 'UP', database: 'UP' }), { status: 200 }))))
  render(<App />)
  expect(await screen.findByRole('heading', { name: 'Search report' })).toBeVisible()
  expect(screen.getByRole('link', { name: /^Reports$/ })).toHaveClass('active')
  expect(screen.getByLabelText('Start date')).toBeVisible()
})

it('passes the staff token from the app to the existing notice search so executions have an owner', async () => {
  window.history.replaceState({}, '', '/search')
  const fetch = vi.fn((url: string) => Promise.resolve(new Response(JSON.stringify(url === '/api/me'
    ? { name: 'Synthetic employee', role: 'EMPLOYEE' } : url === '/api/status'
      ? { application: 'UP', database: 'UP' } : { name: 'Fictional', total: 0, notices: [] }), { status: 200 })))
  vi.stubGlobal('fetch', fetch)
  render(<App clientAuth={{ getAccessToken: async () => 'synthetic-token', signIn: async () => null, signOut: vi.fn() }} />)
  await screen.findByRole('heading', { name: 'Search client records' })
  fireEvent.click(screen.getByRole('link', { name: 'Search public obituary notices' }))
  expect(screen.getByRole('heading', { name: 'Search public obituary notices' })).toBeVisible()
  fireEvent.change(screen.getByLabelText('Name of the person'), { target: { value: 'Fictional' } })
  fireEvent.click(screen.getByRole('button', { name: 'Search' }))
  await screen.findByText(/0 notices found for/)
  expect(fetch).toHaveBeenCalledWith('/api/public/notices?name=Fictional', expect.objectContaining({
    headers: { Accept: 'application/json', Authorization: 'Bearer synthetic-token' },
  }))
})
