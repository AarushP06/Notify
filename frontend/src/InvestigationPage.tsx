import { useCallback, useEffect, useId, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useOutletContext, useParams } from 'react-router'
import type { GetAccessToken } from './auth'
import './InvestigationPage.css'

type Investigation = {
  id: string
  caseNumber: number
  matchStatus: 'PENDING' | 'CONFIRMED' | 'DISMISSED'
  client: { policyNumber: string; fullName: string; confirmedDeceased: boolean }
  notice: { id: number; fullName: string; deathDate: string }
  status: 'IN_REVIEW' | 'CLOSED'
  outcome: 'DEATH_CONFIRMED' | 'CLIENT_ALIVE' | null
  evidenceCount: number
  closingNote: string | null
  closedByName: string | null
  closedAt: string | null
  /** NTF-38: the case's transfer package, once prepared. */
  transfer: { id: number; status: string; requestedAt: string } | null
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function readInvestigation(value: unknown): Investigation | null {
  if (!isRecord(value)) return null
  const data = value
  const { client, notice } = data
  if (typeof data.id !== 'string' || typeof data.caseNumber !== 'number' ||
    (data.matchStatus !== 'PENDING' && data.matchStatus !== 'CONFIRMED' && data.matchStatus !== 'DISMISSED') ||
    (data.status !== 'IN_REVIEW' && data.status !== 'CLOSED') || typeof data.evidenceCount !== 'number' ||
    !isRecord(client) || typeof client.policyNumber !== 'string' || typeof client.fullName !== 'string' ||
    typeof client.confirmedDeceased !== 'boolean' || !isRecord(notice) || typeof notice.id !== 'number' ||
    typeof notice.fullName !== 'string' || typeof notice.deathDate !== 'string') return null
  return {
    id: data.id,
    caseNumber: data.caseNumber,
    matchStatus: data.matchStatus,
    client: { policyNumber: client.policyNumber, fullName: client.fullName, confirmedDeceased: client.confirmedDeceased },
    notice: { id: notice.id, fullName: notice.fullName, deathDate: notice.deathDate },
    status: data.status,
    outcome: data.outcome === 'DEATH_CONFIRMED' || data.outcome === 'CLIENT_ALIVE' ? data.outcome : null,
    evidenceCount: data.evidenceCount,
    closingNote: typeof data.closingNote === 'string' ? data.closingNote : null,
    closedByName: typeof data.closedByName === 'string' ? data.closedByName : null,
    closedAt: typeof data.closedAt === 'string' ? data.closedAt : null,
    transfer: readTransfer(data.transfer),
  }
}

function readTransfer(value: unknown): Investigation['transfer'] {
  if (!isRecord(value) || typeof value.id !== 'number' || typeof value.status !== 'string' ||
    typeof value.requestedAt !== 'string') return null
  return { id: value.id, status: value.status, requestedAt: value.requestedAt }
}

function formatDate(instant: string) {
  return new Date(instant).toLocaleDateString('en-CA', { year: 'numeric', month: 'long', day: 'numeric' })
}

function readDetail(value: unknown, fallback: string) {
  if (typeof value !== 'object' || value === null) return fallback
  const { detail, fieldErrors } = value as Record<string, unknown>
  if (typeof fieldErrors === 'object' && fieldErrors !== null) {
    const first = Object.values(fieldErrors).find((message) => typeof message === 'string')
    if (typeof first === 'string') return first
  }
  return typeof detail === 'string' ? detail : fallback
}

const outcomeLabels = { DEATH_CONFIRMED: 'Death confirmed', CLIENT_ALIVE: 'Client alive' } as const
const matchLabels = { PENDING: 'Not decided yet', CONFIRMED: 'Same person', DISMISSED: 'Different person' } as const

/**
 * NTF-40 (US-03.3): one investigation and the Close case panel (UC-10, Figures 65 and 66).
 * Only "Death confirmed" is offered: "Client alive" is NTF-41 and "Cannot confirm yet" saves evidence
 * (NTF-47). The ID is an NTF-46 case (candidate match); its Assess match page links here.
 */
export default function InvestigationPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const { id = '' } = useParams()
  const formId = useId()
  const api = useCallback(async (url: string, init: RequestInit = {}) => {
    const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
    const headers = new Headers(init.headers)
    if (token) headers.set('Authorization', `Bearer ${token}`)
    return fetch(url, { ...init, headers, cache: 'no-store' })
  }, [getAccessToken])

  const [load, setLoad] = useState<'loading' | 'ready' | 'not-found' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [investigation, setInvestigation] = useState<Investigation | null>(null)
  const [deathConfirmed, setDeathConfirmed] = useState(false)
  const [note, setNote] = useState('')
  const [formError, setFormError] = useState<string | null>(null)
  const [closing, setClosing] = useState(false)
  const [transferError, setTransferError] = useState<string | null>(null)
  const [preparing, setPreparing] = useState(false)
  // NTF-46's shell title shows "Case #…" once the case is loaded.
  const shell = useOutletContext<{ setMatchCaseNumber: (number: number) => void } | undefined>()
  const caseNumber = investigation?.caseNumber
  useEffect(() => { if (caseNumber !== undefined) shell?.setMatchCaseNumber(caseNumber) }, [caseNumber, shell])

  useEffect(() => {
    let active = true
    async function loadInvestigation() {
      try {
        const response = await api(`/api/investigations/${encodeURIComponent(id)}`)
        if (!active) return
        if (response.status === 404) {
          setLoad('not-found')
          return
        }
        const data = response.ok ? readInvestigation(await response.json()) : null
        if (!data) throw new Error('Unexpected response')
        if (!active) return
        setInvestigation(data)
        setLoad('ready')
      } catch {
        if (active) setLoad('error')
      }
    }
    void loadInvestigation()
    return () => { active = false }
  }, [id, attempt, api])

  async function close(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (closing) return
    if (!deathConfirmed) {
      setFormError('Choose an outcome.')
      return
    }
    if (!note.trim()) {
      setFormError('Write a closing note.')
      return
    }
    setClosing(true)
    setFormError(null)
    try {
      const response = await api(`/api/investigations/${encodeURIComponent(id)}/close`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ outcome: 'DEATH_CONFIRMED', closingNote: note }),
      })
      const body: unknown = await response.json().catch(() => null)
      const closed = response.ok ? readInvestigation(body) : null
      if (closed) {
        setInvestigation(closed)
        return
      }
      // Scenario 2 and the other refusals: the case stays open and the entries are kept.
      setFormError(readDetail(body, 'The investigation could not be closed. Please try again.'))
    } catch {
      setFormError('The investigation could not be closed. Please check your connection and try again.')
    } finally {
      setClosing(false)
    }
  }

  // NTF-38 (US-04.1): prepare the transfer package for the manager's review.
  async function prepareTransfer() {
    if (preparing) return
    setPreparing(true)
    setTransferError(null)
    try {
      const response = await api(`/api/investigations/${encodeURIComponent(id)}/transfer`, { method: 'POST' })
      const body: unknown = await response.json().catch(() => null)
      const transfer = response.ok ? readTransfer(body) : null
      if (transfer) {
        setInvestigation((current) => current && { ...current, transfer })
        return
      }
      // Scenario 2 and the other refusals: no package was created.
      setTransferError(readDetail(body, 'The transfer could not be prepared. Please try again.'))
    } catch {
      setTransferError('The transfer could not be prepared. Please check your connection and try again.')
    } finally {
      setPreparing(false)
    }
  }

  const closedAsDeathConfirmed = investigation?.status === 'CLOSED' && investigation.outcome === 'DEATH_CONFIRMED'

  return (
    <div className="investigation-page">
      <div className="investigation-head">
        <Link className="investigation-back" to="/investigations">Back to investigations</Link>
        <h1>Investigation</h1>
      </div>

      {load === 'loading' && <p role="status">Loading the investigation…</p>}
      {load === 'not-found' && (
        <div className="investigation-card" role="alert">
          <h2>Investigation not found</h2>
          <p>This investigation does not exist or the link is wrong.</p>
        </div>
      )}
      {load === 'error' && (
        <div className="investigation-card" role="alert">
          <h2>Could not load the investigation</h2>
          <p>Please check your connection and try again.</p>
          <button className="investigation-primary" type="button"
            onClick={() => { setLoad('loading'); setAttempt((value) => value + 1) }}>Try again</button>
        </div>
      )}

      {load === 'ready' && investigation && (
        <>
          <section className="investigation-card" aria-labelledby={`${formId}-case`}>
            <h2 id={`${formId}-case`}>Case details</h2>
            <dl className="investigation-details">
              <div><dt>Case</dt><dd>#{investigation.caseNumber}</dd></div>
              <div><dt>Client</dt><dd>{investigation.client.fullName} · Policy {investigation.client.policyNumber}</dd></div>
              <div><dt>Notice</dt><dd>
                <Link to={`/notices/${investigation.notice.id}`}>{investigation.notice.fullName}</Link>
                {` · Died ${investigation.notice.deathDate}`}
              </dd></div>
              <div><dt>Match decision</dt><dd>
                {matchLabels[investigation.matchStatus]}
                {investigation.status !== 'CLOSED' && (
                  <> · <Link to={`/investigations/matches/${investigation.id}`}>Assess match</Link></>)}
              </dd></div>
              <div>
                <dt>Status</dt>
                <dd>
                  <span className={`investigation-status ${investigation.status === 'CLOSED' ? 'closed' : 'open'}`}>
                    {investigation.status === 'CLOSED' ? 'Closed' : 'In review'}
                  </span>
                </dd>
              </div>
              <div><dt>Evidence</dt><dd>{investigation.evidenceCount === 1 ? '1 item' : `${investigation.evidenceCount} items`}</dd></div>
              {investigation.outcome && <div><dt>Outcome</dt><dd>{outcomeLabels[investigation.outcome]}</dd></div>}
              {investigation.client.confirmedDeceased && (
                <div><dt>Client status</dt><dd>Confirmed deceased</dd></div>
              )}
              {investigation.closingNote && <div><dt>Closing note</dt><dd>{investigation.closingNote}</dd></div>}
              {investigation.closedByName && <div><dt>Closed by</dt><dd>{investigation.closedByName}</dd></div>}
            </dl>
          </section>

          {investigation.status === 'CLOSED' ? (
            <p className="investigation-closed" role="status">
              This investigation is closed{investigation.outcome ? ` as ${outcomeLabels[investigation.outcome].toLowerCase()}` : ''}.
            </p>
          ) : (
            <form className="investigation-card" onSubmit={(event) => void close(event)} noValidate
              aria-labelledby={`${formId}-close`}>
              <h2 id={`${formId}-close`}>Close case</h2>
              {investigation.evidenceCount === 0 && (
                <p className="investigation-hint">This case has no evidence yet. Add evidence before confirming a death.</p>
              )}
              <fieldset className="investigation-outcomes">
                <legend>Outcome</legend>
                <label>
                  <input type="radio" name="outcome" value="DEATH_CONFIRMED" checked={deathConfirmed}
                    onChange={() => { setDeathConfirmed(true); setFormError(null) }} />
                  Death confirmed
                </label>
              </fieldset>
              <label htmlFor={`${formId}-note`}>Closing note</label>
              <textarea id={`${formId}-note`} name="closingNote" rows={4} maxLength={1000} value={note}
                placeholder="How the death was verified"
                onChange={(event) => { setNote(event.target.value); setFormError(null) }} />
              {formError && <p className="investigation-error" role="alert">{formError}</p>}
              <div className="investigation-actions">
                <button className="investigation-primary" type="submit" disabled={closing}>
                  {closing ? 'Closing…' : 'Close case'}
                </button>
              </div>
            </form>
          )}

          <section className="investigation-card" aria-labelledby={`${formId}-transfer`}>
            <h2 id={`${formId}-transfer`}>Transfer</h2>
            {investigation.transfer ? (
              <p className="investigation-closed" role="status">
                Transfer package sent to a manager for review on {formatDate(investigation.transfer.requestedAt)}.
              </p>
            ) : closedAsDeathConfirmed ? (
              <>
                <p>Prepare the transfer package with the client details, the evidence and the obituary notice. A manager reviews it before it is sent.</p>
                {transferError && <p className="investigation-error" role="alert">{transferError}</p>}
                <div className="investigation-actions">
                  <button className="investigation-primary" type="button" disabled={preparing}
                    onClick={() => void prepareTransfer()}>
                    {preparing ? 'Preparing…' : 'Prepare transfer'}
                  </button>
                </div>
              </>
            ) : (
              <p className="investigation-hint">The death must be confirmed before a transfer can be prepared.</p>
            )}
          </section>
        </>
      )}
    </div>
  )
}
