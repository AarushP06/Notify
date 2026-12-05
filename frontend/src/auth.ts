import { useEffect, useState } from 'react'

export type Role = 'EMPLOYEE' | 'MANAGER' | 'CLIENT'
export type User = { name: string; role: Role }
type UserState = { kind: 'loading' } | { kind: 'ready'; user: User } | { kind: 'sign-in' } | { kind: 'error' }

function isUser(value: unknown): value is User {
  if (typeof value !== 'object' || value === null) return false
  const candidate = value as Record<string, unknown>
  return typeof candidate.name === 'string' && candidate.name.trim().length > 0 &&
    (candidate.role === 'EMPLOYEE' || candidate.role === 'MANAGER' || candidate.role === 'CLIENT')
}

/** Returns an access token for the signed-in client (NTF-4, Auth0), or undefined for a visitor. */
export type GetAccessToken = () => Promise<string | undefined>

export function useCurrentUser(getAccessToken?: GetAccessToken) {
  const [state, setState] = useState<UserState>({ kind: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    let active = true
    const timeout = window.setTimeout(() => controller.abort(), 5000)
    async function loadUser() {
      try {
        // An expired Auth0 session is treated like a visitor: the API answers 401 and the
        // public site offers to sign in again.
        const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
        const response = await fetch('/api/me', {
          signal: controller.signal,
          cache: 'no-store',
          ...(token ? { headers: { Authorization: `Bearer ${token}` } } : {}),
        })
        if (response.status === 401) {
          if (active) setState({ kind: 'sign-in' })
          return
        }
        if (!response.ok) throw new Error('Unable to load user')
        const data: unknown = await response.json()
        if (!isUser(data)) throw new Error('Invalid user response')
        if (active) setState({ kind: 'ready', user: data })
      } catch {
        if (active) setState({ kind: 'error' })
      } finally {
        window.clearTimeout(timeout)
      }
    }
    void loadUser()
    return () => {
      active = false
      controller.abort()
      window.clearTimeout(timeout)
    }
  }, [attempt, getAccessToken])

  function retry() {
    setState({ kind: 'loading' })
    setAttempt((value) => value + 1)
  }

  return { state, retry }
}
