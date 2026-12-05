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

export function useCurrentUser() {
  const [state, setState] = useState<UserState>({ kind: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    let active = true
    const timeout = window.setTimeout(() => controller.abort(), 5000)
    async function loadUser() {
      try {
        const response = await fetch('/api/me', { signal: controller.signal, cache: 'no-store' })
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
  }, [attempt])

  function retry() {
    setState({ kind: 'loading' })
    setAttempt((value) => value + 1)
  }

  return { state, retry }
}
