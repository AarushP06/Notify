/** NTF-43: support tickets for managers (/api/support-tickets) and clients (/api/clients/me/support-tickets). */
import type { GetAccessToken } from './auth'

export type TicketStatus = 'OPEN' | 'ANSWERED' | 'CLOSED'

export type ManagerTicket = {
  id: number
  ticketNumber: string
  subject: string
  clientName: string
  status: TicketStatus
  createdAt: string
  lastActivityAt: string
}

export type TicketReply = { id: number; message: string; authorName: string; createdAt: string }

export type TicketDetails = {
  id: number
  ticketNumber: string
  subject: string
  description: string
  clientName: string
  status: TicketStatus
  createdAt: string
  closedAt: string | null
  replies: TicketReply[]
}

export type ClientTicket = {
  id: number
  ticketNumber: string
  subject: string
  status: TicketStatus
  createdAt: string
  lastActivityAt: string
  unread: boolean
}

export type ClientTickets = { unreadCount: number; tickets: ClientTicket[] }

export const statusLabels: Record<TicketStatus, string> = { OPEN: 'Open', ANSWERED: 'Answered', CLOSED: 'Closed' }

export function isTicketStatus(value: unknown): value is TicketStatus {
  return value === 'OPEN' || value === 'ANSWERED' || value === 'CLOSED'
}

/** "Dec 14, 2026, 3:05 PM" in Montréal time. */
export function ticketDate(iso: string) {
  return new Date(iso).toLocaleString('en-US', {
    month: 'short', day: 'numeric', year: 'numeric', hour: 'numeric', minute: '2-digit', timeZone: 'America/Toronto',
  })
}

export async function supportFetch(url: string, getAccessToken?: GetAccessToken, init: RequestInit = {}) {
  const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
  const headers = new Headers(init.headers)
  headers.set('Accept', 'application/json')
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (init.body) headers.set('Content-Type', 'application/json')
  return fetch(url, { ...init, headers, cache: 'no-store' })
}

export function readDetails(value: unknown): TicketDetails | null {
  if (typeof value !== 'object' || value === null) return null
  const ticket = value as Record<string, unknown>
  if (typeof ticket.id !== 'number' || typeof ticket.ticketNumber !== 'string' || typeof ticket.subject !== 'string' ||
    typeof ticket.description !== 'string' || !isTicketStatus(ticket.status) || !Array.isArray(ticket.replies)) return null
  return value as TicketDetails
}

/** The ProblemDetail message the API returns (for example a 409), or null. */
export async function problemDetail(response: Response) {
  const body: unknown = await response.json().catch(() => null)
  const detail = typeof body === 'object' && body !== null ? (body as Record<string, unknown>).detail : null
  return typeof detail === 'string' ? detail : null
}

export async function fieldError(response: Response, field: string) {
  const body: unknown = await response.clone().json().catch(() => null)
  const errors = typeof body === 'object' && body !== null ? (body as Record<string, unknown>).fieldErrors : null
  const message = typeof errors === 'object' && errors !== null ? (errors as Record<string, unknown>)[field] : null
  return typeof message === 'string' ? message : null
}
