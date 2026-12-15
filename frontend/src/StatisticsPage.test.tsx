import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import StatisticsPage from './StatisticsPage'
import { statisticsTicks } from './statisticsTicks'

const employee = { name: 'Marie Dubois', role: 'EMPLOYEE' as const }
const manager = { name: 'Luc Bergeron', role: 'MANAGER' as const }
const totals = {
  collectedNotices: 186, candidateMatches: 38, openInvestigations: 15,
  avgDaysToClose: 3.8,
  previousCollectedNotices: 172, previousCandidateMatches: 31,
  previousOpenInvestigations: 12, previousAvgDaysToClose: 4.2,
  casesAssigned: 31, casesClosed: 27, deathConfirmed: 18,
  previousCasesAssigned: 27, previousCasesClosed: 24, previousDeathConfirmed: 16,
  series: [
    { startDate: '2026-11-30', date: '2026-12-01', notices: 60, matches: 12, assigned: 10, closed: 8, confirmed: 6 },
    { startDate: '2026-12-02', date: '2026-12-03', notices: 64, matches: 14, assigned: 11, closed: 10, confirmed: 6 },
    { startDate: '2026-12-04', date: '2026-12-05', notices: 62, matches: 12, assigned: 10, closed: 9, confirmed: 6 },
  ],
  matchBreakdown: { transferred: 16, deathConfirmed: 2, underReview: 15, falsePositive: 3, notReviewedYet: 2 },
  funnel: { matchesAssigned: 38, reviewed: 36, deathConfirmed: 18, transferred: 16 },
  previousFunnel: { matchesAssigned: 31, reviewed: 29, deathConfirmed: 16, transferred: 14 },
  lastUpdated: '2026-12-05', hasData: true, sample: true, sourceIssue: null,
}
const empty = {
  collectedNotices: 0, candidateMatches: 0, openInvestigations: 0,
  avgDaysToClose: null, previousCollectedNotices: null, previousCandidateMatches: null,
  previousOpenInvestigations: null, previousAvgDaysToClose: null,
  casesAssigned: 0, casesClosed: 0, deathConfirmed: 0,
  previousCasesAssigned: null, previousCasesClosed: null, previousDeathConfirmed: null,
  series: [], matchBreakdown: { transferred: 0, deathConfirmed: 0, underReview: 0,
    falsePositive: 0, notReviewedYet: 0 },
  funnel: { matchesAssigned: 0, reviewed: 0, deathConfirmed: 0, transferred: 0 },
  previousFunnel: null, lastUpdated: null, hasData: false, sample: false, sourceIssue: null,
}
const team = {
  ...totals,
  collectedNotices: 1284, candidateMatches: 212, openInvestigations: 27,
  avgDaysToClose: 4.2, previousCollectedNotices: 1187,
  previousCandidateMatches: 189, previousAvgDaysToClose: 4.8,
  casesAssigned: 0, casesClosed: 0, deathConfirmed: 94,
  previousCasesAssigned: 0, previousCasesClosed: 0, previousDeathConfirmed: 88,
  series: [
    { startDate: '2026-11-30', date: '2026-12-01', notices: 420, matches: 70, assigned: 0, closed: 0, confirmed: 30 },
    { startDate: '2026-12-02', date: '2026-12-03', notices: 440, matches: 72, assigned: 0, closed: 0, confirmed: 32 },
    { startDate: '2026-12-04', date: '2026-12-05', notices: 424, matches: 70, assigned: 0, closed: 0, confirmed: 32 },
  ],
  matchBreakdown: { transferred: 86, deathConfirmed: 8, underReview: 60,
    falsePositive: 34, notReviewedYet: 24 },
  funnel: { matchesAssigned: 212, reviewed: 188, deathConfirmed: 94, transferred: 86 },
  previousFunnel: { matchesAssigned: 189, reviewed: 166, deathConfirmed: 88, transferred: 80 },
  sourceIssue: { source: 'Legacy.com', date: '2026-12-04' },
}

function card(label: string) {
  return screen.getByRole('heading', { name: label, level: 2 }).closest('.statistics-card') as HTMLElement
}

function response(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function showPage(role: typeof employee | typeof manager = employee) {
  return render(<MemoryRouter><StatisticsPage user={role} /></MemoryRouter>)
}

beforeEach(() => vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, totals))))

