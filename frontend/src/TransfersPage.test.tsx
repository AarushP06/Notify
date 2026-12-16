import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import TransfersPage from './TransfersPage'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

// The NTF-38 API response for one package.
const transfer = {
  id: 7, caseId: '00000000-0000-0000-0000-000000004612', caseNumber: 1043, status: 'PENDING_APPROVAL',
  requestedByName: 'Avery Employee', requestedAt: '2026-12-15T16:00:00Z',
  client: { policyNumber: 'L-48214', fullName: 'Chantal Tremblay', birthDate: '1955-02-03', city: 'Québec',
    dateOfDeath: '2026-10-18' },
  notice: { id: 2, fullName: 'Chantal Tremblay', deathDate: '2026-10-18', newspaper: 'Le Soleil',
    publishedOn: '2026-10-20', sourceUrl: null },
  investigation: { closingNote: 'Obituary and funeral home confirm it.', closedByName: 'Avery Employee',
    closedAt: '2026-12-15T15:00:00Z' },
  evidence: [{ kind: 'LINK', content: 'https://example.com/funeral-home', addedByName: 'Avery Employee',
    addedAt: '2026-12-14T15:00:00Z' }],
}

function renderPage() {
  render(<MemoryRouter><TransfersPage /></MemoryRouter>)
}

describe('Transfers page (NTF-38)', () => {
  it('lists the packages waiting for review with the client, notice and evidence', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, [transfer])))
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Case #1043 · Chantal Tremblay' })).toBeInTheDocument()
    expect(screen.getByText('Waiting for review')).toBeInTheDocument()
    expect(screen.getByText('L-48214')).toBeInTheDocument()
    expect(screen.getByText('2026-10-18')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Chantal Tremblay' })).toHaveAttribute('href', '/notices/2')
    expect(screen.getByText('https://example.com/funeral-home')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open the case' }))
      .toHaveAttribute('href', '/investigations/00000000-0000-0000-0000-000000004612')
    expect(screen.getByRole('link', { name: 'Set the transfer destination' })).toBeInTheDocument()
  })

  it('says when nothing is waiting', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, [])))
    renderPage()

    expect(await screen.findByText('No transfers have been prepared yet.')).toBeInTheDocument()
  })

  it('offers to try again when the list cannot be loaded', async () => {
    const fetch = vi.fn().mockResolvedValueOnce(json(503)).mockResolvedValueOnce(json(200, [transfer]))
    vi.stubGlobal('fetch', fetch)
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(await screen.findByRole('heading', { name: 'Case #1043 · Chantal Tremblay' })).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledTimes(2)
  })
})

describe('Approve or reject a transfer (NTF-33)', () => {
  const decided = (status: string, reason: string | null) => ({
    ...transfer, status, decision: { decidedByName: 'Morgan Manager', decidedAt: '2026-12-16T15:00:00Z', reason },
  })

  function mockDecision(answer: Response) {
    const fetch = vi.fn((url: string, init?: RequestInit) => {
      if (url === '/api/transfers' && !init?.method) return Promise.resolve(json(200, [transfer]))
      if (init?.method === 'POST') return Promise.resolve(answer)
      return Promise.reject(new Error(url))
    })
    vi.stubGlobal('fetch', fetch)
    return fetch
  }

  it('approves a transfer waiting for review (Scenario 1)', async () => {
    const fetch = mockDecision(json(200, decided('APPROVED', null)))
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Approve' }))

    expect(await screen.findByText(/Approved by Morgan Manager on/)).toBeInTheDocument()
    expect(screen.getByText('Approved', { selector: '.transfer-status' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/transfers/7/approve', expect.objectContaining({ method: 'POST' }))
  })

  it('rejects with the reason the manager gives (Scenario 2)', async () => {
    const fetch = mockDecision(json(200, decided('REJECTED', 'The birth year does not match.')))
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Reject' }))
    fireEvent.change(screen.getByLabelText('Reason for rejecting'), { target: { value: '  The birth year does not match. ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Confirm rejection' }))

    expect(await screen.findByText(/Rejected by Morgan Manager on .*: The birth year does not match\./)).toBeInTheDocument()
    const call = fetch.mock.calls.find(([url]) => url === '/api/transfers/7/reject')!
    expect(JSON.parse(call[1]!.body as string)).toEqual({ reason: 'The birth year does not match.' })
  })

  it('asks for a reason before rejecting, and sends nothing without one', async () => {
    const fetch = mockDecision(json(200, decided('REJECTED', 'x')))
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Reject' }))
    fireEvent.change(screen.getByLabelText('Reason for rejecting'), { target: { value: '   ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Confirm rejection' }))

    expect(screen.getByRole('alert')).toHaveTextContent('Give a reason for rejecting this transfer.')
    expect(fetch.mock.calls.some(([, init]) => init?.method === 'POST')).toBe(false)

    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.getByRole('button', { name: 'Approve' })).toBeInTheDocument()
  })

  it('shows the refusal when another manager decided first, and keeps the buttons', async () => {
    mockDecision(json(409, { detail: 'This transfer was already approved.', code: 'ALREADY_DECIDED' }))
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Approve' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('This transfer was already approved.')
    expect(screen.getByRole('button', { name: 'Approve' })).toBeEnabled()
  })

  it('shows decided transfers without the buttons', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, [decided('REJECTED', 'Wrong person.')])))
    renderPage()

    const card = (await screen.findByRole('heading', { name: 'Case #1043 · Chantal Tremblay' })).closest('article')!
    expect(within(card).getByText('Rejected', { selector: '.transfer-status' })).toBeInTheDocument()
    expect(within(card).getByText(/Rejected by Morgan Manager on .*: Wrong person\./)).toBeInTheDocument()
    expect(within(card).queryByRole('button')).not.toBeInTheDocument()
  })
})
