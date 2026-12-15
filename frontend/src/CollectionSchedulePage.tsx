import { useCallback, useEffect, useId, useState } from 'react'
import type { FormEvent } from 'react'
import { Link } from 'react-router'
import type { GetAccessToken } from './auth'
import chevronDown from './assets/icons/chevron-down.svg'
import { join, readableTime, split } from './collectionTime'
import './CollectionSchedulePage.css'

type RunStatus = 'RUNNING' | 'COMPLETED' | 'COMPLETED_WITH_ERRORS' | 'FAILED'

type Run = {
  id: number
  startedAt: string
  endedAt: string | null
  durationSeconds: number | null
  noticesCollected: number
  errors: number
  status: RunStatus
}

type Schedule = { runTime: string; nextRunAt: string | null; savedBy: string; savedAt: string }

type Collection = { schedule: Schedule | null; timezone: string; activeSources: number; recentRuns: Run[] }

type RunDetails = {
  run: Run
  sources: { sourceId: number; sourceName: string; noticesCollected: number; error: string | null }[]
  notices: { id: number; fullName: string; birthYear: number | null; deathDate: string; city: string | null; newspaper: string }[]
}

type Api = (url: string, init?: RequestInit) => Promise<Response>

const statusLabels: Record<RunStatus, string> = {
  RUNNING: 'Running',
  COMPLETED: 'Completed',
  COMPLETED_WITH_ERRORS: 'Completed with errors',
  FAILED: 'Failed',
}

const DEFAULT_TIME = '06:00'
const HOURS = Array.from({ length: 12 }, (_, index) => index + 1)
const MINUTES = Array.from({ length: 60 }, (_, index) => String(index).padStart(2, '0'))

function readCollection(value: unknown): Collection | null {
  if (typeof value !== 'object' || value === null) return null
  const { schedule, timezone, activeSources, recentRuns } = value as Record<string, unknown>
  if (typeof timezone !== 'string' || typeof activeSources !== 'number' || !Array.isArray(recentRuns)) return null
  if (schedule !== null && (typeof schedule !== 'object' || typeof (schedule as Schedule).runTime !== 'string')) return null
  return { schedule: schedule as Schedule | null, timezone, activeSources, recentRuns: recentRuns as Run[] }
}

function readTimeError(value: unknown) {
  const fieldErrors = typeof value === 'object' && value !== null ? (value as Record<string, unknown>).fieldErrors : null
  const message = typeof fieldErrors === 'object' && fieldErrors !== null ? (fieldErrors as Record<string, unknown>).runTime : null
  return typeof message === 'string' ? message : null
}

/** "Oct 28, 6:01 AM" in the collection time zone. */
function runStarted(iso: string, timeZone: string) {
  return new Date(iso).toLocaleString('en-US', { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit', timeZone })
}

/** "Tuesday, December 15 at 6:00 AM". */
function nextRun(iso: string, timeZone: string) {
  const date = new Date(iso)
  const day = date.toLocaleDateString('en-US', { weekday: 'long', month: 'long', day: 'numeric', timeZone })
  const time = date.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit', timeZone })
  return `${day} at ${time}`
}

/** "December 13, 2026" from an ISO date, without time-zone shifts. */
function longDate(isoDate: string) {
  const [year, month, day] = isoDate.split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day))
    .toLocaleDateString('en-US', { year: 'numeric', month: 'long', day: 'numeric', timeZone: 'UTC' })
}

function TimePicker({ id, value, error, onChange }: { id: string; value: string; error?: string | null; onChange: (value: string) => void }) {
  const { hour, minute, period } = split(value || DEFAULT_TIME)
  return (
    <fieldset className="collection-time" aria-describedby={error ? `${id}-error` : `${id}-hint`} aria-invalid={error ? true : undefined}>
      <legend>Collect notices every day at</legend>
      <div className="collection-time-row">
        <div className="collection-time-select">
          <span aria-hidden="true">{hour}</span>
          <img src={chevronDown} alt="" width={12} height={12} />
          <select aria-label="Hour" value={hour} onChange={(event) => onChange(join(Number(event.target.value), minute, period))}>
            {HOURS.map((value) => <option key={value} value={value}>{value}</option>)}
          </select>
        </div>
        <span className="collection-time-colon" aria-hidden="true">:</span>
        <div className="collection-time-select">
          <span aria-hidden="true">{minute}</span>
          <img src={chevronDown} alt="" width={12} height={12} />
          <select aria-label="Minute" value={minute} onChange={(event) => onChange(join(hour, event.target.value, period))}>
            {MINUTES.map((value) => <option key={value} value={value}>{value}</option>)}
          </select>
        </div>
        <div className="collection-period" role="group" aria-label="Morning or afternoon">
          {(['AM', 'PM'] as const).map((value) => (
            <button key={value} type="button" aria-pressed={period === value}
              className={period === value ? 'selected' : undefined}
              onClick={() => onChange(join(hour, minute, value))}>{value}</button>
          ))}
        </div>
      </div>
    </fieldset>
  )
}

