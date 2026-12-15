import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import InvestigationPage from './InvestigationPage'

const ID = '00000000-0000-0000-0000-000000004612'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

// The NTF-40 API response for an NTF-46 case.
const openCase = {
  id: ID, caseNumber: 1043, matchStatus: 'CONFIRMED', status: 'IN_REVIEW', outcome: null, evidenceCount: 1,
  closingNote: null, closedBy: null, closedByName: null, closedAt: null,
  client: { policyNumber: 'L-48214', fullName: 'Chantal Tremblay', dateOfDeath: null, confirmedDeceased: false },
  notice: { id: 2, fullName: 'Chantal Tremblay', deathDate: '2026-10-18' },
}
const closedCase = {
  ...openCase, status: 'CLOSED', outcome: 'DEATH_CONFIRMED', closingNote: 'Obituary and funeral home confirm it.',
  closedBy: 'auth0|avery', closedByName: 'Avery Employee', closedAt: '2026-12-15T15:00:00Z',
  client: { ...openCase.client, dateOfDeath: '2026-10-18', confirmedDeceased: true },
}

function mockApi(current: Response, close?: Response, transfer?: Response) {
  const fetch = vi.fn((url: string, init?: RequestInit) => {
    if (url === `/api/investigations/${ID}` && !init?.method) return Promise.resolve(current)
    if (url === `/api/investigations/${ID}/close` && init?.method === 'POST' && close) return Promise.resolve(close)
    if (url === `/api/investigations/${ID}/transfer` && init?.method === 'POST' && transfer) {
      return Promise.resolve(transfer)
    }
    return Promise.reject(new Error(`Unexpected request ${url}`))
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

function renderPage() {
  render(
    <MemoryRouter initialEntries={[`/investigations/${ID}`]}>
      <Routes><Route path="investigations/:id" element={<InvestigationPage />} /></Routes>
    </MemoryRouter>,
  )
}

function closeAsDeathConfirmed(note: string) {
  fireEvent.click(screen.getByLabelText('Death confirmed'))
  fireEvent.change(screen.getByLabelText('Closing note'), { target: { value: note } })
  fireEvent.click(screen.getByRole('button', { name: 'Close case' }))
}

describe('Investigation page', () => {
  it('shows the open case with its evidence count', async () => {
    mockApi(json(200, openCase))
    renderPage()
    expect(await screen.findByText('#1043')).toBeInTheDocument()
    expect(screen.getByText('In review')).toBeInTheDocument()
    expect(screen.getByText('1 item')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Close case' })).toBeEnabled()
  })

  it('says when the investigation does not exist', async () => {
    mockApi(json(404))
    renderPage()
    expect(await screen.findByRole('heading', { name: 'Investigation not found' })).toBeInTheDocument()
  })

  it('shows a closed case without the Close case form', async () => {
    mockApi(json(200, closedCase))
    renderPage()
    expect(await screen.findByText('This investigation is closed as death confirmed.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Close case' })).not.toBeInTheDocument()
  })
})

describe('Scenario 1: confirm a death', () => {
  it('closes the case and shows the client as confirmed deceased', async () => {
    const fetch = mockApi(json(200, openCase), json(200, closedCase))
    renderPage()
    await screen.findByText('#1043')

    closeAsDeathConfirmed('Obituary and funeral home confirm it.')

    expect(await screen.findByText('This investigation is closed as death confirmed.')).toBeInTheDocument()
    expect(screen.getByText('Closed')).toBeInTheDocument()
    expect(screen.getByText('Confirmed deceased')).toBeInTheDocument()
    expect(screen.getByText('Avery Employee')).toBeInTheDocument()
    const [, init] = fetch.mock.calls.find(([url]) => url === `/api/investigations/${ID}/close`)!
    expect(JSON.parse(init!.body as string)).toEqual({
      outcome: 'DEATH_CONFIRMED', closingNote: 'Obituary and funeral home confirm it.',
    })
  })

  it('asks for an outcome and a closing note before sending anything', async () => {
    const fetch = mockApi(json(200, openCase))
    renderPage()
    await screen.findByText('#1043')

    fireEvent.click(screen.getByRole('button', { name: 'Close case' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Choose an outcome.')
    fireEvent.click(screen.getByLabelText('Death confirmed'))
    fireEvent.click(screen.getByRole('button', { name: 'Close case' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Write a closing note.')
    expect(fetch).toHaveBeenCalledTimes(1)
  })
})

describe('Scenario 2: no evidence', () => {
  it('keeps the case open and asks for evidence first', async () => {
    mockApi(json(200, { ...openCase, evidenceCount: 0 }), json(409, {
      detail: 'Add evidence to this investigation before closing it as death confirmed.', code: 'EVIDENCE_REQUIRED',
    }))
    renderPage()
    expect(await screen.findByText('This case has no evidence yet. Add evidence before confirming a death.'))
      .toBeInTheDocument()

    closeAsDeathConfirmed('The obituary matches.')

    expect(await screen.findByRole('alert'))
      .toHaveTextContent('Add evidence to this investigation before closing it as death confirmed.')
    expect(screen.getByText('In review')).toBeInTheDocument()
    // The entries are kept so the employee can retry after adding evidence.
    expect(screen.getByLabelText('Closing note')).toHaveValue('The obituary matches.')
  })
})

describe('NTF-38: prepare a death transfer', () => {
  const prepared = { id: 7, caseId: ID, caseNumber: 1043, status: 'PENDING_APPROVAL', requestedAt: '2026-12-15T16:00:00Z' }

  it('prepares the package for a case closed as death confirmed', async () => {
    const fetch = mockApi(json(200, closedCase), undefined, json(201, prepared))
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Prepare transfer' }))

    expect(await screen.findByText(/Transfer package sent to a manager for review on/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Prepare transfer' })).not.toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith(`/api/investigations/${ID}/transfer`, expect.objectContaining({ method: 'POST' }))
  })

  it('shows the refusal and keeps the button', async () => {
    mockApi(json(200, closedCase), undefined, json(409, {
      detail: 'A transfer package was already prepared for this case.', code: 'ALREADY_PREPARED',
    }))
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Prepare transfer' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('A transfer package was already prepared for this case.')
    expect(screen.getByRole('button', { name: 'Prepare transfer' })).toBeEnabled()
  })

  it('shows a package that was already prepared', async () => {
    mockApi(json(200, { ...closedCase, transfer: prepared }))
    renderPage()

    expect(await screen.findByText(/Transfer package sent to a manager for review on/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Prepare transfer' })).not.toBeInTheDocument()
  })

  it('explains that the death must be confirmed first (Scenario 2)', async () => {
    mockApi(json(200, openCase))
    renderPage()

    expect(await screen.findByText('The death must be confirmed before a transfer can be prepared.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Prepare transfer' })).not.toBeInTheDocument()
  })
})
