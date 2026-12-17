import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import SupportInboxPage, { SupportTicketManagerPage } from './SupportInboxPage'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const openTicket = {
  id: 7, ticketNumber: 'SUP-000007', subject: 'Cannot find my father\'s notice', clientName: 'Sylvie Lapointe',
  status: 'OPEN', createdAt: '2026-12-14T15:00:00Z', lastActivityAt: '2026-12-14T15:00:00Z',
}
const details = (status: string, replies: unknown[] = [], closedAt: string | null = null) => ({
  id: 7, ticketNumber: 'SUP-000007', subject: 'Cannot find my father\'s notice',
  description: 'I searched his name but nothing comes up.', clientName: 'Sylvie Lapointe', status,
  createdAt: '2026-12-14T15:00:00Z', closedAt, replies,
})
const reply = { id: 1, message: 'We found it, here is the link.', authorName: 'Morgan Manager', createdAt: '2026-12-14T16:30:00Z' }

type Handler = (url: string, init?: RequestInit) => Response | undefined
function mockApi(handler: Handler) {
  const fetch = vi.fn((url: string, init?: RequestInit) => {
    const response = handler(url, init)
    return response ? Promise.resolve(response) : Promise.reject(new Error(`Unexpected request ${url}`))
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

function renderTicket() {
  return render(
    <MemoryRouter initialEntries={['/support/tickets/7']}>
      <Routes><Route path="/support/tickets/:id" element={<SupportTicketManagerPage />} /></Routes>
    </MemoryRouter>,
  )
}

describe('Support inbox (manager)', () => {
  it('lists the open tickets with the client, status and a link to each ticket', async () => {
    mockApi((url) => url === '/api/support-tickets?view=open'
      ? json(200, [openTicket, { ...openTicket, id: 8, ticketNumber: 'SUP-000008', subject: 'Phone number', status: 'ANSWERED' }])
      : undefined)
    render(<MemoryRouter><SupportInboxPage /></MemoryRouter>)

    const table = await screen.findByRole('table', { name: 'Open tickets' })
    const rows = within(table).getAllByRole('row')
    expect(within(rows[1]).getByRole('link', { name: 'Cannot find my father\'s notice' })).toHaveAttribute('href', '/support/tickets/7')
    expect(within(rows[1]).getByText('Sylvie Lapointe')).toBeInTheDocument()
    expect(within(rows[1]).getByText('Open')).toBeInTheDocument()
    expect(within(rows[2]).getByText('Answered')).toBeInTheDocument()
  })

  it('shows the closed tickets on their own tab', async () => {
    const fetch = mockApi((url) => url === '/api/support-tickets?view=open' ? json(200, [])
      : url === '/api/support-tickets?view=closed' ? json(200, [{ ...openTicket, status: 'CLOSED' }]) : undefined)
    render(<MemoryRouter><SupportInboxPage /></MemoryRouter>)

    expect(await screen.findByText('There are no open tickets. New client tickets appear here.')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('tab', { name: 'Closed' }))
    const table = await screen.findByRole('table', { name: 'Closed tickets' })
    expect(within(table).getByText('Closed')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/support-tickets?view=closed', expect.anything())
  })

  it('offers a retry when the tickets cannot be loaded', async () => {
    const fetch = vi.fn().mockRejectedValueOnce(new TypeError('Failed to fetch')).mockResolvedValueOnce(json(200, [openTicket]))
    vi.stubGlobal('fetch', fetch)
    render(<MemoryRouter><SupportInboxPage /></MemoryRouter>)
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('link', { name: 'Cannot find my father\'s notice' })).toBeInTheDocument()
  })
})

describe('Scenario 1: answer a ticket', () => {
  it('sends the reply and shows it on the ticket', async () => {
    const fetch = mockApi((url, init) => {
      if (url === '/api/support-tickets/7' && !init?.method) return json(200, details('OPEN'))
      if (url === '/api/support-tickets/7/replies' && init?.method === 'POST') return json(201, details('ANSWERED', [reply]))
      return undefined
    })
    renderTicket()

    expect(await screen.findByText('I searched his name but nothing comes up.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Close ticket' })).toBeDisabled()
    fireEvent.change(screen.getByLabelText('Your reply'), { target: { value: 'We found it, here is the link.' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send reply' }))

    expect(await screen.findByText('Reply sent. The client is notified in their support tickets.')).toBeInTheDocument()
    const thread = screen.getByRole('list', { name: 'Conversation' })
    expect(within(thread).getByText('We found it, here is the link.')).toBeInTheDocument()
    expect(within(thread).getByText('Morgan Manager')).toBeInTheDocument()
    expect(screen.getByLabelText('Your reply')).toHaveValue('')
    expect(screen.getByRole('button', { name: 'Close ticket' })).toBeEnabled()
    expect(fetch.mock.calls[1][1]).toMatchObject({ method: 'POST', body: JSON.stringify({ message: 'We found it, here is the link.' }) })
  })

  it('asks for a reply before sending, without calling the API', async () => {
    const fetch = mockApi((url, init) => url === '/api/support-tickets/7' && !init?.method ? json(200, details('OPEN')) : undefined)
    renderTicket()
    fireEvent.click(await screen.findByRole('button', { name: 'Send reply' }))
    expect(screen.getByText('Write a reply before sending it.')).toBeInTheDocument()
    expect(screen.getByLabelText('Your reply')).toHaveAttribute('aria-invalid', 'true')
    expect(fetch).toHaveBeenCalledTimes(1)
  })

  it('says why a reply was refused', async () => {
    mockApi((url, init) => {
      if (url === '/api/support-tickets/7' && !init?.method) return json(200, details('ANSWERED', [reply]))
      if (url === '/api/support-tickets/7/replies') return json(409, { detail: 'This ticket is closed. It can no longer be answered.' })
      return undefined
    })
    renderTicket()
    fireEvent.change(await screen.findByLabelText('Your reply'), { target: { value: 'One more thing' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send reply' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('This ticket is closed. It can no longer be answered.')
  })
})

describe('Scenario 2: close a ticket', () => {
  it('closes an answered ticket and shows it as closed', async () => {
    mockApi((url, init) => {
      if (url === '/api/support-tickets/7' && !init?.method) return json(200, details('ANSWERED', [reply]))
      if (url === '/api/support-tickets/7/close' && init?.method === 'POST') {
        return json(200, details('CLOSED', [reply], '2026-12-14T17:00:00Z'))
      }
      return undefined
    })
    renderTicket()

    fireEvent.click(await screen.findByRole('button', { name: 'Close ticket' }))

    expect(await screen.findByText('Ticket closed. It no longer appears in the open list.')).toBeInTheDocument()
    expect(screen.getByText(/This ticket was closed on Dec 14, 2026, 12:00 PM/)).toBeInTheDocument()
    expect(screen.queryByLabelText('Your reply')).not.toBeInTheDocument()
  })

  it('shows a closed ticket without the reply form', async () => {
    mockApi((url) => url === '/api/support-tickets/7' ? json(200, details('CLOSED', [reply], '2026-12-14T17:00:00Z')) : undefined)
    renderTicket()
    expect(await screen.findByText(/It can no longer be answered/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Send reply' })).not.toBeInTheDocument()
  })

  it('says when the ticket does not exist', async () => {
    mockApi((url) => url === '/api/support-tickets/7' ? json(404) : undefined)
    renderTicket()
    expect(await screen.findByRole('heading', { name: 'This ticket doesn\'t exist' })).toBeInTheDocument()
  })
})
