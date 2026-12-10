import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import TransferDestinationPage from './TransferDestinationPage'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

const savedDestination = {
  team: 'POLICY_ADMINISTRATION', teamLabel: 'Policy administration',
  method: 'SECURE_EMAIL', methodLabel: 'Secure email',
  address: 'policy.admin@sunlife.com', savedBy: 'Morgan Manager', savedAt: '2026-12-07T02:00:00Z',
}

function mockApi(current: Response, save?: Response) {
  const fetch = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/transfer-destinations/current') return Promise.resolve(current)
    if (url === '/api/transfer-destinations' && init?.method === 'POST' && save) return Promise.resolve(save)
    return Promise.reject(new Error(`Unexpected request ${url}`))
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

describe('Transfer destination page', () => {
  it('shows the current destination', async () => {
    mockApi(json(200, savedDestination))
    render(<TransferDestinationPage />)

    expect(await screen.findByLabelText('Delivery address')).toHaveValue('policy.admin@sunlife.com')
    expect(screen.getByLabelText('Destination team')).toHaveValue('POLICY_ADMINISTRATION')
    expect(screen.getByLabelText('Delivery method')).toHaveValue('SECURE_EMAIL')
    expect(screen.getByText('Changes apply to transfers approved after you save.')).toBeInTheDocument()
  })

  it('starts empty when no destination is saved yet', async () => {
    mockApi(json(404))
    render(<TransferDestinationPage />)
    expect(await screen.findByLabelText('Delivery address')).toHaveValue('')
  })

  it('offers a retry when the destination cannot be loaded', async () => {
    const fetch = vi.fn()
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(json(200, savedDestination))
    vi.stubGlobal('fetch', fetch)
    render(<TransferDestinationPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    expect(await screen.findByLabelText('Delivery address')).toHaveValue('policy.admin@sunlife.com')
  })
})

describe('Scenario 1: save a destination', () => {
  it('saves the team, method and address and confirms it', async () => {
    const saved = { ...savedDestination, team: 'CLAIMS', teamLabel: 'Claims', method: 'SFTP', address: 'sftp://files.sunlife.com/claims' }
    const fetch = mockApi(json(404), json(201, saved))
    render(<TransferDestinationPage />)

    fireEvent.change(await screen.findByLabelText('Destination team'), { target: { value: 'CLAIMS' } })
    fireEvent.change(screen.getByLabelText('Delivery method'), { target: { value: 'SFTP' } })
    fireEvent.change(screen.getByLabelText('Delivery address'), { target: { value: 'sftp://files.sunlife.com/claims' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save destination' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Transfers approved from now on go to Claims.')
    const [, init] = fetch.mock.calls.find(([url]) => url === '/api/transfer-destinations')!
    expect(JSON.parse(init!.body as string)).toEqual({ team: 'CLAIMS', method: 'SFTP', address: 'sftp://files.sunlife.com/claims' })
  })
})

describe('Scenario 2: invalid address', () => {
  it('does not save and explains the email format under the address', async () => {
    mockApi(json(200, savedDestination), json(400, {
      title: 'Invalid transfer destination',
      fieldErrors: { address: 'Enter a full email address, for example name@sunlife.com.' },
    }))
    render(<TransferDestinationPage />)

    const address = await screen.findByLabelText('Delivery address')
    fireEvent.change(address, { target: { value: 'policy.admin@sunlife' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save destination' }))

    expect(await screen.findByText('Enter a full email address, for example name@sunlife.com.')).toBeInTheDocument()
    expect(address).toHaveAttribute('aria-invalid', 'true')
    expect(address).toHaveAccessibleDescription('Enter a full email address, for example name@sunlife.com.')
    expect(address).toHaveValue('policy.admin@sunlife')
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('cancel puts back the saved destination and clears the error', async () => {
    mockApi(json(200, savedDestination), json(400, { fieldErrors: { address: 'Enter a full email address, for example name@sunlife.com.' } }))
    render(<TransferDestinationPage />)

    const address = await screen.findByLabelText('Delivery address')
    fireEvent.change(address, { target: { value: 'oops' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save destination' }))
    await screen.findByText('Enter a full email address, for example name@sunlife.com.')

    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(address).toHaveValue('policy.admin@sunlife.com')
    expect(address).not.toHaveAttribute('aria-invalid')
  })

  it('explains when the user is not allowed to change it', async () => {
    mockApi(json(200, savedDestination), json(403))
    render(<TransferDestinationPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Save destination' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Only a manager can change the transfer destination.')
  })
})

describe('Signed-in manager (Auth0)', () => {
  it('sends the access token when loading and saving the destination', async () => {
    const fetch = mockApi(json(404), json(201, savedDestination))
    const getAccessToken = vi.fn().mockResolvedValue('manager-token')
    render(<TransferDestinationPage getAccessToken={getAccessToken} />)

    fireEvent.change(await screen.findByLabelText('Delivery address'), { target: { value: 'policy.admin@sunlife.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save destination' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Destination saved.')

    const headers = fetch.mock.calls.map(([, init]) => new Headers(init?.headers).get('Authorization'))
    expect(headers).toEqual(['Bearer manager-token', 'Bearer manager-token'])
  })
})
