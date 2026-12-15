import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useOutletContext, useParams } from 'react-router'
import type { GetAccessToken } from './auth'
import { longDate } from './noticeApi'
import { decideMatch, getMatch } from './matchApi'
import type { CandidateMatch, ComparedField, ComparisonResult, MatchDecision, MatchResult } from './matchApi'
import backArrow from './assets/figma/arrow-left.svg'
import './AssessMatchPage.css'

const fields = [
  ['FULL_NAME', 'Full name'], ['DATE_OF_BIRTH', 'Date of birth'], ['CITY', 'City'],
  ['SPOUSE', 'Spouse'], ['DATE_OF_DEATH', 'Date of death'],
] as const
const results: Record<ComparisonResult, { label: string; icon: string }> = {
  AGREES: { label: 'Agrees', icon: '✓' },
  DIFFERS: { label: 'Differs', icon: '✕' },
  NEEDS_REVIEW: { label: 'Needs review', icon: '⚠' },
  NO_INFORMATION: { label: 'No information', icon: '◷' },
}
const choices: { value: MatchDecision; title: string; detail: string }[] = [
  { value: 'SAME_PERSON', title: 'Same person', detail: 'Confirms this match. The client record is unchanged.' },
  { value: 'DIFFERENT_PERSON', title: 'Different person', detail: 'Dismisses this possible match. The client record is unchanged.' },
  { value: 'NOT_SURE', title: 'Not sure yet', detail: 'Leaves the review pending. Add evidence and come back.' },
]

function decisionDate(instant: string) {
  return new Date(instant).toLocaleDateString('en-CA', {
    year: 'numeric', month: 'long', day: 'numeric', timeZone: 'America/Toronto',
  })
}

function ComparisonCard({ kind, match }: { kind: 'client' | 'notice'; match: CandidateMatch }) {
  const notice = kind === 'notice'
  return <section className="assess-card" aria-label={notice ? 'Obituary notice' : 'Client record'}>
    <header className="assess-card-head">
      <div>
        <h2>{notice ? 'Obituary notice' : 'Client record'}</h2>
        <p>{notice ? `Source: ${match.notice.newspaper} · published ${longDate(match.notice.publishedOn)}`
          : `From your client records · Policy ${match.client.policyNumber}`}</p>
      </div>
      {notice && <Link to={`/notices/${match.notice.id}`}>View notice <span aria-hidden="true">→</span></Link>}
    </header>
    <dl className="assess-fields">
      {fields.map(([key, label]) => {
        const comparison: ComparedField | undefined = match.comparedFields.find((item) => item.field === key)
        const rawValue = notice ? comparison?.noticeValue : comparison?.clientValue
        const value = key === 'DATE_OF_DEATH' && rawValue && /^\d{4}-\d{2}-\d{2}$/.test(rawValue)
          ? longDate(rawValue) : rawValue
        return <div className="assess-field" key={key}>
          <dt>{label}</dt><dd>{value || 'Not on record'}</dd>
          {notice && comparison && <span className={`assess-result ${comparison.result.toLowerCase()}`}>
            <span aria-hidden="true">{results[comparison.result].icon}</span>{results[comparison.result].label}
          </span>}
        </div>
      })}
    </dl>
  </section>
}

function StatusLine({ match }: { match: CandidateMatch }) {
  const pendingReview = match.status === 'PENDING' && match.decidedAt !== null
  const label = match.status === 'CONFIRMED' ? 'Confirmed match'
    : match.status === 'DISMISSED' ? 'Dismissed'
      : pendingReview ? 'Review pending' : 'Possible match'
  const className = match.status === 'CONFIRMED' ? 'confirmed'
    : match.status === 'DISMISSED' ? 'dismissed'
      : pendingReview ? 'review-pending' : match.strength.toLowerCase()
  return <>
    <div className="assess-status-line">
      <span className={`assess-status ${className}`}>{label}</span>
      <strong className={match.strength === 'WEAK' ? 'assess-score-weak' : undefined}>{match.score}% match confidence</strong>
      <span className="assess-status-note">{match.decidedAt
        ? `Saved by ${match.decidedByName ?? 'a team member'} · ${decisionDate(match.decidedAt)}`
        : 'It becomes a confirmed match only after you save "Same person".'}</span>
    </div>
    {match.strength === 'WEAK' && <p className="assess-weak" role="note">
      <span aria-hidden="true">⚠</span> Weak match: {match.score}%. Most fields don't agree. Check carefully or dismiss it.
    </p>}
  </>
}

function SavedDecision({ match, onChange }: { match: CandidateMatch; onChange: () => void }) {
  const confirmed = match.status === 'CONFIRMED'
  const dismissed = match.status === 'DISMISSED'
  return <section className="assess-decision assess-card" aria-label="Decision saved">
    <h2>Decision saved</h2>
    <div className="assess-saved-body">
      <div><strong>{confirmed ? 'Marked as the same person.'
        : dismissed ? 'Marked as a different person.' : 'Marked as not sure yet.'}</strong>
        <p>{confirmed ? `Case #${match.caseNumber} is now a confirmed match.`
          : dismissed ? 'The possible match was rejected. The client record is unchanged.'
            : 'The review stays pending. Add evidence, then come back to decide.'}</p>
      </div>
      <div className="assess-saved-actions">
        {!confirmed && !dismissed && <button type="button" className="assess-text-button" onClick={onChange}>Change decision</button>}
        <Link className="assess-outline" to="/investigations">Back to investigations</Link>
      </div>
    </div>
  </section>
}