function RunDetailsPanel({ runId, api, timezone }: { runId: number; api: Api; timezone: string }) {
  const [state, setState] = useState<{ kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; details: RunDetails }>({ kind: 'loading' })
  useEffect(() => {
    let active = true
    api(`/api/collection-schedule/runs/${runId}`)
      .then(async (response) => {
        if (!response.ok) throw new Error('Unexpected response')
        const details = await response.json() as RunDetails
        if (active) setState({ kind: 'ready', details })
      })
      .catch(() => { if (active) setState({ kind: 'error' }) })
    return () => { active = false }
  }, [runId, api])

  if (state.kind === 'loading') return <p className="collection-details-note" role="status">Loading this run…</p>
  if (state.kind === 'error') return <p className="collection-details-note" role="alert">This run could not be loaded. Please try again.</p>
  const { details } = state
  return (
    <div className="collection-details">
      <div>
        <h3>Sources</h3>
        {details.sources.length === 0 ? <p className="collection-details-note">No active source was collected in this run.</p> : (
          <ul className="collection-sources">
            {details.sources.map((source) => (
              <li key={source.sourceId}>
                <strong>{source.sourceName}</strong>
                {source.error
                  ? <span className="collection-source-error">{source.error}</span>
                  : <span>{source.noticesCollected === 1 ? '1 new notice' : `${source.noticesCollected} new notices`}</span>}
              </li>
            ))}
          </ul>
        )}
      </div>
      <div>
        <h3>Collected notices</h3>
        {details.notices.length === 0 ? <p className="collection-details-note">No new notices were collected in this run.</p> : (
          <ul className="collection-notices">
            {details.notices.map((notice) => (
              <li key={notice.id}>
                <Link to={`/notices/${notice.id}`}>{notice.fullName}</Link>
                <span>
                  Died {longDate(notice.deathDate)}{notice.city ? ` · ${notice.city}` : ''} · {notice.newspaper}
                </span>
              </li>
            ))}
          </ul>
        )}
        <p className="collection-details-note">Run ended {details.run.endedAt ? runStarted(details.run.endedAt, timezone) : '—'}.</p>
      </div>
    </div>
  )
}

