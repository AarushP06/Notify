import { useEffect, useState } from 'react'

type Status = 'checking' | 'connected' | 'database-unavailable' | 'unavailable'

const labels: Record<Status, string> = {
  checking: 'Checking connection',
  connected: 'System connected',
  'database-unavailable': 'Database unavailable',
  unavailable: 'Connection unavailable',
}

export default function StatusIndicator() {
  const [status, setStatus] = useState<Status>('checking')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    let active = true
    const timeout = window.setTimeout(() => controller.abort(), 5000)
    async function check() {
      try {
        const response = await fetch('/api/status', { signal: controller.signal, cache: 'no-store' })
        const data: unknown = await response.json()
        let next: Status = 'unavailable'
        if (typeof data === 'object' && data !== null && 'application' in data && 'database' in data) {
          if (response.ok && data.application === 'UP' && data.database === 'UP') next = 'connected'
          if (response.status === 503 && data.application === 'UP' && data.database === 'DOWN') next = 'database-unavailable'
        }
        if (active) setStatus(next)
      } catch {
        if (active) setStatus('unavailable')
      } finally {
        window.clearTimeout(timeout)
      }
    }
    void check()
    return () => {
      active = false
      controller.abort()
      window.clearTimeout(timeout)
    }
  }, [attempt])

  function retry() {
    setStatus('checking')
    setAttempt((value) => value + 1)
  }

  return (
    <div className={'system-status ' + status} role="status" aria-live="polite">
      <span className="system-status-dot" aria-hidden="true" />
      <span>{labels[status]}</span>
      {status !== 'checking' && <button type="button" onClick={retry} aria-label="Check connection again" title="Check connection again">↻</button>}
    </div>
  )
}
