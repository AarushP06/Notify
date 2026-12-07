import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import StatisticsPage from './StatisticsPage'
import { statisticsTicks } from './statisticsTicks'

const employee = { name: 'Marie Dubois', role: 'EMPLOYEE' as const }
const manager = { name: 'Luc Bergeron', role: 'MANAGER' as const }
const totals = {
  collectedNotices: 120,
  candidateMatches: 18,
  openInvestigations: 4,
  avgDaysToClose: 3.8,
  previousCollectedNotices: 106,
  previousCandidateMatches: 15,
  previousOpenInvestigations: 3,
  previousAvgDaysToClose: 4.3,
  series: [
    { date: '2026-12-01', notices: 35, matches: 5 },
    { date: '2026-12-03', notices: 39, matches: 6 },
    { date: '2026-12-05', notices: 46, matches: 7 },
  ],
  lastUpdated: '2026-12-05',
  hasData: true,
  sample: true,
}
const empty = {
  collectedNotices: 0,
  candidateMatches: 0,
  openInvestigations: 0,
  avgDaysToClose: null,
  previousCollectedNotices: null,
  previousCandidateMatches: null,
  previousOpenInvestigations: null,
  previousAvgDaysToClose: null,
  series: [],
  lastUpdated: null,
  hasData: false,
  sample: false,
}

function card(label: string) {
  return screen.getByRole('heading', { name: label }).closest('.statistics-card') as HTMLElement
}

async function findCardValue(label: string, value: string) {
  await screen.findByRole('heading', { name: label })
  return within(card(label)).findByText(value)
}

function response(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

beforeEach(() => vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, totals))))

describe('NTF-35 statistics dashboard', () => {
  it('shows totals, the employee badge, and the last updated date', async () => {
    render(<StatisticsPage user={employee} />)

    expect(await findCardValue('Collected notices', '120')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'My statistics' })).toBeInTheDocument()
    expect(screen.getByText('Employee view')).toBeInTheDocument()
    expect(screen.getByText('Sample data')).toHaveAttribute('title', 'Demo numbers until obituary collection is connected')
    expect(screen.getByText(/Last updated .*2026/)).toBeInTheDocument()
    expect(within(card('Candidate matches')).getByText('18')).toBeInTheDocument()
    expect(within(card('Open investigations')).getByText('4')).toBeInTheDocument()
    expect(screen.getByText('3.8 days')).toBeInTheDocument()
    expect(screen.queryByText('No data available yet')).not.toBeInTheDocument()
  })

  it('shows signed, coloured changes and the two-line chart with totals', async () => {
    const { container } = render(<StatisticsPage user={employee} />)
    expect(await screen.findByRole('heading', { name: 'Notices over time' })).toBeInTheDocument()
    expect(within(card('Collected notices')).getByText('+14')).toHaveClass('good')
    expect(within(card('Open investigations')).getByText('+1')).toHaveClass('bad')
    expect(within(card('Avg. time to close')).getByText('-0.5 days')).toHaveClass('good')
    expect(screen.getByText('18 new candidate matches in the last 30 days.')).toBeInTheDocument()
    expect(screen.getByText("That's 3 more than the previous 30 days.")).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Notices over time chart' })).toHaveTextContent('Dec 1 – Dec 5')
    expect(screen.getByRole('region', { name: 'Notices over time chart' })).not.toHaveTextContent('Invalid Date')
    expect(container.querySelector('.statistics-chart-plot .recharts-area')).toBeInTheDocument()
    expect(container.querySelectorAll('.statistics-chart-plot .recharts-line')).toHaveLength(2)
    expect(statisticsTicks(totals.series)).toEqual([0, 15, 30, 45, 60])
    expect(statisticsTicks([{ notices: 20, matches: 3 }])).toEqual([0, 6, 12, 18, 24])
    expect(screen.getByLabelText('Chart legend')).toHaveTextContent('Collected notices 120')
  })

  it('shows zero cards and the empty message when notices have not been collected', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, empty)))
    render(<StatisticsPage user={manager} />)

    expect(await screen.findByRole('heading', { name: 'No data available yet' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Statistics' })).toBeInTheDocument()
    expect(screen.getByText('Manager view')).toBeInTheDocument()
    expect(screen.queryByText('Sample data')).not.toBeInTheDocument()
    expect(screen.getByText('Not updated yet')).toBeInTheDocument()
    expect(within(card('Collected notices')).getByText('0')).toBeInTheDocument()
    expect(within(card('Candidate matches')).getByText('0')).toBeInTheDocument()
    expect(within(card('Open investigations')).getByText('0')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Avg. time to close' })).toBeInTheDocument()
    expect(screen.getByText('—')).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Notices over time chart' })).not.toBeInTheDocument()
    expect(screen.queryByText(/new candidate matches in the last/)).not.toBeInTheDocument()
    expect(screen.queryByText('vs prev.')).not.toBeInTheDocument()
    expect(screen.getByText('Statistics will appear once obituary notices have been collected.')).toBeInTheDocument()
  })

  it('refetches when the selected period changes', async () => {
    const fetch = vi.fn().mockResolvedValue(response(200, totals))
    vi.stubGlobal('fetch', fetch)
    render(<StatisticsPage user={employee} />)

    expect(await findCardValue('Collected notices', '120')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/statistics/overview?period=30d', expect.any(Object))
    const periods = within(screen.getByRole('group', { name: 'Statistics period' }))
    fireEvent.click(periods.getByRole('button', { name: '7 days' }))
    await waitFor(() => expect(fetch).toHaveBeenCalledWith('/api/statistics/overview?period=7d', expect.any(Object)))
    expect(periods.getByRole('button', { name: '7 days' })).toHaveAttribute('aria-pressed', 'true')
    fireEvent.click(periods.getByRole('button', { name: '90 days' }))
    await waitFor(() => expect(fetch).toHaveBeenCalledWith('/api/statistics/overview?period=90d', expect.any(Object)))
  })

  it('shows an error and retries successfully', async () => {
    const fetch = vi.fn()
      .mockResolvedValueOnce(response(500, {}))
      .mockResolvedValue(response(200, totals))
    vi.stubGlobal('fetch', fetch)
    render(<StatisticsPage user={employee} />)

    expect(await screen.findByRole('heading', { name: 'Could not load statistics' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await findCardValue('Collected notices', '120')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledTimes(2)
  })
})
