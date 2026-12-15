import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import InvestigationsPage from './InvestigationsPage'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

const base = { clientName: 'Jean Tremblay', policyNumber: 'L-48213', score: 94, outcome: null, createdAt: '2026-12-15T15:00:00Z' }
const pending = { ...base, id: '00000000-0000-0000-0000-000000004611', caseNumber: 1042, matchStatus: 'PENDING', status: 'IN_REVIEW' }
const confirmed = { ...base, id: '00000000-0000-0000-0000-000000004612', caseNumber: 1043, clientName: 'Chantal Tremblay',
  policyNumber: 'L-48214', score: 96, matchStatus: 'CONFIRMED', status: 'IN_REVIEW' }
const dismissed = { ...base, id: '00000000-0000-0000-0000-000000004613', caseNumber: 1044, score: 41,
  matchStatus: 'DISMISSED', status: 'IN_REVIEW' }
const closed = { ...confirmed, id: '00000000-0000-0000-0000-000000004614', caseNumber: 1045, status: 'CLOSED',
  outcome: 'DEATH_CONFIRMED' }

function renderPage(...responses: (Response | Error)[]) {
  const fetch = vi.fn()
  for (const response of responses) {
    if (response instanceof Error) fetch.mockRejectedValueOnce(response)
    else fetch.mockResolvedValueOnce(response)
  }
  vi.stubGlobal('fetch', fetch)
  render(<MemoryRouter><InvestigationsPage /></MemoryRouter>)
  return fetch
}

function row(caseNumber: number) {
  return screen.getByText(`#${caseNumber}`).closest('tr')!
}

beforeEach(() => vi.unstubAllGlobals())

describe('Scenario 1: see existing cases', () => {
  it('lists the cases in the order the API gives (newest first) with their details', async () => {
    const fetch = renderPage(json(200, [closed, pending]))
    await screen.findByText('#1045')
    const rows = screen.getAllByRole('row').slice(1)
    expect(rows.map((tr) => within(tr).getAllByRole('cell')[0].textContent)).toEqual(['#1045', '#1042'])
    expect(within(row(1042)).getByText('Jean Tremblay')).toBeInTheDocument()
    expect(within(row(1042)).getByText('Policy L-48213')).toBeInTheDocument()
    expect(within(row(1042)).getByText('94%')).toBeInTheDocument()
    expect(within(row(1042)).getByText('Pending')).toBeInTheDocument()
    expect(within(row(1042)).getByText('Open')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/investigations', expect.objectContaining({ cache: 'no-store' }))
  })
})

describe('Scenario 2: open a case from the list', () => {
  it('links each row to its own match review and case details', async () => {
    renderPage(json(200, [pending, confirmed]))
    await screen.findByText('#1042')
    expect(screen.getByRole('link', { name: 'Assess match for case 1042' }))
      .toHaveAttribute('href', `/investigations/matches/${pending.id}`)
    expect(screen.getByRole('link', { name: 'Open case 1042' })).toHaveAttribute('href', `/investigations/${pending.id}`)
    expect(screen.getByRole('link', { name: 'Open case 1043' })).toHaveAttribute('href', `/investigations/${confirmed.id}`)
  })
})

describe('Scenario 3: correct statuses', () => {
  it('shows each status and offers a final match for viewing only', async () => {
    renderPage(json(200, [closed, dismissed, confirmed, pending]))
    await screen.findByText('#1045')
    expect(within(row(1045)).getByText('Confirmed')).toBeInTheDocument()
    expect(within(row(1045)).getByText('Closed · death confirmed')).toBeInTheDocument()
    expect(within(row(1044)).getByText('Dismissed')).toBeInTheDocument()
    expect(within(row(1043)).getByText('Confirmed')).toBeInTheDocument()
    expect(within(row(1043)).getByText('Open')).toBeInTheDocument()
    expect(within(row(1042)).getByText('Pending')).toBeInTheDocument()

    for (const caseNumber of [1043, 1044, 1045]) {
      expect(within(row(caseNumber)).queryByText('Assess match')).not.toBeInTheDocument()
      expect(within(row(caseNumber)).getByRole('link', { name: `View match for case ${caseNumber}` })).toBeInTheDocument()
    }
    expect(within(row(1042)).getByText('Assess match')).toBeInTheDocument()
  })
})

describe('Scenario 4: nothing to show', () => {
  it('explains that there are no cases yet', async () => {
    renderPage(json(200, []))
    expect(await screen.findByText(/There are no investigation cases yet/)).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })
})

describe('Scenario 5: list cannot be loaded', () => {
  it('shows an error and reloads the list with Try again', async () => {
    renderPage(new TypeError('Failed to fetch'), json(200, [pending]))
    expect(await screen.findByRole('alert')).toHaveTextContent('The investigations could not be loaded.')
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('#1042')).toBeInTheDocument()
  })

  it('also treats a server error as not loaded', async () => {
    renderPage(json(503))
    expect(await screen.findByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })
})
