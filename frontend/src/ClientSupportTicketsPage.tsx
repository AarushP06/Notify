import { useEffect, useState } from 'react'
import { Link, useOutletContext, useParams } from 'react-router'
import type { GetAccessToken } from './auth'
import { Conversation, StatusPill } from './SupportInboxPage'
import { isTicketStatus, readDetails, supportFetch, ticketDate } from './supportApi'
import type { ClientTicket, TicketDetails } from './supportApi'
import './SupportTickets.css'

function readTickets(value: unknown): ClientTicket[] | null {
  if (typeof value !== 'object' || value === null) return null
  const tickets = (value as Record<string, unknown>).tickets
  if (!Array.isArray(tickets)) return null
  return tickets.every((row) => typeof row === 'object' && row !== null && typeof row.id === 'number' &&
    typeof row.subject === 'string' && isTicketStatus(row.status) && typeof row.unread === 'boolean')
    ? tickets as ClientTicket[] : null
}

/** NTF-43: a client's own support tickets. A ticket with a new reply (or newly closed) is marked "New reply". */
export default function ClientSupportTicketsPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const [load, setLoad] = useState<'loading' | 'ready' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [tickets, setTickets] = useState<ClientTicket[]>([])

  useEffect(() => {
    let active = true
    supportFetch('/api/clients/me/support-tickets', getAccessToken)
      .then(async (response) => {
        const rows = response.ok ? readTickets(await response.json()) : null
        if (!rows) throw new Error('Unexpected response')
        if (!active) return
        setTickets(rows)
        setLoad('ready')
      })
      .catch(() => { if (active) setLoad('error') })
    return () => { active = false }
  }, [attempt, getAccessToken])

  return (
    <div className="page-stack ticket-page ticket-client">
      <div className="ticket-title">
        <div>
          <h1>My support tickets</h1>
          <p>Our replies appear here. Tickets with a new reply are marked.</p>
        </div>
        <Link className="ticket-primary" to="/support/new">Submit a ticket</Link>
      </div>
      {load === 'loading' && <p role="status">Loading your tickets…</p>}
      {load === 'error' && (
        <div className="ticket-card" role="alert">
          <p>Your tickets could not be loaded. Please try again.</p>
          <button type="button" className="ticket-primary"
            onClick={() => { setLoad('loading'); setAttempt((value) => value + 1) }}>Try again</button>
        </div>
      )}
      {load === 'ready' && tickets.length === 0 && (
        <p className="ticket-card">You haven't submitted a support ticket yet.</p>
      )}
      {load === 'ready' && tickets.length > 0 && (
        <ul className="ticket-list">
          {tickets.map((ticket) => (
            <li key={ticket.id} className={`ticket-card${ticket.unread ? ' unread' : ''}`}>
              <div>
                <Link to={`/support/tickets/${ticket.id}`}>{ticket.subject}</Link>
                <span className="ticket-sub">{ticket.ticketNumber} · updated {ticketDate(ticket.lastActivityAt)}</span>
              </div>
              <div className="ticket-list-status">
                {ticket.unread && <span className="ticket-new">{ticket.status === 'CLOSED' ? 'Updated' : 'New reply'}</span>}
                <StatusPill status={ticket.status} />
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

/** NTF-43: one of the client's tickets with the support team's replies. Opening it clears the notification. */
export function ClientSupportTicketPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const { id = '' } = useParams()
  // The public shell's notification badge is refreshed once the ticket is marked as seen.
  const shell = useOutletContext<{ refreshSupportBadge?: () => void } | undefined>()
  const onSeen = shell?.refreshSupportBadge
  const [state, setState] = useState<{ id: string; ticket: TicketDetails | 'not-found' | 'error' } | null>(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    const key = `${attempt}:${id}`
    if (!/^\d+$/.test(id)) {
      Promise.resolve().then(() => { if (active) setState({ id: key, ticket: 'not-found' }) })
      return () => { active = false }
    }
    supportFetch(`/api/clients/me/support-tickets/${id}`, getAccessToken)
      .then(async (response) => {
        if (response.status === 404) return 'not-found' as const
        const details = response.ok ? readDetails(await response.json()) : null
        if (!details) throw new Error('Unexpected response')
        return details
      })
      .then((ticket) => {
        if (!active) return
        setState({ id: key, ticket })
        if (ticket !== 'not-found') onSeen?.()
      })
      .catch(() => { if (active) setState({ id: key, ticket: 'error' }) })
    return () => { active = false }
  }, [id, attempt, getAccessToken, onSeen])

  const back = <Link className="ticket-back" to="/support/tickets">← Back to my support tickets</Link>
  const ticket = state?.id === `${attempt}:${id}` ? state.ticket : null
  if (!ticket) return <p role="status">Loading your ticket…</p>
  if (ticket === 'not-found') return <div className="page-stack ticket-page">{back}<p className="ticket-card">This ticket doesn't exist.</p></div>
  if (ticket === 'error') return (
    <div className="page-stack ticket-page">{back}
      <div className="ticket-card" role="alert">
        <p>Your ticket could not be loaded. Please try again.</p>
        <button type="button" className="ticket-primary" onClick={() => setAttempt((value) => value + 1)}>Try again</button>
      </div>
    </div>
  )
  return (
    <div className="page-stack ticket-page ticket-client">
      {back}
      <div className="ticket-title">
        <div>
          <h1>{ticket.subject}</h1>
          <p>{ticket.ticketNumber} · submitted {ticketDate(ticket.createdAt)}</p>
        </div>
        <StatusPill status={ticket.status} />
      </div>
      <Conversation ticket={ticket} clientLabel="You" />
      {ticket.status === 'OPEN' && <p className="ticket-card">We received your ticket. We will reply here as soon as possible.</p>}
      {ticket.status === 'CLOSED' && (
        <p className="ticket-card">This ticket is closed. If you still need help, <Link to="/support/new">submit a new ticket</Link>.</p>
      )}
    </div>
  )
}
