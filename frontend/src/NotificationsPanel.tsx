import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import type { GetAccessToken } from './auth'
import './NotificationsPanel.css'

type Notification = { id: number; kind: string; message: string; link: string | null; createdAt: string; read: boolean }

function readNotification(value: unknown): Notification | null {
  if (typeof value !== 'object' || value === null) return null
  const item = value as Record<string, unknown>
  if (typeof item.id !== 'number' || typeof item.kind !== 'string' || typeof item.message !== 'string' ||
    typeof item.createdAt !== 'string' || typeof item.read !== 'boolean') return null
  // Only app paths: a link from the API never leaves Notify.
  const link = typeof item.link === 'string' && item.link.startsWith('/') && !item.link.startsWith('//') ? item.link : null
  return { id: item.id, kind: item.kind, message: item.message, link, createdAt: item.createdAt, read: item.read }
}

function formatDate(instant: string) {
  return new Date(instant).toLocaleString('en-CA', { dateStyle: 'medium', timeStyle: 'short' })
}

/**
 * NTF-33 (US-04.2): the signed-in staff member's notifications, such as a manager approving or rejecting
 * a transfer they prepared. Each person only sees their own.
 */
export default function NotificationsPanel({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const [load, setLoad] = useState<'loading' | 'ready' | 'error'>('loading')
  const [notifications, setNotifications] = useState<Notification[]>([])
  const api = useCallback(async (url: string, init: RequestInit = {}) => {
    const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
    const headers = new Headers(init.headers)
    if (token) headers.set('Authorization', `Bearer ${token}`)
    return fetch(url, { ...init, headers, cache: 'no-store' })
  }, [getAccessToken])

  useEffect(() => {
    let active = true
    void (async () => {
      try {
        const response = await api('/api/notifications')
        const body: unknown = response.ok ? await response.json() : null
        if (!Array.isArray(body)) throw new Error('Unexpected response')
        if (!active) return
        setNotifications(body.map(readNotification).filter((item): item is Notification => item !== null))
        setLoad('ready')
      } catch {
        if (active) setLoad('error')
      }
    })()
    return () => { active = false }
  }, [api])

  async function markRead(id: number) {
    try {
      const response = await api(`/api/notifications/${id}/read`, { method: 'POST' })
      if (response.ok) {
        setNotifications((current) => current.map((item) => item.id === id ? { ...item, read: true } : item))
      }
    } catch {
      // Still unread; the person can try again.
    }
  }

  const unread = notifications.filter((item) => !item.read).length
  return (
    <section className="content-card notifications" aria-labelledby="notifications-title">
      <h2 id="notifications-title">Notifications{unread > 0 && <span className="notifications-count">{unread} new</span>}</h2>
      {load === 'loading' && <p role="status">Loading notifications…</p>}
      {load === 'error' && <p role="alert">Your notifications could not be loaded. Please refresh the page.</p>}
      {load === 'ready' && notifications.length === 0 && <p>You have no notifications.</p>}
      {load === 'ready' && notifications.length > 0 && (
        <ul className="notifications-list">
          {notifications.map((item) => (
            <li key={item.id} className={item.read ? 'notification' : 'notification notification-unread'}>
              <p>{item.message}</p>
              <div className="notification-meta">
                <time dateTime={item.createdAt}>{formatDate(item.createdAt)}</time>
                {item.link && <Link to={item.link} onClick={() => { if (!item.read) void markRead(item.id) }}>Open the case</Link>}
                {!item.read && (
                  <button type="button" onClick={() => void markRead(item.id)}>Mark as read</button>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
