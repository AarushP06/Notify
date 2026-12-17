import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import AssessMatchPage from './AssessMatchPage'
import type { CandidateMatch } from './matchApi'

const id = '00000000-0000-0000-0000-000000004611'
const match: CandidateMatch = {
  id, caseNumber: 1042, score: 94, strength: 'STRONG', status: 'PENDING',
  decidedAt: null, decidedBy: null, decidedByName: null, decisionReason: null,
  client: { policyNumber: 'L-48213', policyStatus: 'ACTIVE' },
  notice: { id: 12, newspaper: 'La Presse', publishedOn: '2026-10-24', sourceUrl: 'https://example.com', noticeText: 'Jean Tremblay died in Laval.' },
  comparedFields: [
    { field: 'FULL_NAME', clientValue: 'Jean Tremblay', noticeValue: 'Jean Tremblay', result: 'AGREES', hint: null },
    { field: 'DATE_OF_BIRTH', clientValue: '1948-03-12', noticeValue: '1948-03-12 (age 78)', result: 'AGREES', hint: null },
    { field: 'CITY', clientValue: 'Laval', noticeValue: 'Montréal', result: 'DIFFERS', hint: null },
    { field: 'SPOUSE', clientValue: 'Louise Tremblay', noticeValue: 'Louise Gagnon', result: 'NEEDS_REVIEW', hint: 'a married surname and a birth surname can refer to the same person' },
    { field: 'DATE_OF_DEATH', clientValue: 'Not on record', noticeValue: '2026-10-21', result: 'NO_INFORMATION', hint: null },
  ],
}