function RunsCard({ collection, api, onCollectNow, collecting, collectMessage }: {
  collection: Collection; api: Api; onCollectNow: () => void; collecting: boolean; collectMessage: { text: string; error?: boolean } | null
}) {
  const { schedule, recentRuns, timezone } = collection
  const [openRun, setOpenRun] = useState<number | null>(null)
  return (
    <section className="collection-runs" aria-labelledby="collection-runs-title">
      <div className="collection-runs-head">
        <div>
          <h2 id="collection-runs-title">Collection runs</h2>
          <p>{schedule ? `One run every day at ${readableTime(schedule.runTime)}` : 'No collection time set yet'}</p>
        </div>
        <button className="collection-cancel" type="button" onClick={onCollectNow} disabled={collecting}>
          {collecting ? 'Collecting…' : 'Collect now'}
        </button>
      </div>
      {collectMessage && (
        <p className={`collection-runs-message${collectMessage.error ? ' error' : ''}`} role={collectMessage.error ? 'alert' : 'status'}>
          {collectMessage.text}
        </p>
      )}
      {recentRuns.length === 0 ? (
        <p className="collection-runs-empty">No collection runs yet. The first run starts at the saved time, or click Collect now.</p>
      ) : (
        <table className="collection-runs-table">
          <thead>
            <tr>
              <th scope="col">Run started</th>
              <th scope="col">Duration</th>
              <th scope="col">Notices found</th>
              <th scope="col">Errors</th>
              <th scope="col">Result</th>
              <th scope="col"><span className="sr-only">Details</span></th>
            </tr>
          </thead>
          {recentRuns.map((run) => {
            const open = openRun === run.id
            const toggle = () => setOpenRun(open ? null : run.id)
            return (
              <tbody key={run.id} className={open ? 'open' : undefined}>
                <tr className="collection-run-row" onClick={toggle}>
                  <td className="collection-run-start">{runStarted(run.startedAt, timezone)}</td>
                  <td>{run.durationSeconds === null ? '—' : `${run.durationSeconds} s`}</td>
                  <td>{run.noticesCollected}</td>
                  <td>
                    {run.errors > 0
                      ? <span className={`collection-errors ${run.status === 'FAILED' ? 'failed' : 'warning'}`}>{run.errors}</span>
                      : <span className="collection-no-errors">0</span>}
                  </td>
                  <td>
                    <span className={`collection-result ${run.status.toLowerCase().replaceAll('_', '-')}`}>
                      <span className="collection-result-dot" aria-hidden="true" />
                      {statusLabels[run.status] ?? run.status}
                    </span>
                  </td>
                  <td className="collection-run-toggle">
                    <button type="button" aria-expanded={open}
                      aria-label={`${open ? 'Hide' : 'Show'} details of the run started ${runStarted(run.startedAt, timezone)}`}
                      onClick={(event) => { event.stopPropagation(); toggle() }}>
                      <img src={chevronDown} alt="" width={14} height={14} />
                    </button>
                  </td>
                </tr>
                {open && (
                  <tr className="collection-run-details">
                    <td colSpan={6}><RunDetailsPanel runId={run.id} api={api} timezone={timezone} /></td>
                  </tr>
                )}
              </tbody>
            )
          })}
        </table>
      )}
    </section>
  )
}

/**
 * NTF-48: an employee sets the daily time obituary notices are collected from every active source,
 * and sees each recorded run (start, duration, notices found) and what it collected. Runs table:
 * Figma "Collection runs".
 */
