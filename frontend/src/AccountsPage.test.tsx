import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import AccountsPage from './AccountsPage'
import type { Account } from './AccountsPage'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

const marie: Account = {
  id: '11111111-1111-1111-1111-111111111111', fullName: 'Marie Dubois', email: 'marie@sunlife.test',
  role: 'EMPLOYEE', language: 'FR', permissions: ['CLOSE_CASES'], status: 'ACTIVE',
}

type Handler = (url: string, init?: RequestInit) => Response | undefined

/** Answers GET /api/accounts with the given list, and anything else with the handler. */
function mockApi(list: Account[], handler: Handler = () => undefined) {
  const fetch = vi.fn((url: string, init?: RequestInit) => {
    const answer = handler(url, init)
    if (answer) return Promise.resolve(answer)
    if (url === '/api/accounts' && (!init?.method || init.method === 'GET')) return Promise.resolve(json(200, list))
    if (url.endsWith('/activity')) return Promise.resolve(json(200, []))
    return Promise.reject(new Error(`Unexpected request ${init?.method ?? 'GET'} ${url}`))
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

function sentBody(fetch: ReturnType<typeof mockApi>, method: string) {
  const call = fetch.mock.calls.find(([, init]) => init?.method === method)
  return call ? JSON.parse(String(call[1]?.body)) as Record<string, unknown> : undefined
}

function fill(label: string, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
}

describe('NTF-3 Manage User Accounts', () => {
  it('lists the accounts with their role and status', async () => {
    mockApi([marie])
    render(<AccountsPage />)

    const row = (await screen.findByText('Marie Dubois')).closest('tr')!
    expect(within(row).getByText('marie@sunlife.test')).toBeInTheDocument()
    expect(within(row).getByText('Employee')).toBeInTheDocument()
    expect(within(row).getByText('Active')).toBeInTheDocument()
    expect(within(row).getByText('Close cases')).toBeInTheDocument()
  })

  // Scenario 1: Create an account

  it('creates an account with a role', async () => {
    const created: Account = { ...marie, id: '2', fullName: 'Luc Bergeron', email: 'luc@sunlife.test', role: 'MANAGER', language: 'EN', permissions: ['APPROVE_TRANSFERS'] }
    const fetch = mockApi([], (url, init) => url === '/api/accounts' && init?.method === 'POST' ? json(201, created) : undefined)
    render(<AccountsPage />)
    await screen.findByText(/No accounts yet/)

    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
    fill('Full name', '  Luc Bergeron ')
    fill('Work email', 'luc@sunlife.test')
    fireEvent.change(screen.getByLabelText('Role'), { target: { value: 'MANAGER' } })
    fireEvent.click(screen.getByLabelText('Approve transfers'))
    const form = screen.getByRole('heading', { name: 'Create account' }).closest('form')!
    fireEvent.click(within(form).getByRole('button', { name: 'Create account' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Account created for Luc Bergeron as Manager')
    expect(sentBody(fetch, 'POST')).toEqual({
      fullName: 'Luc Bergeron', email: 'luc@sunlife.test', role: 'MANAGER', language: 'EN', permissions: ['APPROVE_TRANSFERS'],
    })
    expect(screen.queryByRole('heading', { name: 'Create account' })).not.toBeInTheDocument()
  })

  it('sends the access token when signed in with Auth0', async () => {
    const fetch = mockApi([])
    render(<AccountsPage getAccessToken={() => Promise.resolve('manager-token')} />)
    await screen.findByText(/No accounts yet/)

    const headers = fetch.mock.calls[0][1]?.headers as Headers
    expect(headers.get('Authorization')).toBe('Bearer manager-token')
  })

  // Scenario 2: Change a role

  it('changes the role of an existing account and says when it applies', async () => {
    const fetch = mockApi([marie], (url, init) =>
      url === `/api/accounts/${marie.id}` && init?.method === 'PUT' ? json(200, { ...marie, role: 'MANAGER' }) : undefined)
    render(<AccountsPage />)

    fireEvent.click(await screen.findByRole('button', { name: 'Edit Marie Dubois' }))
    expect(screen.getByLabelText('Full name')).toHaveValue('Marie Dubois')
    expect(screen.getByLabelText('Role')).toHaveValue('EMPLOYEE')
    expect(screen.getByLabelText('Close cases')).toBeChecked()

    fireEvent.change(screen.getByLabelText('Role'), { target: { value: 'MANAGER' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))

    expect(await screen.findByRole('status')).toHaveTextContent('the new role applies at their next sign-in')
    expect(sentBody(fetch, 'PUT')).toMatchObject({ role: 'MANAGER', email: 'marie@sunlife.test' })
  })

  it('shows the activity history of an account', async () => {
    mockApi([marie], (url) => url.endsWith('/activity')
      ? json(200, [{ action: 'ACCOUNT_CREATED', details: 'Created as EMPLOYEE', performedBy: 'Luc Bergeron', occurredAt: '2026-12-07T15:00:00Z' }])
      : undefined)
    render(<AccountsPage />)

    fireEvent.click(await screen.findByRole('button', { name: 'Edit Marie Dubois' }))
    const history = screen.getByRole('region', { name: 'Activity history' })
    expect(await within(history).findByText('Account created')).toBeInTheDocument()
    expect(within(history).getByText(/Luc Bergeron/)).toBeInTheDocument()
  })

  // Scenario 3: Invalid or duplicate email

  it('refuses an invalid email in the form without sending it', async () => {
    const fetch = mockApi([])
    render(<AccountsPage />)
    await screen.findByText(/No accounts yet/)

    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
    fill('Full name', 'Sam Roy')
    fill('Work email', 'sam@sunlife')
    fireEvent.change(screen.getByLabelText('Role'), { target: { value: 'EMPLOYEE' } })
    const form = screen.getByRole('heading', { name: 'Create account' }).closest('form')!
    fireEvent.click(within(form).getByRole('button', { name: 'Create account' }))

    expect(await screen.findByText('Enter a valid email, like name@sunlife.com.')).toBeInTheDocument()
    expect(screen.getByLabelText('Work email')).toHaveAttribute('aria-invalid', 'true')
    expect(fetch.mock.calls.some(([, init]) => init?.method === 'POST')).toBe(false)
  })

  it('lists every missing field', async () => {
    mockApi([])
    render(<AccountsPage />)
    await screen.findByText(/No accounts yet/)

    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
    const form = screen.getByRole('heading', { name: 'Create account' }).closest('form')!
    fireEvent.click(within(form).getByRole('button', { name: 'Create account' }))

    expect(await screen.findByText('Enter the full name.')).toBeInTheDocument()
    expect(screen.getByText('Enter the work email.')).toBeInTheDocument()
    expect(screen.getByText('Choose a role.')).toBeInTheDocument()
  })

  it('shows the server message when the email is already used', async () => {
    mockApi([marie], (url, init) => url === '/api/accounts' && init?.method === 'POST'
      ? json(409, { title: 'Email already used', fieldErrors: { email: 'This email is already used by another account.' } })
      : undefined)
    render(<AccountsPage />)
    await screen.findByText('Marie Dubois')

    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
    fill('Full name', 'Marie Copy')
    fill('Work email', 'MARIE@sunlife.test')
    fireEvent.change(screen.getByLabelText('Role'), { target: { value: 'EMPLOYEE' } })
    const form = screen.getByRole('heading', { name: 'Create account' }).closest('form')!
    fireEvent.click(within(form).getByRole('button', { name: 'Create account' }))

    expect(await screen.findByText('This email is already used by another account.')).toBeInTheDocument()
    // The form stays open with what the manager typed, so they can correct it.
    expect(screen.getByLabelText('Full name')).toHaveValue('Marie Copy')
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('explains that nothing was saved when Auth0 is unavailable', async () => {
    mockApi([], (_url, init) => init?.method === 'POST' ? json(503, { title: 'Account service unavailable' }) : undefined)
    render(<AccountsPage />)
    await screen.findByText(/No accounts yet/)

    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
    fill('Full name', 'Sam Roy')
    fill('Work email', 'sam@sunlife.test')
    fireEvent.change(screen.getByLabelText('Role'), { target: { value: 'EMPLOYEE' } })
    const form = screen.getByRole('heading', { name: 'Create account' }).closest('form')!
    fireEvent.click(within(form).getByRole('button', { name: 'Create account' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Nothing was changed')
  })

  it('offers to try again when the list cannot be loaded', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(json(500)).mockResolvedValue(json(200, [marie])))
    render(<AccountsPage />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Accounts could not be loaded')
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.getByText('Marie Dubois')).toBeInTheDocument())
  })
})