function DecisionForm({ match, getAccessToken, onSaved }: {
  match: CandidateMatch; getAccessToken?: GetAccessToken; onSaved: (match: CandidateMatch) => void
}) {
  const [choice, setChoice] = useState<MatchDecision | null>(null)
  const [reason, setReason] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!choice || saving) return
    setError(null)
    setSaving(true)
    const result = await decideMatch(match.id, choice, reason, getAccessToken)
    setSaving(false)
    if (result.kind === 'found') onSaved(result.match)
    else if (result.kind === 'conflict') setError('This match has already been decided. Refresh the page to see its latest status.')
    else if (result.kind === 'invalid') setError('Check the decision and keep the reason under 500 characters.')
    else setError('The decision could not be saved. Please try again.')
  }

  return <section className="assess-decision assess-card" aria-label="Your decision">
    <header><h2>Your decision</h2><p>Is this the same person?</p></header>
    <form onSubmit={(event) => void submit(event)}>
      {error && <p className="assess-alert" role="alert">{error}</p>}
      <fieldset className="assess-options"><legend className="visually-hidden">Your decision</legend>
        {choices.map((option) => <label className={`assess-option ${choice === option.value ? 'selected' : ''}`} key={option.value}>
          <input type="radio" name="decision" value={option.value} checked={choice === option.value}
            onChange={() => setChoice(option.value)} disabled={saving} />
          <span><strong>{option.title}</strong><small>{option.detail}</small></span>
        </label>)}
      </fieldset>
      <p className="assess-form-note">Saving updates the match status and adds your decision to its history.</p>
      <div className="assess-form-bottom">
        <label className="assess-reason">Reason (optional)
          <input value={reason} onChange={(event) => setReason(event.target.value)} maxLength={500}
            placeholder="Add a short note" disabled={saving} />
        </label>
        <Link className="assess-outline" to="/investigations">Cancel</Link>
        <button className="assess-save" type="submit" disabled={!choice || saving}>
          {saving ? 'Saving…' : 'Save decision'}
        </button>
      </div>
    </form>
  </section>
}

function MatchView({ match, getAccessToken, onSaved }: {
  match: CandidateMatch; getAccessToken?: GetAccessToken; onSaved: (match: CandidateMatch) => void
}) {
  const shell = useOutletContext<{ setMatchCaseNumber: (number: number) => void } | undefined>()
  const [fullText, setFullText] = useState(false)
  const [editingPending, setEditingPending] = useState(false)
  const hints = match.comparedFields.filter((field) => field.result === 'NEEDS_REVIEW' && field.hint)
  useEffect(() => { shell?.setMatchCaseNumber(match.caseNumber) }, [match.caseNumber, shell])
  return <div className="assess-page">
    <div className="assess-page-head"><div><h1>Assess match</h1>
      <p>Case #{match.caseNumber} · Client {match.client.policyNumber}</p></div>
      <Link className="assess-outline assess-back" to="/investigations"><img src={backArrow} alt="" />Back to matches</Link>
    </div>
    <StatusLine match={match} />
    {/* NTF-40: a case is closed on its own page; a dismissed match cannot confirm a death. */}
    {match.status !== 'DISMISSED' && <Link className="assess-close-case" to={`/investigations/${match.id}`}>Close case</Link>}
    <div className="assess-comparison">
      <ComparisonCard kind="client" match={match} />
      <ComparisonCard kind="notice" match={match} />
    </div>
    <div className="assess-below-comparison">
      {hints.length > 0 && <p className="assess-hint"><span aria-hidden="true">⚠</span>
        {hints.map((field) => `${field.field === 'SPOUSE' ? 'Spouse' : field.field}: ${field.hint}`).join(' ')}
        {', so check this before you decide.'}</p>}
      <button type="button" className="assess-text-button" aria-expanded={fullText}
        onClick={() => setFullText((current) => !current)}>{fullText ? 'Hide full notice text' : 'Show full notice text'} <span aria-hidden="true">⌄</span></button>
    </div>
    {fullText && <section className="assess-full-text assess-card" aria-label="Full notice text"><h2>Full notice text</h2><p>{match.notice.noticeText}</p></section>}
    {match.status !== 'PENDING' || (match.decidedAt && !editingPending)
      ? <SavedDecision match={match} onChange={() => setEditingPending(true)} />
      : <DecisionForm key={`${match.id}:${match.decidedAt ?? 'new'}`} match={match} getAccessToken={getAccessToken}
          onSaved={(updated) => { setEditingPending(false); onSaved(updated) }} />}
  </div>
}

export default function AssessMatchPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const { id = '' } = useParams()
  const [loaded, setLoaded] = useState<{ id: string; result: MatchResult } | null>(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    void getMatch(id, getAccessToken, controller.signal).then((result) => {
      if (!controller.signal.aborted) setLoaded({ id: `${attempt}:${id}`, result })
    })
    return () => controller.abort()
  }, [id, getAccessToken, attempt])

  const result = loaded?.id === `${attempt}:${id}` ? loaded.result : null
  if (!result) return <p className="assess-loading" role="status">Loading match…</p>
  if (result.kind === 'found') return <MatchView match={result.match} getAccessToken={getAccessToken}
    onSaved={(match) => setLoaded({ id: `${attempt}:${id}`, result: { kind: 'found', match } })} />
  if (result.kind === 'not-found') return <div className="assess-state assess-card"><h1>This match doesn't exist</h1>
    <p>It may have been removed. Return to investigations to continue.</p>
    <Link className="assess-outline" to="/investigations">Back to investigations</Link></div>
  return <div className="assess-state assess-card" role="alert"><h1>Could not load this match</h1>
    <p>Please check your connection and try again.</p>
    <button type="button" className="assess-outline" onClick={() => setAttempt((current) => current + 1)}>Try again</button></div>
}
