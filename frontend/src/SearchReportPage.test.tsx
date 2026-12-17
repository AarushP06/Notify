import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import SearchReportPage from './SearchReportPage'
import type { SearchReport } from './SearchReportPage'

const fixture: SearchReport = {
  startDate: '2026-12-11', endDate: '2026-12-11', timezone: 'America/Toronto', hasSearches: true,
  searches: [{ searchId: 1, executedAt: '2026-12-11T12:00:00Z', totalFound: 1, listedNotices: 1 }],
  sourcesSearched: [{ searchId: 1, name: 'Synthetic index', searchedAt: '2026-12-11T12:00:00Z' }],
  noticesFound: [{ searchId: 1, noticeId: 99, fullName: 'Fictional Avery Example', newspaper: 'Synthetic publisher', publishedOn: '2026-12-10' }],
  reviewsAvailable: true, matchesReviewed: [{ reviewReference: 'R-1', matchReference: 'M-1',
    syntheticClientReference: 'SYN-001', reviewedAt: '2026-12-11T20:00:00Z', outcome: 'DIFFERENT_PERSON' }],
}
function response(body: unknown, status = 200) { return new Response(JSON.stringify(body), { status }) }
function dates(start = '2026-12-11', end = '2026-12-11') {
  fireEvent.change(screen.getByLabelText('Start date'), { target: { value: start } })
  fireEvent.change(screen.getByLabelText('End date'), { target: { value: end } })
}
function generate() { fireEvent.click(screen.getByRole('button', { name: 'Generate report' })) }

