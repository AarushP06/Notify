import { fireEvent, render, screen } from '@testing-library/react'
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

    expect(await screen.findByText('No transfers are waiting for review.')).toBeInTheDocument()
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