describe('NTF-35 statistics dashboard', () => {
  it('renders the Figma overview sections and consistent sample totals', async () => {
    const { container } = showPage()
    expect(await screen.findByRole('heading', { name: 'Cases over time' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'My statistics' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Team workload' })).not.toBeInTheDocument()
    expect(screen.getByText('Employee view')).toBeInTheDocument()
    expect(screen.getByText('Sample data')).toHaveAttribute('title', 'Demo numbers until obituary collection is connected')
    expect(screen.getByText('Nov 6 – Dec 5, 2026, compared with Oct 7 – Nov 5')).toBeInTheDocument()
    expect(screen.getByText('Last updated Dec 5, 2026')).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Overview' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByText('186 notices collected · 38 candidate matches · 15 investigations open')).toBeInTheDocument()
    expect(within(card('Cases assigned to me')).getByText('31')).toBeInTheDocument()
    expect(within(card('Cases closed')).getByText('27')).toBeInTheDocument()
    expect(within(card('Death confirmed by me')).getByText('18')).toBeInTheDocument()
    expect(within(card('My avg. time to close')).getByText('3.8 days')).toBeInTheDocument()
    expect(screen.getByLabelText('Chart legend')).toHaveTextContent('Assigned 31')
    expect(screen.getByLabelText('Chart legend')).toHaveTextContent('Closed 27')
    expect(container.querySelector('.statistics-chart-plot .recharts-area')).toBeInTheDocument()
    expect(container.querySelectorAll('.statistics-chart-plot .recharts-line')).toHaveLength(2)
    expect(statisticsTicks(totals.series)).toEqual([0, 4, 8, 12, 16])
    expect(statisticsTicks([{ assigned: 3, closed: 2 }])).toEqual([0, 1, 2, 3, 4, 5])
    for (const maximum of [4, 5, 7, 18, 43]) {
      const ticks = statisticsTicks([{ assigned: maximum, closed: 0 }])
      expect(ticks.every(Number.isInteger)).toBe(true)
      expect(ticks.at(-1)).toBeGreaterThan(maximum)
    }
    expect(screen.getByRole('region', { name: 'Where my matches are' })).toHaveTextContent('38 matches assigned')
    expect(screen.getByRole('img', { name: '38 matches by status' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'My match funnel' })).toHaveTextContent('Matches assigned38')
    expect(screen.getByRole('link', { name: 'View cases →' })).toHaveAttribute('href', '/investigations')
  })

  it('renders the manager dashboard with team cards, chart, donut, funnel and Sources tab', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, team)))
    showPage(manager)
    expect(await screen.findByRole('heading', { name: 'Possible matches and confirmed deaths' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Statistics' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Team workload' })).not.toBeInTheDocument()
    expect(screen.getByText('Manager view')).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Sources 1' })).toBeInTheDocument()
    expect(screen.getByText('Possible matches rose 12% this period.')).toBeInTheDocument()
    expect(screen.getByText('One source (Legacy.com) did not collect on Dec 4, so some numbers may be incomplete.')).toBeInTheDocument()
    expect(within(card('Notices collected')).getByText('1,284')).toBeInTheDocument()
    expect(within(card('Possible matches')).getByText('212')).toBeInTheDocument()
    expect(within(card('Death confirmed')).getByText('94')).toBeInTheDocument()
    expect(within(card('Avg. time to close')).getByText('4.2 days')).toBeInTheDocument()
    expect(within(card('Notices collected')).getByText('+8.2%')).toHaveClass('good')
    expect(within(card('Possible matches')).getByText('+12%')).toHaveClass('good')
    expect(within(card('Death confirmed')).getByText('+6')).toHaveClass('good')
    expect(within(card('Avg. time to close')).getByText('−0.6 d')).toHaveClass('good')
    expect(screen.getByLabelText('Chart legend')).toHaveTextContent('Possible matches 212')
    expect(screen.getByLabelText('Chart legend')).toHaveTextContent('Death confirmed 94')
    expect(screen.getByRole('region', { name: 'Where possible matches are' })).toHaveTextContent('212 possible matches')
    expect(screen.getByRole('region', { name: 'Match funnel' })).toHaveTextContent('Notices collected1,284')
    expect(screen.getByRole('region', { name: 'Match funnel' })).toHaveTextContent('Possible matches212')
    fireEvent.click(screen.getByRole('button', { name: 'Open Sources →' }))
    expect(screen.getByRole('heading', { name: 'Sources' })).toBeInTheDocument()
    expect(screen.getByText('Coming soon')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('tab', { name: 'Match quality' }))
    expect(screen.getByRole('heading', { name: 'Match quality' })).toBeInTheDocument()
  })

  it('omits the source warning line and link when the manager has no source issue', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, { ...team, sourceIssue: null })))
    showPage(manager)
    expect(await screen.findByText('Possible matches rose 12% this period.')).toBeInTheDocument()
    expect(screen.queryByText(/did not collect/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Open Sources →' })).not.toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Sources 0' })).toBeInTheDocument()
  })

  it.each([
    { previous: 189, text: 'Possible matches rose 12% this period.' },
    { previous: 240, text: 'Possible matches fell 12% this period.' },
    { previous: 212, text: "Possible matches didn't change this period." },
  ])('describes manager match changes when the previous total is $previous', async ({ previous, text }) => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, {
      ...team, previousCandidateMatches: previous,
    })))
    showPage(manager)
    expect(await screen.findByText(text)).toBeInTheDocument()
  })

  it('shows the same inclusive date range in the heading and chart for every period', async () => {
    vi.stubGlobal('fetch', vi.fn().mockImplementation(() => Promise.resolve(response(200, totals))))
    showPage()
    const expected: { label: string; range: string }[] = [
      { label: '30 days', range: 'Nov 6 – Dec 5, 2026' },
      { label: '7 days', range: 'Nov 29 – Dec 5, 2026' },
      { label: '90 days', range: 'Sep 7 – Dec 5, 2026' },
    ]
    for (const { label, range } of expected) {
      if (label !== '30 days') fireEvent.click(screen.getByRole('button', { name: label }))
      await waitFor(() => expect(screen.getByRole('heading', { name: 'Cases over time' })).toBeInTheDocument())
      expect(screen.getByText(`${range}, compared with`, { exact: false })).toBeInTheDocument()
      expect(within(screen.getByRole('region', { name: 'Cases over time chart' }))
        .getByText(`${range} ·`, { exact: false })).toBeInTheDocument()
    }
  })

  it('uses singular and plural wording for insight counts', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, {
      ...totals, casesClosed: 25, collectedNotices: 1, candidateMatches: 1, openInvestigations: 1,
    })))
    showPage()
    expect(await screen.findByText('You closed 1 more case than in the previous period.')).toBeInTheDocument()
    expect(screen.getByText('1 notice collected · 1 candidate match · 1 investigation open')).toBeInTheDocument()
  })

  it('hides comparison chips when the toggle is off', async () => {
    const { container } = showPage()
    expect(await screen.findByRole('heading', { name: 'Cases over time' })).toBeInTheDocument()
    expect(within(card('Cases assigned to me')).getByText('+4')).toBeInTheDocument()
    expect(container.querySelectorAll('.statistics-point-change').length).toBeGreaterThan(0)
    fireEvent.click(screen.getByRole('switch', { name: 'Compare to previous period' }))
    expect(screen.queryByText('vs prev.')).not.toBeInTheDocument()
    expect(container.querySelector('.statistics-point-change')).not.toBeInTheDocument()
    expect(screen.getByText('Nov 6 – Dec 5, 2026')).toBeInTheDocument()
  })

  it('opens the Match quality placeholder from its tab and insight link', async () => {
    showPage()
    expect(await screen.findByRole('heading', { name: 'Cases over time' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'See match quality →' }))
    expect(screen.getByRole('tab', { name: 'Match quality' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByText('Coming soon')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('tab', { name: 'Overview' }))
    expect(screen.getByRole('heading', { name: 'Cases over time' })).toBeInTheDocument()
  })

  it.each([employee, manager])('shows the empty state for $role', async (role) => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, empty)))
    showPage(role)
    expect(await screen.findByRole('heading', { name: 'No data available yet' })).toBeInTheDocument()
    expect(screen.getByText('Not updated yet')).toBeInTheDocument()
    expect(screen.getByText('0 notices collected · 0 candidate matches · 0 investigations open')).toBeInTheDocument()
    for (const label of role.role === 'MANAGER'
      ? ['Notices collected', 'Possible matches', 'Death confirmed']
      : ['Cases assigned to me', 'Cases closed', 'Death confirmed by me']) {
      expect(within(card(label)).getByText('0')).toBeInTheDocument()
    }
    expect(screen.getByText('—')).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Cases over time chart' })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Where my matches are' })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'My match funnel' })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Match funnel' })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Possible matches and confirmed deaths chart' })).not.toBeInTheDocument()
    expect(screen.queryByText('vs prev.')).not.toBeInTheDocument()
    expect(screen.queryByText('Sample data')).not.toBeInTheDocument()
  })

  it('disables unfinished actions with a Coming soon tooltip', async () => {
    showPage()
    expect(await screen.findByRole('heading', { name: 'Cases over time' })).toBeInTheDocument()
    for (const name of ['Export', 'Create report', 'Filters', 'Custom']) {
      expect(screen.getByRole('button', { name })).toBeDisabled()
      expect(screen.getByRole('button', { name })).toHaveAttribute('title', 'Coming soon')
    }
  })

  it('refetches when the period changes and retries after an error', async () => {
    const fetch = vi.fn()
      .mockResolvedValueOnce(response(200, totals))
      .mockResolvedValueOnce(response(500, {}))
      .mockResolvedValue(response(200, totals))
    vi.stubGlobal('fetch', fetch)
    showPage()
    expect(await screen.findByRole('heading', { name: 'Cases over time' })).toBeInTheDocument()
    fireEvent.click(within(screen.getByRole('group', { name: 'Statistics period' }))
      .getByRole('button', { name: '7 days' }))
    await waitFor(() => expect(fetch).toHaveBeenCalledWith('/api/statistics/overview?period=7d', expect.any(Object)))
    expect(await screen.findByRole('heading', { name: 'Could not load statistics' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('heading', { name: 'Cases over time' })).toBeInTheDocument()
    expect(screen.getByText('Nov 29 – Dec 5, 2026, compared with Nov 22 – Nov 28')).toBeInTheDocument()
  })
})
