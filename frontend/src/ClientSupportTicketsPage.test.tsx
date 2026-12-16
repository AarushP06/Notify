import { render, screen, within } from '@testing-library/react'
import { MemoryRouter, Outlet, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import ClientSupportTicketsPage, { ClientSupportTicketPage } from './ClientSupportTicketsPage'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const ticket = {
  id: 7, ticketNumber: 'SUP-000007', subject: 'Cannot find my father\'s notice', status: 'ANSWERED',
  createdAt: '2026-12-14T15:00:00Z', lastActivityAt: '2026-12-14T16:30:00Z', unread: true,
}

describe('My support tickets (client)', () => {
  it('marks a ticket with a new reply', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, {
      unreadCount: 1, tickets: [ticket, { ...ticket, id: 8, subject: 'Thanks', status: 'CLOSED', unread: false }],
    })))
    render(<MemoryRouter><ClientSupportTicketsPage /></MemoryRouter>)

    const first = (await screen.findByRole('link', { name: 'Cannot find my father\'s notice' })).closest('li')!
    expect(first).toHaveClass('unread')
    expect(within(first).getByText('New reply')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Cannot find my father\'s notice' })).toHaveAttribute('href', '/support/tickets/7')
    const second = screen.getByRole('link', { name: 'Thanks' }).closest('li')!
    expect(within(second).queryByText('New reply')).not.toBeInTheDocument()
  })

  it('invites the client to submit a ticket when they have none', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, { unreadCount: 0, tickets: [] })))
    render(<MemoryRouter><ClientSupportTicketsPage /></MemoryRouter>)
    expect(await screen.findByText('You haven\'t submitted a support ticket yet.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Submit a ticket' })).toHaveAttribute('href', '/support/new')
  })

  it('shows the support team\'s reply and refreshes the notification badge', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, {
      id: 7, ticketNumber: 'SUP-000007', subject: 'Cannot find my father\'s notice', description: 'I searched his name.',
      clientName: 'Sylvie Lapointe', status: 'ANSWERED', createdAt: '2026-12-14T15:00:00Z', closedAt: null,
      replies: [{ id: 1, message: 'We found it.', authorName: 'Notify support', createdAt: '2026-12-14T16:30:00Z' }],
    })))
    const refreshSupportBadge = vi.fn()
    render(
      <MemoryRouter initialEntries={['/support/tickets/7']}>
        <Routes>
          <Route element={<Outlet context={{ refreshSupportBadge }} />}>
            <Route path="/support/tickets/:id" element={<ClientSupportTicketPage />} />
          </Route>
        </Routes>
      </MemoryRouter>,
    )

    const thread = await screen.findByRole('list', { name: 'Conversation' })
    expect(within(thread).getByText('You')).toBeInTheDocument()
    expect(within(thread).getByText('I searched his name.')).toBeInTheDocument()
    expect(within(thread).getByText('Notify support')).toBeInTheDocument()
    expect(within(thread).getByText('We found it.')).toBeInTheDocument()
    expect(refreshSupportBadge).toHaveBeenCalledTimes(1)
  })
})
