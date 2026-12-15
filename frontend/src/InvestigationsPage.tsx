import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import type { GetAccessToken } from './auth'
import './InvestigationsPage.css'

type MatchStatus = 'PENDING' | 'CONFIRMED' | 'DISMISSED'
type Case = {
  id: string
  caseNumber: number
  clientName: string
  policyNumber: string
  score: number
  matchStatus: MatchStatus
  status: 'IN_REVIEW' | 'CLOSED'
  outcome: 'DEATH_CONFIRMED' | 'CLIENT_ALIVE' | null
}

function readCase(value: unknown): Case | null {
  if (typeof value !== 'object' || value === null) return null
  const row = value as Record<string, unknown>
  if (typeof row.id !== 'string' || typeof row.caseNumber !== 'number' || typeof row.clientName !== 'string' ||
    typeof row.policyNumber !== 'string' || typeof row.score !== 'number' ||
    (row.matchStatus !== 'PENDING' && row.matchStatus !== 'CONFIRMED' && row.matchStatus !== 'DISMISSED') ||
    (row.status !== 'IN_REVIEW' && row.status !== 'CLOSED')) return null
  return {
    id: row.id, caseNumber: row.caseNumber, clientName: row.clientName, policyNumber: row.policyNumber,
    score: row.score, matchStatus: row.matchStatus, status: row.status,
    outcome: row.outcome === 'DEATH_CONFIRMED' || row.outcome === 'CLIENT_ALIVE' ? row.outcome : null,
  }
}

const matchLabels: Record<MatchStatus, string> = {
  PENDING: 'Pending', CONFIRMED: 'Confirmed', DISMISSED: 'Dismissed',
}

function statusLabel(row: Case) {
  if (row.status === 'IN_REVIEW') return 'Open'
  if (row.outcome === 'DEATH_CONFIRMED') return 'Closed · death confirmed'
  if (row.outcome === 'CLIENT_ALIVE') return 'Closed · client alive'
  return 'Closed'
}

/**
 * The Investigations page (UC-10 step 1, Figure 65): every case, newest first. Each row links to its
 * match review (NTF-46) and its case details (NTF-40), using the case's own ID.
 */
export default function InvestigationsPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const api = useCallback(async (url: string) => {
    const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
    return fetch(url, { headers: token ? { Authorization: `Bearer ${token}` } : {}, cache: 'no-store' })
  }, [getAccessToken])
  const [load, setLoad] = useState<'loading' | 'ready' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [cases, setCases] = useState<Case[]>([])

  useEffect(() => {
    let active = true
    async function loadCases() {
      try {
        const response = await api('/api/investigations')
        const body: unknown = response.ok ? await response.json() : null
        if (!Array.isArray(body)) throw new Error('Unexpected response')
        const rows = body.map(readCase)
        if (rows.some((row) => row === null)) throw new Error('Unexpected response')
        if (!active) return
        setCases(rows as Case[])
        setLoad('ready')
      } catch {
        if (active) setLoad('error')
      }
    }
    void loadCases()
    return () => { active = false }
  }, [attempt, api])

  return (
    <div className="investigations-page">
      <h1>Investigations</h1>

      {load === 'loading' && <p role="status">Loading investigations…</p>}
      {load === 'error' && (
        <div className="investigations-card" role="alert">
          <p>The investigations could not be loaded. Please try again.</p>
          <button type="button" className="investigations-retry"
            onClick={() => { setLoad('loading'); setAttempt((value) => value + 1) }}>Try again</button>
        </div>
      )}
      {load === 'ready' && cases.length === 0 && (
        <p className="investigations-card">There are no investigation cases yet. New cases appear here when a
          possible match is found.</p>
      )}
      {load === 'ready' && cases.length > 0 && (
        <div className="investigations-card investigations-table-wrap">
          <table className="investigations-table" aria-label="Investigation cases">
            <thead>
              <tr>
                <th scope="col">Case</th><th scope="col">Client</th><th scope="col">Score</th>
                <th scope="col">Match decision</th><th scope="col">Status</th><th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {cases.map((row) => (
                <tr key={row.id}>
                  <td>#{row.caseNumber}</td>
                  <td>{row.clientName}<span className="investigations-sub">Policy {row.policyNumber}</span></td>
                  <td>{row.score}%</td>
                  <td>{matchLabels[row.matchStatus]}</td>
                  <td>{statusLabel(row)}</td>
                  <td className="investigations-actions">
                    {/* A final match can still be viewed, but is not offered for a new decision. */}
                    <Link to={`/investigations/matches/${row.id}`}
                      aria-label={`${row.matchStatus === 'PENDING' ? 'Assess' : 'View'} match for case ${row.caseNumber}`}>
                      {row.matchStatus === 'PENDING' ? 'Assess match' : 'View match'}
                    </Link>
                    <Link to={`/investigations/${row.id}`} aria-label={`Open case ${row.caseNumber}`}>Open case</Link>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
