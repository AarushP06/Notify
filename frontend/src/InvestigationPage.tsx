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
  /** NTF-38: the case's latest transfer package, once prepared. NTF-33 adds the manager's decision. */
  transfer: {
    id: number; status: string; requestedAt: string
    decidedByName: string | null; decidedAt: string | null; decisionReason: string | null
  } | null
}

type EvidenceItem = { id: number; kind: 'NOTE' | 'LINK'; content: string; label: string | null;
  addedAt: string; addedBy: string; addedByName: string }
type HistoryItem = { type: string; title: string; details: string | null; timestamp: string;
  authorName: string | null }

function validEvidenceLink(value: string) {
  if (value !== value.trim()) return false
  if (/^\/notices\/\d+$/.test(value)) return true
  try {
    const url = new URL(value)
    return url.protocol === 'https:' && Boolean(url.hostname) && !url.username && !url.password
  } catch { return false }
}

function dateTime(value: string) {
  return new Intl.DateTimeFormat('en-CA', { dateStyle: 'medium', timeStyle: 'short',
    timeZone: 'America/Toronto' }).format(new Date(value))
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
  const text = (field: unknown) => typeof field === 'string' ? field : null
  return {
    id: value.id, status: value.status, requestedAt: value.requestedAt,
    decidedByName: text(value.decidedByName), decidedAt: text(value.decidedAt), decisionReason: text(value.decisionReason),
  }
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
 * One NTF-46 case with NTF-47 evidence and history and NTF-40's Close case form.
 * Only "Death confirmed" is offered here; "Client alive" belongs to NTF-41.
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
  const [evidence, setEvidence] = useState<EvidenceItem[]>([])
  const [history, setHistory] = useState<HistoryItem[]>([])
  const [relatedLoad, setRelatedLoad] = useState<'loading' | 'ready' | 'error'>('loading')
  const [adding, setAdding] = useState(false)
  const [evidenceKind, setEvidenceKind] = useState<'NOTE' | 'LINK'>('NOTE')
  const [evidenceContent, setEvidenceContent] = useState('')
  const [evidenceError, setEvidenceError] = useState<string | null>(null)
  const [evidenceMessage, setEvidenceMessage] = useState<string | null>(null)
  const [savingEvidence, setSavingEvidence] = useState(false)
  const [closedConflict, setClosedConflict] = useState(false)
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

  const refreshRelated = useCallback(async () => {
    const [evidenceResponse, historyResponse] = await Promise.all([
      api(`/api/investigations/${encodeURIComponent(id)}/evidence`),
      api(`/api/investigations/${encodeURIComponent(id)}/history`),
    ])
    if (!evidenceResponse.ok || !historyResponse.ok) throw new Error('Could not load case history')
    setEvidence(await evidenceResponse.json() as EvidenceItem[])
    setHistory(await historyResponse.json() as HistoryItem[])
    setRelatedLoad('ready')
  }, [api, id])

  useEffect(() => {
    if (load !== 'ready') return
    void Promise.resolve().then(refreshRelated).catch(() => setRelatedLoad('error'))
  }, [load, refreshRelated, attempt])

  async function saveEvidence(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (savingEvidence) return
    if (!evidenceContent.trim()) { setEvidenceError('Enter a note or link.'); return }
    if (evidenceContent.length > 2000) { setEvidenceError('Use 2000 characters or fewer.'); return }
    if (evidenceKind === 'LINK' && !validEvidenceLink(evidenceContent)) {
      setEvidenceError('Enter an HTTPS link or a notice path.'); return
    }
    setSavingEvidence(true)
    setEvidenceError(null)
    setEvidenceMessage(null)
    try {
      const response = await api(`/api/investigations/${encodeURIComponent(id)}/evidence`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ kind: evidenceKind, content: evidenceContent }),
      })
      if (response.status === 409) {
        setClosedConflict(true)
        setAdding(false)
        return
      }
      if (!response.ok) {
        setEvidenceError(readDetail(await response.json().catch(() => null), 'Could not save this item.'))
        return
      }
      setAdding(false)
      setEvidenceContent('')
      setEvidenceMessage(evidenceKind === 'NOTE' ? 'Note saved.' : 'Evidence saved.')
      const caseResponse = await api(`/api/investigations/${encodeURIComponent(id)}`)
      const updated = caseResponse.ok ? readInvestigation(await caseResponse.json()) : null
      if (updated) setInvestigation(updated)
      await refreshRelated()
    } catch {
      setEvidenceError('Could not save this item. Please try again.')
    } finally { setSavingEvidence(false) }
  }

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
        void refreshRelated().catch(() => setRelatedLoad('error'))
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

          <section className="investigation-card investigation-timeline-card" aria-labelledby={`${formId}-evidence`}>
            <h2 id={`${formId}-evidence`}>Evidence</h2>
            {relatedLoad === 'loading' ? <p role="status">Loading evidence…</p>
              : relatedLoad === 'error' ? <p role="alert">Could not load evidence and history. <button type="button"
                className="investigation-text-button" onClick={() => void refreshRelated().catch(() => setRelatedLoad('error'))}>Try again</button></p>
              : evidence.filter(item => item.kind === 'LINK').length === 0
              ? <p className="investigation-muted">No evidence yet.</p>
              : <ul className="investigation-evidence-list">{evidence.filter(item => item.kind === 'LINK').map(item => (
                <li key={item.id}><span aria-hidden="true">↗</span><div>
                  {item.content.startsWith('/notices/')
                    ? <Link to={item.content}>{item.label || item.content}</Link>
                    : <a href={item.content} target="_blank" rel="noopener noreferrer">{item.label || item.content}</a>}
                  <small>Added by {item.addedByName} · {dateTime(item.addedAt)}</small>
                </div></li>
              ))}</ul>}
            {investigation.status === 'CLOSED' || closedConflict
              ? <p className="investigation-muted">This case is closed. Evidence and notes can no longer be added.</p>
              : !adding && <button type="button" className="investigation-secondary"
                onClick={() => { setAdding(true); setEvidenceMessage(null); setEvidenceError(null) }}>+ Add evidence</button>}
            {evidenceMessage && <p role="status">{evidenceMessage}</p>}
            {adding && <form className="investigation-evidence-form" onSubmit={event => void saveEvidence(event)} noValidate>
              <fieldset><legend>Type</legend>
                <label><input type="radio" name="evidenceKind" checked={evidenceKind === 'NOTE'}
                  onChange={() => { setEvidenceKind('NOTE'); setEvidenceContent(''); setEvidenceError(null) }} />Note</label>
                <label><input type="radio" name="evidenceKind" checked={evidenceKind === 'LINK'}
                  onChange={() => { setEvidenceKind('LINK'); setEvidenceContent(''); setEvidenceError(null) }} />Link</label>
              </fieldset>
              {evidenceKind === 'NOTE' ? <>
                <label htmlFor={`${formId}-evidence-content`}>Note</label>
                <textarea id={`${formId}-evidence-content`} value={evidenceContent} rows={4}
                  onChange={event => setEvidenceContent(event.target.value)} />
                <small>{evidenceContent.length}/2000 characters</small>
              </> : <>
                <label htmlFor={`${formId}-evidence-link`}>Link</label>
                <input id={`${formId}-evidence-link`} type="url" value={evidenceContent}
                  onChange={event => setEvidenceContent(event.target.value)} />
                <button type="button" className="investigation-text-button"
                  onClick={() => setEvidenceContent(`/notices/${investigation.notice.id}`)}>
                  Link this case&apos;s obituary notice
                </button>
              </>}
              {evidenceError && <p className="investigation-error" role="alert">{evidenceError}</p>}
              <div className="investigation-actions">
                <button className="investigation-primary" type="submit" disabled={savingEvidence}>
                  {savingEvidence ? 'Saving…' : 'Save'}</button>
                <button className="investigation-secondary" type="button" disabled={savingEvidence}
                  onClick={() => { setAdding(false); setEvidenceContent(''); setEvidenceError(null) }}>Cancel</button>
              </div>
            </form>}
          </section>

          <section className="investigation-card investigation-timeline-card" aria-labelledby={`${formId}-history`}>
            <h2 id={`${formId}-history`}>History</h2>
            {relatedLoad === 'loading' ? <p role="status">Loading history…</p>
              : relatedLoad === 'error' ? <p role="alert">Could not load history.</p> : history.length === 0
              ? <p className="investigation-muted">No history yet.</p>
              : <ol className="investigation-history-list">{history.map((item, index) => <li key={`${item.type}-${item.timestamp}-${index}`}>
                <span className="investigation-history-dot" aria-hidden="true" />
                <div><strong>{item.title}</strong>{item.details && <p>{item.details}</p>}
                  <small>{dateTime(item.timestamp)} · {item.authorName ?? 'System'}</small></div>
              </li>)}</ol>}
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
            {investigation.transfer?.status === 'REJECTED' && (
              // NTF-33 Scenario 2: the reason the manager gave is attached to the reopened case.
              <div className="investigation-rejected" role="status">
                <strong>Transfer rejected</strong>
                {investigation.transfer.decidedByName && investigation.transfer.decidedAt &&
                  ` by ${investigation.transfer.decidedByName} on ${formatDate(investigation.transfer.decidedAt)}`}
                {investigation.transfer.decisionReason && <p>{investigation.transfer.decisionReason}</p>}
                {!closedAsDeathConfirmed &&
                  <p>The investigation is open again. Address the reason, then close the case as death confirmed to prepare a new transfer.</p>}
              </div>
            )}
            {investigation.transfer?.status === 'APPROVED' ? (
              <p className="investigation-closed" role="status">
                Transfer approved
                {investigation.transfer.decidedByName && investigation.transfer.decidedAt
                  ? ` by ${investigation.transfer.decidedByName} on ${formatDate(investigation.transfer.decidedAt)}.` : '.'}
              </p>
            ) : investigation.transfer && investigation.transfer.status !== 'REJECTED' ? (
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
            ) : investigation.transfer ? null : (
              <p className="investigation-hint">The death must be confirmed before a transfer can be prepared.</p>
            )}
          </section>
        </>
      )}
    </div>
  )
}