export default function CollectionSchedulePage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const id = useId()
  const api = useCallback<Api>(async (url, init = {}) => {
    const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
    const headers = new Headers(init.headers)
    if (token) headers.set('Authorization', `Bearer ${token}`)
    return fetch(url, { ...init, headers, cache: 'no-store' })
  }, [getAccessToken])
  const [load, setLoad] = useState<'loading' | 'ready' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  const [collection, setCollection] = useState<Collection | null>(null)
  const [runTime, setRunTime] = useState(DEFAULT_TIME)
  const [timeError, setTimeError] = useState<string | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [confirmation, setConfirmation] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [collecting, setCollecting] = useState(false)
  const [collectMessage, setCollectMessage] = useState<{ text: string; error?: boolean } | null>(null)

  const refresh = useCallback(async () => {
    const response = await api('/api/collection-schedule')
    const loaded = response.ok ? readCollection(await response.json()) : null
    if (!loaded) throw new Error('Unexpected response')
    return loaded
  }, [api])

  useEffect(() => {
    let active = true
    refresh()
      .then((loaded) => {
        if (!active) return
        setCollection(loaded)
        setRunTime(loaded.schedule?.runTime ?? DEFAULT_TIME)
        setLoad('ready')
      })
      .catch(() => { if (active) setLoad('error') })
    return () => { active = false }
  }, [attempt, refresh])

  function changeTime(value: string) {
    setRunTime(value)
    setTimeError(null)
    setConfirmation(null)
  }

  function cancel() {
    setRunTime(collection?.schedule?.runTime ?? DEFAULT_TIME)
    setTimeError(null)
    setFormError(null)
    setConfirmation(null)
  }

  async function collectNow() {
    setCollecting(true)
    setCollectMessage(null)
    try {
      const response = await api('/api/collection-schedule/runs', { method: 'POST' })
      if (response.status === 409) {
        setCollectMessage({ text: 'A collection is already running.' })
        return
      }
      if (!response.ok) {
        setCollectMessage({ text: 'The collection could not be started. Please try again.', error: true })
        return
      }
      setCollectMessage({ text: 'Collection started. Results appear below in a few seconds.' })
      // The run happens in the background: refresh until it has ended.
      for (let check = 0; check < 20; check += 1) {
        await new Promise((resolve) => window.setTimeout(resolve, 1500))
        const loaded = await refresh().catch(() => null)
        if (!loaded) continue
        setCollection(loaded)
        const latest = loaded.recentRuns[0]
        if (latest && latest.status !== 'RUNNING') {
          setCollectMessage({ text: latest.noticesCollected === 0
            ? 'Collection finished: no new notices. Notices already collected are not added again.'
            : `Collection finished: ${latest.noticesCollected === 1 ? '1 new notice' : `${latest.noticesCollected} new notices`}. Click the run to see them.` })
          return
        }
      }
    } catch {
      setCollectMessage({ text: 'The collection could not be started. Please check your connection and try again.', error: true })
    } finally {
      setCollecting(false)
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setFormError(null)
    setConfirmation(null)
    if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(runTime)) {
      setTimeError('Choose a collection time.')
      return
    }
    setTimeError(null)
    setSaving(true)
    try {
      const response = await api('/api/collection-schedule', {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ runTime }),
      })
      if (response.ok) {
        const saved = readCollection(await response.json())
        if (saved?.schedule) {
          setCollection(saved)
          setRunTime(saved.schedule.runTime)
          const next = saved.schedule.nextRunAt ? ` Next run: ${nextRun(saved.schedule.nextRunAt, saved.timezone)}.` : ''
          setConfirmation(`Schedule saved. Notices will be collected every day at ${readableTime(saved.schedule.runTime)}.${next}`)
          return
        }
      }
      if (response.status === 400) {
        const message = readTimeError(await response.json().catch(() => null))
        if (message) {
          setTimeError(message)
          return
        }
      }
      setFormError(response.status === 403
        ? 'Only employees and managers can change the collection schedule.'
        : 'The schedule could not be saved. Please try again.')
    } catch {
      setFormError('The schedule could not be saved. Please check your connection and try again.')
    } finally {
      setSaving(false)
    }
  }

  const timeId = `${id}-time`
  const schedule = collection?.schedule ?? null
  const unsaved = schedule ? schedule.runTime !== runTime : true

  return (
    <div className="collection-page">
      <div className="collection-head">
        <h1>Collection schedule</h1>
        <p>Obituary notices are collected automatically from every active source, once a day.</p>
      </div>

      {load === 'loading' && <p role="status">Loading the collection schedule…</p>}
      {load === 'error' && (
        <div className="collection-card" role="alert">
          <h2>Could not load the collection schedule</h2>
          <p className="collection-hint">Please check your connection and try again.</p>
          <div className="collection-actions">
            <button className="collection-save" type="button" onClick={() => { setLoad('loading'); setAttempt((value) => value + 1) }}>
              Try again
            </button>
          </div>
        </div>
      )}
      {load === 'ready' && collection && (
        <>
          <form className="collection-card" onSubmit={submit} noValidate aria-labelledby={`${id}-title`}>
            <h2 id={`${id}-title`}>Collection time</h2>
            <TimePicker id={timeId} value={runTime} error={timeError} onChange={changeTime} />
            {timeError && <p className="collection-field-error" id={`${timeId}-error`}>{timeError}</p>}
            <p className="collection-summary">
              Every day at <strong>{readableTime(runTime)}</strong>{unsaved && schedule ? ' (not saved yet)' : ''}
            </p>
            <p className="collection-hint" id={`${timeId}-hint`}>
              Eastern time (Montréal). {collection.activeSources === 1
                ? '1 active source is collected.' : `${collection.activeSources} active sources are collected.`}
            </p>
            {collection.activeSources === 0 && (
              <p className="collection-warning">No source is active yet, so runs will not find any notices.</p>
            )}
            {schedule?.nextRunAt && !confirmation && (
              <p className="collection-hint">Next run: {nextRun(schedule.nextRunAt, collection.timezone)}.</p>
            )}

            {formError && <p className="collection-form-error" role="alert">{formError}</p>}
            {confirmation && <p className="collection-saved" role="status">{confirmation}</p>}
            <div className="collection-actions">
              <button className="collection-save" type="submit" disabled={saving}>
                {saving ? 'Saving…' : 'Save schedule'}
              </button>
              <button className="collection-cancel" type="button" onClick={cancel} disabled={saving}>Cancel</button>
            </div>
          </form>
          <RunsCard collection={collection} api={api} onCollectNow={() => { void collectNow() }}
            collecting={collecting} collectMessage={collectMessage} />
        </>
      )}
    </div>
  )
}