describe('NTF-37 search report', () => {
  it('renders accessible required date inputs and a generation button', () => {
    render(<SearchReportPage />)
    expect(screen.getByRole('heading', { name: 'Search report' })).toBeVisible()
    expect(screen.getByLabelText('Start date')).toBeRequired()
    expect(screen.getByLabelText('End date')).toHaveAttribute('type', 'date')
    expect(screen.getByRole('button', { name: 'Generate report' })).toBeEnabled()
  })

  it.each([['', ''], ['', '2026-12-11'], ['2026-12-11', ''], ['2026-12-12', '2026-12-11']])(
    'rejects invalid range %s to %s without a request', (start, end) => {
      const fetch = vi.fn(); vi.stubGlobal('fetch', fetch)
      render(<SearchReportPage />); dates(start, end); generate()
      expect(screen.getByRole('alert')).toHaveTextContent('Enter valid start and end dates')
      expect(screen.getByLabelText('Start date')).toHaveAccessibleDescription(/start date must be on or before/)
      expect(fetch).not.toHaveBeenCalled()
    })

  it('requests actual dates with an Auth0 token and renders all three report lists', async () => {
    const fetch = vi.fn().mockResolvedValue(response(fixture)); vi.stubGlobal('fetch', fetch)
    render(<SearchReportPage getAccessToken={async () => 'synthetic-token'} />); dates(); generate()
    expect(await screen.findByRole('article', { name: 'Generated search report' })).toBeVisible()
    expect(fetch).toHaveBeenCalledWith('/api/reports/search?startDate=2026-12-11&endDate=2026-12-11', expect.objectContaining({
      cache: 'no-store', headers: { Accept: 'application/json', Authorization: 'Bearer synthetic-token' },
    }))
    const article = screen.getByRole('article')
    expect(within(article).getByText(/Selected date range: 2026-12-11 to 2026-12-11/)).toBeVisible()
    expect(within(article).getByText('Synthetic index')).toBeVisible()
    expect(within(article).getByText('Fictional Avery Example')).toBeVisible()
    expect(within(article).getByText('M-1')).toBeVisible()
    expect(within(article).getByText(/DIFFERENT_PERSON/)).toBeVisible()
    expect(article.querySelector('header')).toContainElement(within(article).getByText(/Selected date range/))
    dates('2026-12-12', '2026-12-14')
    expect(within(article).getByText(/Selected date range: 2026-12-11 to 2026-12-11/)).toBeVisible()
    expect(within(article).queryByText(/Selected date range: 2026-12-12/)).not.toBeInTheDocument()
  })

  it('shows an empty report and explanation for no searches', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response({ ...fixture, hasSearches: false,
      searches: [], sourcesSearched: [], noticesFound: [], matchesReviewed: [] })))
    render(<SearchReportPage />); dates(); generate()
    expect(await screen.findByText('No obituary searches were run during the selected date range.')).toBeVisible()
    expect(screen.getByRole('heading', { name: 'Sources searched' })).toBeVisible()
    expect(screen.getByText('No notices found.')).toBeVisible()
    expect(screen.getByText('No matches reviewed.')).toBeVisible()
  })

  it('distinguishes a zero-result search from no searches and shows no reviewed matches', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response({ ...fixture, noticesFound: [],
      matchesReviewed: [] })))
    render(<SearchReportPage />); dates(); generate()
    expect(await screen.findByText('No notices found.')).toBeVisible()
    expect(screen.getByText('Synthetic index')).toBeVisible()
    expect(screen.queryByText(/No obituary searches were run/)).not.toBeInTheDocument()
    expect(screen.getByText('No matches reviewed.')).toBeVisible()
  })

  it('renders actual decisions even when the employee ran no searches in the period', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response({ ...fixture, hasSearches: false,
      searches: [], sourcesSearched: [], noticesFound: [] })))
    render(<SearchReportPage />); dates(); generate()
    expect(await screen.findByText('M-1')).toBeVisible()
    const matches = screen.getByRole('region', { name: 'Matches reviewed' })
    expect(within(matches).getByText(/DIFFERENT_PERSON/)).toBeVisible()
    expect(within(matches).queryByText(/Search #/)).not.toBeInTheDocument()
  })

  it('shows loading and prevents duplicate submissions', async () => {
    let finish!: (value: Response) => void
    const fetch = vi.fn(() => new Promise<Response>(resolve => { finish = resolve })); vi.stubGlobal('fetch', fetch)
    render(<SearchReportPage />); dates(); generate()
    expect(screen.getByRole('status')).toHaveTextContent('Loading report')
    expect(screen.getByRole('button', { name: 'Generate report' })).toBeDisabled()
    fireEvent.submit(screen.getByRole('form'))
    expect(fetch).toHaveBeenCalledTimes(1)
    await act(async () => finish(response(fixture)))
    expect(await screen.findByText('Synthetic index')).toBeVisible()
  })

  it.each([400, 401, 403, 422, 500, 503])('handles HTTP %s without showing a false empty report', async status => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response({ detail: 'internal database details' }, status)))
    render(<SearchReportPage />); dates(); generate()
    expect(await screen.findByRole('alert')).toBeVisible()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
    expect(screen.queryByText(/internal database details/)).not.toBeInTheDocument()
  })

  it('handles network failures and malformed responses', async () => {
    const fetch = vi.fn().mockRejectedValueOnce(new TypeError('Failed to fetch')).mockResolvedValueOnce(response({})); vi.stubGlobal('fetch', fetch)
    render(<SearchReportPage />); dates(); generate()
    expect(await screen.findByRole('alert')).toBeVisible()
    generate()
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2))
    expect(await screen.findByRole('alert')).toHaveTextContent('Failed to generate report')
  })

  it('discards stale responses after filters change even when fetch ignores abort', async () => {
    let finish!: (value: Response) => void
    const fetch = vi.fn().mockImplementationOnce(() => new Promise<Response>(resolve => { finish = resolve }))
      .mockResolvedValueOnce(response({ ...fixture, startDate: '2026-12-12', endDate: '2026-12-12' }))
    vi.stubGlobal('fetch', fetch)
    render(<SearchReportPage />); dates(); generate()
    dates('2026-12-12', '2026-12-12'); generate()
    expect(await screen.findByText(/Selected date range: 2026-12-12/)).toBeVisible()
    await act(async () => finish(response(fixture)))
    expect(screen.queryByText(/Selected date range: 2026-12-11/)).not.toBeInTheDocument()
  })
})
