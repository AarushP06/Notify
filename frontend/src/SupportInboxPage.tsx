import { useCallback, useEffect, useId, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useParams } from 'react-router'
import type { GetAccessToken } from './auth'
import { fieldError, isTicketStatus, problemDetail, readDetails, statusLabels, supportFetch, ticketDate } from './supportApi'
import type { ManagerTicket, TicketDetails, TicketStatus } from './supportApi'
import './SupportTickets.css'

function readTicket(value: unknown): ManagerTicket | null {
  if (typeof value !== 'object' || value === null) return null
  const row = value as Record<string, unknown>
  return typeof row.id === 'number' && typeof row.ticketNumber === 'string' && typeof row.subject === 'string' &&
    typeof row.clientName === 'string' && isTicketStatus(row.status) && typeof row.lastActivityAt === 'string'
    ? value as ManagerTicket : null
}

export function StatusPill({ status }: { status: TicketStatus }) {
  return <span className={`ticket-status ${status.toLowerCase()}`}>{statusLabels[status]}</span>
}

/** NTF-43: the manager's Support page, the open list (open and answered tickets) and the closed tickets. */
export default function SupportInboxPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const [view, setView] = useState<'open' | 'closed'>('open')
  const [load, setLoad] = useState<'loading' | 'ready' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [tickets, setTickets] = useState<ManagerTicket[]>([])

  useEffect(() => {
    let active = true
    async function loadTickets() {
      try {
        const response = await supportFetch(`/api/support-tickets?view=${view}`, getAccessToken)
        const body: unknown = response.ok ? await response.json() : null
        if (!Array.isArray(body)) throw new Error('Unexpected response')
        const rows = body.map(readTicket)
        if (rows.some((row) => row === null)) throw new Error('Unexpected response')
        if (!active) return
        setTickets(rows as ManagerTicket[])
        setLoad('ready')
      } catch {
        if (active) setLoad('error')
      }
    }
    void loadTickets()
    return () => { active = false }
  }, [view, attempt, getAccessToken])

  function show(next: 'open' | 'closed') {
    if (next === view) return
    setLoad('loading')
    setView(next)
  }

  return (
    <div className="ticket-page">
      <div className="ticket-head">
        <h1>Support tickets</h1>
        <p>Answer client questions, then close the ticket once they have their answer.</p>
      </div>
      <div className="ticket-tabs" role="tablist" aria-label="Tickets">
        <button type="button" role="tab" aria-selected={view === 'open'} onClick={() => show('open')}>Open</button>
        <button type="button" role="tab" aria-selected={view === 'closed'} onClick={() => show('closed')}>Closed</button>
      </div>

      {load === 'loading' && <p role="status">Loading support tickets…</p>}
      {load === 'error' && (
        <div className="ticket-card" role="alert">
          <p>The support tickets could not be loaded. Please try again.</p>
          <button type="button" className="ticket-primary"
            onClick={() => { setLoad('loading'); setAttempt((value) => value + 1) }}>Try again</button>
        </div>
      )}
      {load === 'ready' && tickets.length === 0 && (
        <p className="ticket-card">{view === 'open' ? 'There are no open tickets. New client tickets appear here.'
          : 'No ticket has been closed yet.'}</p>
      )}
      {load === 'ready' && tickets.length > 0 && (
        <div className="ticket-card ticket-table-wrap">
          <table className="ticket-table" aria-label={view === 'open' ? 'Open tickets' : 'Closed tickets'}>
            <thead>
              <tr><th scope="col">Ticket</th><th scope="col">Subject</th><th scope="col">Status</th><th scope="col">Last activity</th></tr>
            </thead>
            <tbody>
              {tickets.map((ticket) => (
                <tr key={ticket.id}>
                  <td className="ticket-number">{ticket.ticketNumber}</td>
                  <td>
                    <Link to={`/support/tickets/${ticket.id}`}>{ticket.subject}</Link>
                    <span className="ticket-sub">{ticket.clientName}</span>
                  </td>
                  <td><StatusPill status={ticket.status} /></td>
                  <td className="ticket-date">{ticketDate(ticket.lastActivityAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

export function Conversation({ ticket, clientLabel }: { ticket: TicketDetails; clientLabel: string }) {
  return (
    <ol className="ticket-thread" aria-label="Conversation">
      <li className="ticket-message from-client">
        <div className="ticket-message-head"><strong>{clientLabel}</strong><span>{ticketDate(ticket.createdAt)}</span></div>
        <p>{ticket.description}</p>
      </li>
      {ticket.replies.map((reply) => (
        <li key={reply.id} className="ticket-message from-support">
          <div className="ticket-message-head"><strong>{reply.authorName}</strong><span>{ticketDate(reply.createdAt)}</span></div>
          <p>{reply.message}</p>
        </li>
      ))}
    </ol>
  )
}

/** NTF-43: one ticket for a manager: the client's message, the replies, a reply form and Close. */
export function SupportTicketManagerPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const { id = '' } = useParams()
  const formId = useId()
  const [load, setLoad] = useState<'loading' | 'ready' | 'not-found' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [ticket, setTicket] = useState<TicketDetails | null>(null)
  const [message, setMessage] = useState('')
  const [messageError, setMessageError] = useState<string | null>(null)
  const [failure, setFailure] = useState<string | null>(null)
  const [confirmation, setConfirmation] = useState<string | null>(null)
  const [busy, setBusy] = useState<'reply' | 'close' | null>(null)

  const loadTicket = useCallback(async () => {
    if (!/^\d+$/.test(id)) return 'not-found' as const
    const response = await supportFetch(`/api/support-tickets/${id}`, getAccessToken)
    if (response.status === 404) return 'not-found' as const
    const details = response.ok ? readDetails(await response.json()) : null
    if (!details) throw new Error('Unexpected response')
    return details
  }, [id, getAccessToken])

  useEffect(() => {
    let active = true
    loadTicket()
      .then((result) => {
        if (!active) return
        if (result === 'not-found') { setLoad('not-found'); return }
        setTicket(result)
        setLoad('ready')
      })
      .catch(() => { if (active) setLoad('error') })
    return () => { active = false }
  }, [loadTicket, attempt])

  async function sendReply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!ticket || busy) return
    setFailure(null)
    setConfirmation(null)
    if (!message.trim()) { setMessageError('Write a reply before sending it.'); return }
    if (message.length > 5000) { setMessageError('The reply must be 5000 characters or fewer.'); return }
    setMessageError(null)
    setBusy('reply')
    try {
      const response = await supportFetch(`/api/support-tickets/${ticket.id}/replies`, getAccessToken,
        { method: 'POST', body: JSON.stringify({ message }) })
      if (response.status === 201) {
        const updated = readDetails(await response.json())
        if (updated) {
          setTicket(updated)
          setMessage('')
          setConfirmation('Reply sent. The client is notified in their support tickets.')
          return
        }
      }
      if (response.status === 400) {
        const error = await fieldError(response, 'message')
        if (error) { setMessageError(error); return }
      }
      setFailure(response.status === 409 ? (await problemDetail(response)) ?? 'This ticket can no longer be answered.'
        : 'The reply could not be sent. Please try again.')
    } catch {
      setFailure('The reply could not be sent. Please check your connection and try again.')
    } finally {
      setBusy(null)
    }
  }

  async function closeTicket() {
    if (!ticket || busy) return
    setFailure(null)
    setConfirmation(null)
    setBusy('close')
    try {
      const response = await supportFetch(`/api/support-tickets/${ticket.id}/close`, getAccessToken, { method: 'POST' })
      const updated = response.ok ? readDetails(await response.json()) : null
      if (updated) {
        setTicket(updated)
        setConfirmation('Ticket closed. It no longer appears in the open list.')
        return
      }
      setFailure(response.status === 409 ? (await problemDetail(response)) ?? 'This ticket cannot be closed yet.'
        : 'The ticket could not be closed. Please try again.')
    } catch {
      setFailure('The ticket could not be closed. Please check your connection and try again.')
    } finally {
      setBusy(null)
    }
  }

  const back = <Link className="ticket-back" to="/support">← Back to support tickets</Link>
  if (load === 'loading') return <p role="status">Loading the ticket…</p>
  if (load === 'not-found') return <div className="ticket-page">{back}<div className="ticket-card"><h1>This ticket doesn't exist</h1></div></div>
  if (load === 'error' || !ticket) return (
    <div className="ticket-page">{back}
      <div className="ticket-card" role="alert">
        <p>The ticket could not be loaded. Please try again.</p>
        <button type="button" className="ticket-primary"
          onClick={() => { setLoad('loading'); setAttempt((value) => value + 1) }}>Try again</button>
      </div>
    </div>
  )

  const closed = ticket.status === 'CLOSED'
  return (
    <div className="ticket-page">
      {back}
      <div className="ticket-title">
        <div>
          <h1>{ticket.subject}</h1>
          <p>{ticket.ticketNumber} · from {ticket.clientName} · opened {ticketDate(ticket.createdAt)}</p>
        </div>
        <StatusPill status={ticket.status} />
      </div>

      <Conversation ticket={ticket} clientLabel={ticket.clientName} />

      {failure && <p className="ticket-error" role="alert">{failure}</p>}
      {confirmation && <p className="ticket-saved" role="status">{confirmation}</p>}

      {closed ? (
        <p className="ticket-card ticket-closed-note">
          This ticket was closed{ticket.closedAt ? ` on ${ticketDate(ticket.closedAt)}` : ''}. It can no longer be answered.
        </p>
      ) : (
        <form className="ticket-card ticket-reply" onSubmit={sendReply} noValidate aria-labelledby={`${formId}-title`}>
          <h2 id={`${formId}-title`}>Reply to {ticket.clientName}</h2>
          <label htmlFor={`${formId}-message`} className="ticket-label">Your reply</label>
          <textarea id={`${formId}-message`} rows={5} maxLength={5000} value={message} disabled={busy !== null}
            aria-invalid={messageError ? true : undefined}
            aria-describedby={messageError ? `${formId}-error` : `${formId}-hint`}
            onChange={(event) => { setMessage(event.target.value); setMessageError(null); setConfirmation(null) }} />
          {messageError
            ? <p className="ticket-field-error" id={`${formId}-error`}>{messageError}</p>
            : <p className="ticket-hint" id={`${formId}-hint`}>The client sees your reply as coming from Notify support.</p>}
          <div className="ticket-actions">
            <button className="ticket-primary" type="submit" disabled={busy !== null}>
              {busy === 'reply' ? 'Sending…' : 'Send reply'}
            </button>
            <button className="ticket-secondary" type="button" onClick={() => { void closeTicket() }}
              disabled={busy !== null || ticket.status !== 'ANSWERED'}
              title={ticket.status !== 'ANSWERED' ? 'Reply to the client before closing this ticket.' : undefined}>
              {busy === 'close' ? 'Closing…' : 'Close ticket'}
            </button>
          </div>
          {ticket.status === 'OPEN' && <p className="ticket-hint">You can close the ticket after you reply.</p>}
        </form>
      )}
    </div>
  )
}
