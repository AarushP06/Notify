import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import CollectionSchedulePage from './CollectionSchedulePage'
import { readableTime } from './collectionTime'
import type { GetAccessToken } from './auth'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

const runs = [
  { id: 3, startedAt: '2026-10-28T10:01:00Z', endedAt: '2026-10-28T10:02:00Z', durationSeconds: 60, noticesCollected: 0, errors: 1, status: 'FAILED' },
  { id: 2, startedAt: '2026-10-27T10:01:00Z', endedAt: '2026-10-27T10:01:48Z', durationSeconds: 48, noticesCollected: 21, errors: 0, status: 'COMPLETED' },
  { id: 1, startedAt: '2026-10-26T10:03:00Z', endedAt: '2026-10-26T10:04:35Z', durationSeconds: 95, noticesCollected: 18, errors: 2, status: 'COMPLETED_WITH_ERRORS' },
]

const runDetails = {
  run: runs[1],
  sources: [
    { sourceId: 1, sourceName: 'La Presse', noticesCollected: 2, error: null },
    { sourceId: 2, sourceName: 'Legacy.com', noticesCollected: 0, error: 'The source answered with HTTP 503.' },
  ],
  notices: [
    { id: 41, fullName: 'Jean Tremblay', birthYear: 1948, deathDate: '2026-10-25', city: 'Laval', newspaper: 'La Presse' },
    { id: 42, fullName: 'Lise Morin', birthYear: null, deathDate: '2026-10-24', city: null, newspaper: 'La Presse' },
  ],
}

const noSchedule = { schedule: null, timezone: 'America/Toronto', activeSources: 2, recentRuns: [] }
const scheduled = (runTime: string, nextRunAt: string, recentRuns: unknown[] = runs) => ({
  ...noSchedule,
  schedule: { runTime, nextRunAt, savedBy: 'Avery Employee', savedAt: '2026-12-14T16:00:00Z' },
  recentRuns,
})

type Handler = (url: string, init?: RequestInit) => Response | undefined

function mockApi(current: Response | (() => Response), handler?: Handler) {
  const fetch = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/collection-schedule' && !init?.method) {
      return Promise.resolve(typeof current === 'function' ? current() : current.clone())
    }
    const response = handler?.(url, init)
    return response ? Promise.resolve(response) : Promise.reject(new Error(`Unexpected request ${url}`))
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

function renderPage(getAccessToken?: GetAccessToken) {
  return render(<MemoryRouter><CollectionSchedulePage getAccessToken={getAccessToken} /></MemoryRouter>)
}

const hour = () => screen.findByRole('combobox', { name: 'Hour' })
const minute = () => screen.getByRole('combobox', { name: 'Minute' })
const period = (name: 'AM' | 'PM') => screen.getByRole('button', { name })

describe('readableTime', () => {
  it('shows 24-hour times as 12-hour times', () => {
    expect(readableTime('00:05')).toBe('12:05 AM')
    expect(readableTime('06:00')).toBe('6:00 AM')
    expect(readableTime('12:30')).toBe('12:30 PM')
    expect(readableTime('21:45')).toBe('9:45 PM')
  })
})

describe('Collection schedule page', () => {
  it('suggests 6:00 AM when no schedule is saved yet', async () => {
    mockApi(json(200, noSchedule))
    renderPage()

    expect(await hour()).toHaveValue('6')
    expect(minute()).toHaveValue('00')
    expect(period('AM')).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByText('6:00 AM')).toBeInTheDocument()
    expect(screen.getByText('No collection time set yet')).toBeInTheDocument()
    expect(screen.getByText(/No collection runs yet/)).toBeInTheDocument()
    expect(screen.getByText(/2 active sources are collected/)).toBeInTheDocument()
  })

  it('warns when no source is active', async () => {
    mockApi(json(200, { ...noSchedule, activeSources: 0 }))
    renderPage()
    expect(await screen.findByText('No source is active yet, so runs will not find any notices.')).toBeInTheDocument()
  })

  it('offers a retry when the schedule cannot be loaded', async () => {
    const fetch = vi.fn()
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(json(200, noSchedule))
    vi.stubGlobal('fetch', fetch)
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    expect(await hour()).toHaveValue('6')
  })

  it('sends the signed-in user token', async () => {
    const fetch = mockApi(json(200, noSchedule))
    renderPage(() => Promise.resolve('token-123'))
    await hour()
    const headers = new Headers((fetch.mock.calls[0][1] as RequestInit).headers)
    expect(headers.get('Authorization')).toBe('Bearer token-123')
  })
})

