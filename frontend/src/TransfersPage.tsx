import { useEffect, useState } from 'react'
import { Link, NavLink } from 'react-router'
import type { GetAccessToken } from './auth'
import './TransfersPage.css'

type Transfer = {
  id: number
  caseId: string
  caseNumber: number
  status: string
  requestedByName: string
  requestedAt: string
  client: { policyNumber: string; fullName: string; birthDate: string; city: string; dateOfDeath: string }
  notice: { id: number; fullName: string; deathDate: string; newspaper: string; publishedOn: string }
  investigation: { closingNote: string; closedByName: string }
  evidence: { kind: string; content: string }[]
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function strings(value: unknown, keys: string[]): value is Record<string, string> {
  return isRecord(value) && keys.every((key) => typeof value[key] === 'string')
}

function readTransfer(value: unknown): Transfer | null {
  if (!isRecord(value)) return null
  const { client, notice, investigation, evidence } = value
  if (typeof value.id !== 'number' || typeof value.caseNumber !== 'number' ||
    !strings(value, ['caseId', 'status', 'requestedByName', 'requestedAt']) ||
    !strings(client, ['policyNumber', 'fullName', 'birthDate', 'city', 'dateOfDeath']) ||
    !isRecord(notice) || typeof notice.id !== 'number' ||
    !strings(notice, ['fullName', 'deathDate', 'newspaper', 'publishedOn']) ||
    !strings(investigation, ['closingNote', 'closedByName']) || !Array.isArray(evidence)) return null
  return {
    id: value.id,
    caseId: value.caseId as string,
    caseNumber: value.caseNumber,
    status: value.status as string,
    requestedByName: value.requestedByName as string,
    requestedAt: value.requestedAt as string,
    client: {
      policyNumber: client.policyNumber, fullName: client.fullName, birthDate: client.birthDate,
      city: client.city, dateOfDeath: client.dateOfDeath,
    },
    notice: {
      id: notice.id, fullName: notice.fullName as string, deathDate: notice.deathDate as string,
      newspaper: notice.newspaper as string, publishedOn: notice.publishedOn as string,
    },
    investigation: { closingNote: investigation.closingNote, closedByName: investigation.closedByName },
    evidence: evidence.filter((item) => strings(item, ['kind', 'content']))
      .map((item) => ({ kind: item.kind, content: item.content })),
  }
}

const statusLabels: Record<string, string> = { PENDING_APPROVAL: 'Waiting for review' }
const evidenceLabels: Record<string, string> = { NOTE: 'Note', LINK: 'Link', DOCUMENT: 'Document' }

function formatDate(instant: string) {
  return new Date(instant).toLocaleDateString('en-CA', { year: 'numeric', month: 'long', day: 'numeric' })
}

/**
 * NTF-38 (US-04.1): the transfer packages employees prepared, for the manager's review.
 * Approving one is NTF-33; where approved transfers go is NTF-24's destination.
 */
export default function TransfersPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const [load, setLoad] = useState<'loading' | 'ready' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [transfers, setTransfers] = useState<Transfer[]>([])

  useEffect(() => {
    let active = true
    async function loadTransfers() {
      try {
        const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
        const response = await fetch('/api/transfers', {
          headers: token ? { Authorization: `Bearer ${token}` } : undefined, cache: 'no-store',
        })
        const body: unknown = response.ok ? await response.json() : null
        if (!Array.isArray(body)) throw new Error('Unexpected response')
        const list = body.map(readTransfer)
        if (list.some((transfer) => transfer === null)) throw new Error('Unexpected response')
        if (!active) return
        setTransfers(list as Transfer[])
        setLoad('ready')
      } catch {
        if (active) setLoad('error')
      }
    }
    void loadTransfers()
    return () => { active = false }
  }, [getAccessToken, attempt])

  return (
    <div className="page-stack transfers-page">
      <div className="transfers-head">
        <div>
          <h1>Transfers</h1>
          <p>Transfer packages prepared after a death was confirmed, waiting for your review.</p>
        </div>
        <NavLink className="transfers-destination" to="/transfers/destination">Set the transfer destination</NavLink>
      </div>

      {load === 'loading' && <p role="status">Loading transfers…</p>}
      {load === 'error' && (
        <div className="content-card" role="alert">
          <p>The transfers could not be loaded. Please check your connection and try again.</p>
          <button className="transfers-retry" type="button"
            onClick={() => { setLoad('loading'); setAttempt((value) => value + 1) }}>Try again</button>
        </div>
      )}
      {load === 'ready' && transfers.length === 0 && (
        <div className="content-card"><p>No transfers are waiting for review.</p></div>
      )}
      {load === 'ready' && transfers.map((transfer) => (
        <article key={transfer.id} className="transfer-card" aria-labelledby={`transfer-${transfer.id}`}>
          <header className="transfer-card-head">
            <h2 id={`transfer-${transfer.id}`}>Case #{transfer.caseNumber} · {transfer.client.fullName}</h2>
            <span className="transfer-status">{statusLabels[transfer.status] ?? transfer.status}</span>
          </header>
          <p className="transfer-meta">
            Prepared by {transfer.requestedByName} on {formatDate(transfer.requestedAt)} ·{' '}
            <Link to={`/investigations/${transfer.caseId}`}>Open the case</Link>
          </p>
          <dl className="transfer-details">
            <div><dt>Policy</dt><dd>{transfer.client.policyNumber}</dd></div>
            <div><dt>Client</dt><dd>{transfer.client.fullName} · Born {transfer.client.birthDate} · {transfer.client.city}</dd></div>
            <div><dt>Date of death</dt><dd>{transfer.client.dateOfDeath}</dd></div>
            <div><dt>Notice</dt><dd>
              <Link to={`/notices/${transfer.notice.id}`}>{transfer.notice.fullName}</Link>
              {` · ${transfer.notice.newspaper}, ${transfer.notice.publishedOn}`}
            </dd></div>
            <div><dt>Closing note</dt><dd>{transfer.investigation.closingNote} ({transfer.investigation.closedByName})</dd></div>
            <div><dt>Evidence</dt><dd>
              {transfer.evidence.length === 0 ? 'None' : (
                <ul className="transfer-evidence">
                  {transfer.evidence.map((item, index) => (
                    <li key={index}><strong>{evidenceLabels[item.kind] ?? item.kind}:</strong> {item.content}</li>
                  ))}
                </ul>
              )}
            </dd></div>
          </dl>
        </article>
      ))}
    </div>
  )
}
