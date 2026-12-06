import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import StatisticsPage from './StatisticsPage'

const employee = { name: 'Marie Dubois', role: 'EMPLOYEE' as const }
const manager = { name: 'Luc Bergeron', role: 'MANAGER' as const }
const totals = {
  collectedNotices: 120,
  candidateMatches: 18,
  openInvestigations: 4,
  lastUpdated: '2026-12-05',
  hasData: true,
}
const empty = {
  collectedNotices: 0,
  candidateMatches: 0,
  openInvestigations: 0,
  lastUpdated: null,
  hasData: false,
}

function response(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

beforeEach(() => vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, totals))))

describe('NTF-35 statistics dashboard', () => {
  it('shows totals, the employee badge, and the last updated date', async () => {
    render(<StatisticsPage user={employee} />)

    expect(await screen.findByText('120')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'My statistics' })).toBeInTheDocument()
    expect(screen.getByText('Employee view')).toBeInTheDocument()
    expect(screen.getByText(/Last updated .*2026/)).toBeInTheDocument()
    expect(screen.getByText('18')).toBeInTheDocument()
    expect(screen.getByText('4')).toBeInTheDocument()
    expect(screen.queryByText('No data available yet')).not.toBeInTheDocument()
  })

  it('shows zero cards and the empty message when notices have not been collected', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, empty)))
    render(<StatisticsPage user={manager} />)

    expect(await screen.findByRole('heading', { name: 'No data available yet' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Statistics' })).toBeInTheDocument()
    expect(screen.getByText('Manager view')).toBeInTheDocument()
    expect(screen.getByText('Not updated yet')).toBeInTheDocument()
    expect(screen.getAllByText('0')).toHaveLength(3)
    expect(screen.getByText('Statistics will appear once obituary notices have been collected.')).toBeInTheDocument()
  })

  it('refetches when the selected period changes', async () => {
    const fetch = vi.fn().mockResolvedValue(response(200, totals))
    vi.stubGlobal('fetch', fetch)
    render(<StatisticsPage user={employee} />)

    expect(await screen.findByText('120')).toBeInTheDocument()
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
    expect(await screen.findByText('120')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledTimes(2)
  })
})