describe('Scenario 1: scheduled runs are recorded', () => {
  it('lists each run with its start time, duration, notices found and result', async () => {
    mockApi(json(200, scheduled('06:00', '2026-12-15T11:00:00Z')))
    renderPage()

    const table = await screen.findByRole('table')
    const rows = within(table).getAllByRole('row')
    expect(within(rows[0]).getAllByRole('columnheader').slice(0, 5).map((cell) => cell.textContent))
      .toEqual(['Run started', 'Duration', 'Notices found', 'Errors', 'Result'])
    // Start times are shown in Montréal time (UTC-4 in October).
    expect(within(rows[1]).getAllByRole('cell').slice(0, 5).map((cell) => cell.textContent))
      .toEqual(['Oct 28, 6:01 AM', '60 s', '0', '1', 'Failed'])
    expect(within(rows[2]).getAllByRole('cell').slice(0, 5).map((cell) => cell.textContent))
      .toEqual(['Oct 27, 6:01 AM', '48 s', '21', '0', 'Completed'])
    expect(within(rows[3]).getByText('Completed with errors')).toBeInTheDocument()
    expect(screen.getByText('One run every day at 6:00 AM')).toBeInTheDocument()
  })

  it('opens a run to show each source and the collected notices, linked to the full notice', async () => {
    const fetch = mockApi(json(200, scheduled('06:00', '2026-12-15T11:00:00Z')),
      (url) => url === '/api/collection-schedule/runs/2' ? json(200, runDetails) : undefined)
    renderPage()

    fireEvent.click(await screen.findByText('Oct 27, 6:01 AM'))

    const jean = await screen.findByRole('link', { name: 'Jean Tremblay' })
    expect(jean).toHaveAttribute('href', '/notices/41')
    expect(screen.getByRole('link', { name: 'Lise Morin' })).toHaveAttribute('href', '/notices/42')
    expect(screen.getByText('Died October 25, 2026 · Laval · La Presse')).toBeInTheDocument()
    expect(screen.getByText('2 new notices')).toBeInTheDocument()
    expect(screen.getByText('The source answered with HTTP 503.')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/collection-schedule/runs/2', expect.anything())

    fireEvent.click(screen.getByRole('button', { name: /Hide details of the run started Oct 27/ }))
    expect(screen.queryByRole('link', { name: 'Jean Tremblay' })).not.toBeInTheDocument()
  })

  it('collect now starts a run and shows it when it ends', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    try {
      let after = false
      mockApi(() => json(200, after ? scheduled('06:00', '2026-12-15T11:00:00Z', [
        { id: 9, startedAt: '2026-12-14T17:40:00Z', endedAt: '2026-12-14T17:40:01Z', durationSeconds: 1, noticesCollected: 3, errors: 0, status: 'COMPLETED' },
      ]) : scheduled('06:00', '2026-12-15T11:00:00Z', [])),
      (url, init) => {
        if (url === '/api/collection-schedule/runs' && init?.method === 'POST') {
          after = true
          return new Response(null, { status: 202 })
        }
        return undefined
      })
      renderPage()

      fireEvent.click(await screen.findByRole('button', { name: 'Collect now' }))
      await vi.advanceTimersByTimeAsync(1600)

      expect(await screen.findByText('Collection finished: 3 new notices. Click the run to see them.')).toBeInTheDocument()
      expect(screen.getByText('Dec 14, 12:40 PM')).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('says so when a collection is already running', async () => {
    mockApi(json(200, noSchedule), (url, init) =>
      url === '/api/collection-schedule/runs' && init?.method === 'POST' ? new Response(null, { status: 409 }) : undefined)
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Collect now' }))
    expect(await screen.findByText('A collection is already running.')).toBeInTheDocument()
  })
})

describe('Scenario 2: configure the collection time', () => {
  it('saves the chosen hour, minute and AM/PM and confirms when the next run happens', async () => {
    const fetch = mockApi(json(200, noSchedule), (url, init) =>
      url === '/api/collection-schedule' && init?.method === 'PUT' ? json(200, scheduled('21:30', '2026-12-15T02:30:00Z')) : undefined)
    renderPage()

    fireEvent.change(await hour(), { target: { value: '9' } })
    fireEvent.change(minute(), { target: { value: '30' } })
    fireEvent.click(period('PM'))
    expect(screen.getByText('9:30 PM')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Save schedule' }))

    expect(await screen.findByText(
      'Schedule saved. Notices will be collected every day at 9:30 PM. Next run: Monday, December 14 at 9:30 PM.')).toBeInTheDocument()
    const [, init] = fetch.mock.calls[1]
    expect(init).toMatchObject({ method: 'PUT', body: JSON.stringify({ runTime: '21:30' }) })
    expect(screen.getByText('One run every day at 9:30 PM')).toBeInTheDocument()
  })

  it('12 AM is midnight and 12 PM is noon', async () => {
    const fetch = mockApi(json(200, noSchedule), (url, init) =>
      url === '/api/collection-schedule' && init?.method === 'PUT' ? json(200, scheduled('00:15', '2026-12-15T05:15:00Z')) : undefined)
    renderPage()
    fireEvent.change(await hour(), { target: { value: '12' } })
    fireEvent.change(minute(), { target: { value: '15' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save schedule' }))
    await screen.findByText(/Schedule saved/)
    expect(fetch.mock.calls[1][1]).toMatchObject({ body: JSON.stringify({ runTime: '00:15' }) })
  })

  it('shows the saved time so the employee can modify it', async () => {
    mockApi(json(200, scheduled('17:45', '2026-12-14T22:45:00Z')))
    renderPage()

    expect(await hour()).toHaveValue('5')
    expect(minute()).toHaveValue('45')
    expect(period('PM')).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByText('Next run: Monday, December 14 at 5:45 PM.')).toBeInTheDocument()
  })

  it('cancel puts back the saved time', async () => {
    mockApi(json(200, scheduled('05:45', '2026-12-15T10:45:00Z')))
    renderPage()
    fireEvent.change(await hour(), { target: { value: '11' } })
    expect(screen.getByText('(not saved yet)', { exact: false })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(await hour()).toHaveValue('5')
  })

  it('shows the error the API returns for the time', async () => {
    mockApi(json(200, noSchedule), (url, init) =>
      url === '/api/collection-schedule' && init?.method === 'PUT'
        ? json(400, { fieldErrors: { runTime: 'Enter a time between 00:00 and 23:59.' } }) : undefined)
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Save schedule' }))
    expect(await screen.findByText('Enter a time between 00:00 and 23:59.')).toBeInTheDocument()
  })

  it('says so when the schedule cannot be saved', async () => {
    mockApi(json(200, noSchedule), (url, init) =>
      url === '/api/collection-schedule' && init?.method === 'PUT' ? json(500) : undefined)
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Save schedule' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('The schedule could not be saved. Please try again.')
  })
})
