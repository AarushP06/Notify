import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import NotificationsPanel from './NotificationsPanel'

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

const rejected = {
  id: 3, kind: 'TRANSFER_REJECTED', link: '/investigations/00000000-0000-0000-0000-000000004612',
  message: 'Your transfer for case #1043 (Chantal Tremblay) was rejected by Morgan Manager: Wrong person. The investigation is open again.',
  createdAt: '2026-12-16T15:00:00Z', read: false,
}

function renderPanel() {
  render(<MemoryRouter><NotificationsPanel /></MemoryRouter>)
}

describe('Notifications (NTF-33)', () => {
  it('shows the employee that a manager rejected their transfer, with a link to the case', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, [rejected])))
    renderPanel()

    expect(await screen.findByText(rejected.message)).toBeInTheDocument()
    expect(screen.getByText('1 new')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open the case' })).toHaveAttribute('href', rejected.link)
  })

  it('marks a notification as read', async () => {
    const fetch = vi.fn((_url: string, init?: RequestInit) => Promise.resolve(init?.method === 'POST'
      ? json(200, { ...rejected, read: true }) : json(200, [rejected])))
    vi.stubGlobal('fetch', fetch)
    renderPanel()

    fireEvent.click(await screen.findByRole('button', { name: 'Mark as read' }))

    expect(await screen.findByText(rejected.message)).toBeInTheDocument()
    await screen.findByRole('heading', { name: 'Notifications' })
    expect(screen.queryByRole('button', { name: 'Mark as read' })).not.toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/notifications/3/read', expect.objectContaining({ method: 'POST' }))
  })

  it('never links outside Notify', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, [{ ...rejected, link: '//evil.example/x' }])))
    renderPanel()

    expect(await screen.findByText(rejected.message)).toBeInTheDocument()
    expect(screen.queryByRole('link')).not.toBeInTheDocument()
  })

  it('says when there are none', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, [])))
    renderPanel()
    expect(await screen.findByText('You have no notifications.')).toBeInTheDocument()
  })

  it('says when they cannot be loaded', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(503)))
    renderPanel()
    expect(await screen.findByRole('alert')).toHaveTextContent('Your notifications could not be loaded.')
  })
})