function response(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

function renderPage(initial: CandidateMatch = match, post?: (url: string, init?: RequestInit) => Response) {
  const fetch = vi.fn((url: string, init?: RequestInit) => {
    if (url === `/api/matches/${id}`) return Promise.resolve(response(200, initial))
    if (url === `/api/matches/${id}/decision` && init?.method === 'POST' && post) return Promise.resolve(post(url, init))
    return Promise.reject(new Error(`Unexpected request: ${url}`))
  })
  vi.stubGlobal('fetch', fetch)
  render(<MemoryRouter initialEntries={[`/investigations/matches/${id}`]}>
    <Routes><Route path="/investigations/matches/:id" element={<AssessMatchPage />} /></Routes>
  </MemoryRouter>)
  return fetch
}

beforeEach(() => vi.unstubAllGlobals())

describe('NTF-46 Assess match', () => {
  it('shows the two records side by side with every comparison result', async () => {
    renderPage()
    const client = await screen.findByRole('region', { name: 'Client record' })
    const notice = screen.getByRole('region', { name: 'Obituary notice' })
    expect(within(client).getByText('Jean Tremblay')).toBeInTheDocument()
    expect(within(notice).getByText('Montréal')).toBeInTheDocument()
    for (const result of ['Agrees', 'Differs', 'Needs review', 'No information']) {
      expect(within(notice).getAllByText(result).length).toBeGreaterThan(0)
    }
    expect(screen.getByText(/married surname and a birth surname/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'View notice' })).toHaveAttribute('href', '/notices/12')
    fireEvent.click(screen.getByRole('button', { name: /Show full notice text/ }))
    expect(screen.getByText('Jean Tremblay died in Laval.')).toBeInTheDocument()
  })

  it.each([41, 59])('clearly warns about a weak score of %i', async (score) => {
    renderPage({ ...match, score, strength: 'WEAK' })
    expect(await screen.findByText(`Weak match: ${score}%. Most fields don't agree. Check carefully or dismiss it.`)).toBeInTheDocument()
    expect(screen.getByText(`${score}% match confidence`)).toHaveClass('assess-score-weak')
  })

  it('does not show the weak warning at 60', async () => {
    renderPage({ ...match, score: 60, strength: 'POSSIBLE' })
    await screen.findByText('60% match confidence')
    expect(screen.queryByText(/Weak match:/)).not.toBeInTheDocument()
  })

  it('requires a choice before saving', async () => {
    renderPage()
    await screen.findByRole('heading', { name: 'Assess match' })
    expect(screen.getByRole('button', { name: 'Save decision' })).toBeDisabled()
    fireEvent.click(screen.getByRole('radio', { name: /Not sure yet/ }))
    expect(screen.getByRole('button', { name: 'Save decision' })).toBeEnabled()
  })

  it('sends Different person and shows the rejected saved state', async () => {
    const fetch = renderPage(match, () => response(200, { ...match, status: 'DISMISSED',
      decidedAt: '2026-12-14T12:00:00Z', decidedBy: 'Marie Dubois' }))
    await screen.findByRole('radio', { name: /Different person/ })
    fireEvent.click(screen.getByRole('radio', { name: /Different person/ }))
    fireEvent.change(screen.getByRole('textbox', { name: 'Reason (optional)' }), { target: { value: 'Different birth date' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save decision' }))
    expect(await screen.findByText('Marked as a different person.')).toBeInTheDocument()
    expect(screen.getByText('Dismissed')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Save decision' })).not.toBeInTheDocument()
    const post = fetch.mock.calls.find(([, init]) => init?.method === 'POST')
    expect(post?.[0]).toBe(`/api/matches/${id}/decision`)
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({ decision: 'DIFFERENT_PERSON', reason: 'Different birth date' })
  })

  it('shows a conflict when another decision was already saved', async () => {
    renderPage(match, () => response(409))
    await screen.findByRole('radio', { name: /Same person/ })
    fireEvent.click(screen.getByRole('radio', { name: /Same person/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Save decision' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('already been decided')
  })

  it('shows the 404 state', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(404)))
    render(<MemoryRouter initialEntries={[`/investigations/matches/${id}`]}>
      <Routes><Route path="/investigations/matches/:id" element={<AssessMatchPage />} /></Routes>
    </MemoryRouter>)
    expect(await screen.findByRole('heading', { name: "This match doesn't exist" })).toBeInTheDocument()
  })

  it('shows the saved pending state and lets the employee reconsider', async () => {
    const pending = { ...match, decidedAt: '2026-12-14T12:00:00Z', decidedBy: 'Marie Dubois' }
    renderPage(pending)
    expect(await screen.findByText('Review pending')).toBeInTheDocument()
    expect(screen.getByText('Marked as not sure yet.')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Change decision' }))
    expect(screen.getByRole('button', { name: 'Save decision' })).toBeDisabled()
    await waitFor(() => expect(screen.getByRole('radio', { name: /Same person/ })).toBeInTheDocument())
  })

  it('shows a confirmed match with the decision locked', async () => {
    renderPage({ ...match, status: 'CONFIRMED', decidedAt: '2026-12-14T12:00:00Z', decidedBy: 'Marie Dubois' })
    expect(await screen.findByText('Confirmed match')).toBeInTheDocument()
    expect(screen.getByText('Marked as the same person.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Save decision' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Change decision' })).not.toBeInTheDocument()
  })

  it('shows the decision maker name instead of the auth subject', async () => {
    renderPage({ ...match, status: 'CONFIRMED', decidedAt: '2026-12-14T12:00:00Z',
      decidedBy: 'auth0|65a1f', decidedByName: 'Marie Dubois' })
    expect(await screen.findByText(/Saved by Marie Dubois/)).toBeInTheDocument()
    expect(screen.queryByText(/auth0\|65a1f/)).not.toBeInTheDocument()
  })

  it('shows the decision date in Montréal time', async () => {
    renderPage({ ...match, status: 'CONFIRMED', decidedAt: '2026-12-15T01:00:00Z',
      decidedBy: 'auth0|65a1f', decidedByName: 'Marie Dubois' })
    expect(await screen.findByText('Saved by Marie Dubois · December 14, 2026')).toBeInTheDocument()
  })

  it('describes only the effects that are available', async () => {
    renderPage()
    expect(await screen.findByText('Confirms this match. The client record is unchanged.')).toBeInTheDocument()
    expect(screen.getByText('Dismisses this possible match. The client record is unchanged.')).toBeInTheDocument()
  })
})

describe('NTF-40 link to Close case', () => {
  it('links an undismissed case to its Close case page', async () => {
    renderPage()
    expect(await screen.findByRole('link', { name: 'Close case' })).toHaveAttribute('href', `/investigations/${id}`)
  })

  it('offers no Close case link once the match is dismissed', async () => {
    renderPage({ ...match, status: 'DISMISSED', decidedAt: '2026-12-15T15:00:00Z', decidedBy: 'auth0|avery' })
    await screen.findByRole('region', { name: 'Client record' })
    expect(screen.queryByRole('link', { name: 'Close case' })).not.toBeInTheDocument()
  })
})
