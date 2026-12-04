import { useEffect, useState } from 'react'
import { ClientAccount, ClientAccountUnavailable } from './ClientAccount'

type Connection = 'checking' | 'connected' | 'database-unavailable' | 'unavailable'

const messages: Record<Connection, { title: string; detail: string }> = {
  checking: {
    title: 'Checking connection',
    detail: 'Connecting to the application and database.',
  },
  connected: {
    title: 'All systems connected',
    detail: 'The application and database are available.',
  },
  'database-unavailable': {
    title: 'Database unavailable',
    detail: 'The application is available. The database could not be reached. Please try again.',
  },
  unavailable: {
    title: 'Connection unavailable',
    detail: 'We could not reach the application. Please try again in a moment.',
  },
}

export default function App({ registrationEnabled = false }: { registrationEnabled?: boolean }) {
  const [connection, setConnection] = useState<Connection>('checking')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    let active = true
    const timeout = window.setTimeout(() => controller.abort(), 5000)

    async function checkConnection() {
      try {
        const response = await fetch('/api/status', {
          signal: controller.signal,
          cache: 'no-store',
        })
        const data: unknown = await response.json()
        let next: Connection = 'unavailable'
        if (typeof data === 'object' && data !== null && 'application' in data && 'database' in data) {
          if (response.ok && data.application === 'UP' && data.database === 'UP') {
            next = 'connected'
          } else if (response.status === 503 && data.application === 'UP' && data.database === 'DOWN') {
            next = 'database-unavailable'
          }
        }
        if (active) setConnection(next)
      } catch {
        if (active) setConnection('unavailable')
      } finally {
        window.clearTimeout(timeout)
      }
    }

    void checkConnection()
    return () => {
      active = false
      controller.abort()
      window.clearTimeout(timeout)
    }
  }, [attempt])

  const message = messages[connection]

  function retry() {
    setConnection('checking')
    setAttempt((value) => value + 1)
  }

  return (
    <div className="app-shell">
      <header className="site-header">
        <a className="wordmark" href="/" aria-label="NOTIFY home">
          <span className="brand-mark" aria-hidden="true">N</span>
          NOTIFY
        </a>
        <span className="environment">Development environment</span>
      </header>

      <main>
        <section className="welcome" aria-labelledby="welcome-heading">
          <p className="eyebrow">A shared foundation</p>
          <h1 id="welcome-heading">Welcome to NOTIFY<span>.</span></h1>
          <p className="subtitle">Notification of Obituary &amp; Transfer of Information</p>
          <p className="introduction">
            Bringing information together to support thoughtful, informed decisions.
          </p>
        </section>

        <section className="connection-card" aria-labelledby="connection-heading">
          <div className="card-heading">
            <span className="section-number" aria-hidden="true">01</span>
            <h2 id="connection-heading">Project connection</h2>
          </div>
          <div className="connection-result" role="status" aria-live="polite">
            <span className={`status-dot ${connection}`} aria-hidden="true" />
            <div>
              <h3>{message.title}</h3>
              <p>{message.detail}</p>
            </div>
          </div>
          <button type="button" onClick={retry} disabled={connection === 'checking'}>
            {connection === 'checking' ? 'Checking…' : 'Check again'}
            <span aria-hidden="true"> ↗</span>
          </button>
        </section>

        {registrationEnabled ? <ClientAccount /> : <ClientAccountUnavailable />}
      </main>

      <footer>
        <span>NOTIFY · Team 1</span>
        <span>Champlain College Saint-Lambert · External Client Project</span>
      </footer>
    </div>
  )
}
