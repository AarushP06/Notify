import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import TeamWorkloadPage from './TeamWorkloadPage'

const workload = { employees: [
  { id: 'a', fullName: 'Ana Silva', openInvestigations: 3, transfers: 1, avgDays: 3.2 },
  { id: 'b', fullName: 'Ben Lee', openInvestigations: 9, transfers: 2, avgDays: 4.6 },
], totalOpen: 15,
summary: { openCases: 15, pendingTransfers: 2, unassigned: 3, olderThan7Days: 3,
  closedThisWeek: 8, closedLastWeek: 6 },
transfersByStatus: [
  { status: 'WAITING_FOR_APPROVAL', count: 2 },
  { status: 'SENT_TO_POLICY_ADMINISTRATION', count: 14 },
  { status: 'REJECTED', count: 1 },
  { status: 'RECALLED', count: 1 },
], sample: true, lastUpdated: '2026-12-14' }

function response(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function showPage() {
  return render(<MemoryRouter><TeamWorkloadPage /></MemoryRouter>)
}

beforeEach(() => vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, workload))))

describe('team workload', () => {
  it('sorts the table and shows each employee share of team cases', async () => {
    const fetch = vi.fn().mockResolvedValue(response(200, workload))
    vi.stubGlobal('fetch', fetch)
    showPage()
    expect(await screen.findByText('Ben Lee')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Team workload' })).toBeInTheDocument()
    expect(screen.getByText('Open cases and pending transfers across the team')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Back' })).toHaveAttribute('href', '/')
    expect(screen.getByRole('button', { name: 'Reassign cases' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Reassign cases' })).toHaveAttribute('title', 'Coming soon')
    expect(screen.getByText('Sample data')).toBeInTheDocument()
    expect(screen.getByText('Last updated Dec 14, 2026')).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Team workload summary' })).toHaveTextContent('3 older than 7 days')
    expect(screen.getByRole('region', { name: 'Team workload summary' })).toHaveTextContent('+2 vs last week')
    const table = screen.getByRole('table', { name: 'Cases per employee' })
    expect(within(table).getAllByRole('row').slice(1).map((row) => row.querySelector('td')?.textContent))
      .toEqual(['Ben Lee', 'Ana Silva', 'Unassigned'])
    expect(screen.getByRole('columnheader', { name: /Open/ })).toHaveAttribute('aria-sort', 'descending')
    expect(screen.getByRole('img', { name: '60% of team open cases for Ben Lee' })).toHaveStyle({ width: '60%' })
    expect(screen.getByRole('img', { name: '20% of team open cases for Ana Silva' })).toHaveStyle({ width: '20%' })
    expect(screen.getByRole('img', { name: '20% of team open cases unassigned' })).toHaveStyle({ width: '20%' })
    expect(within(table).getByText('4.6')).toBeInTheDocument()
    expect(within(table).getByText('3.2')).toBeInTheDocument()
    expect(within(table).getByText('—')).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Transfers by status' })).toHaveTextContent('Waiting for approval2')
    fireEvent.click(screen.getByRole('button', { name: 'Open' }))
    expect(screen.getByRole('columnheader', { name: /Open/ })).toHaveAttribute('aria-sort', 'ascending')
    expect(within(table).getAllByRole('row').slice(1).map((row) => row.querySelector('td')?.textContent))
      .toEqual(['Ana Silva', 'Ben Lee', 'Unassigned'])
    await waitFor(() => expect(fetch).toHaveBeenCalledWith('/api/workload?sort=openAsc', expect.any(Object)))
    expect(fetch).toHaveBeenCalledWith('/api/workload?sort=openDesc', expect.any(Object))
  })

  it('renders empty and error states', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(200, { ...workload, employees: [], totalOpen: 0,
      summary: { openCases: 0, pendingTransfers: 0, unassigned: 0, olderThan7Days: 0,
        closedThisWeek: 0, closedLastWeek: 0 }, transfersByStatus: [], sample: false, lastUpdated: null })))
    const view = showPage()
    expect(await screen.findByRole('heading', { name: 'No employees yet' })).toBeInTheDocument()
    expect(screen.queryByText('Sample data')).not.toBeInTheDocument()
    expect(screen.getByText('No transfer data yet.')).toBeInTheDocument()
    view.unmount()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response(500, {})))
    showPage()
    expect(await screen.findByRole('heading', { name: 'Could not load team workload' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })
})
