import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import type { GetAccessToken } from './auth'
import './SearchReportPage.css'

export type SearchReport = {
  startDate: string; endDate: string; timezone: string; hasSearches: boolean
  searches: { searchId: number; executedAt: string; totalFound: number; listedNotices: number }[]
  sourcesSearched: { searchId: number; name: string; searchedAt: string }[]
  noticesFound: { searchId: number; noticeId: number; fullName: string; newspaper: string; publishedOn: string }[]
  reviewsAvailable: boolean
  matchesReviewed: { reviewReference: string; searchId: number; matchReference: string
    syntheticClientReference: string; reviewedAt: string; outcome: string }[]
}

function validDate(value: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value) || value < '0001-01-01') return false
  const date = new Date(`${value}T00:00:00Z`)
  return !Number.isNaN(date.valueOf()) && date.toISOString().slice(0, 10) === value
}

function validReport(value: unknown): value is SearchReport {
  if (!value || typeof value !== 'object') return false
  const r = value as SearchReport
  return typeof r.startDate === 'string' && typeof r.endDate === 'string' && typeof r.timezone === 'string' &&
    typeof r.hasSearches === 'boolean' && typeof r.reviewsAvailable === 'boolean' &&
    Array.isArray(r.searches) && Array.isArray(r.sourcesSearched) && Array.isArray(r.noticesFound) &&
    Array.isArray(r.matchesReviewed)
}

export default function SearchReportPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const [startDate, setStart] = useState('')
  const [endDate, setEnd] = useState('')
  const [validation, setValidation] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [report, setReport] = useState<SearchReport | null>(null)
  const pending = useRef<AbortController | null>(null)
  useEffect(() => () => pending.current?.abort(), [])

  function change(field: 'start' | 'end', value: string) {
    pending.current?.abort()
    pending.current = null
    setLoading(false)
    setValidation('')
    setError('')
    if (field === 'start') setStart(value)
    else setEnd(value)
  }

  async function generate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending.current) return
    if (!validDate(startDate) || !validDate(endDate) || startDate > endDate) {
      setValidation('Enter valid start and end dates. The start date must be on or before the end date.')
      return
    }
    const controller = new AbortController()
    pending.current = controller
    setLoading(true)
    setError('')
    setReport(null)
    const timeout = window.setTimeout(() => controller.abort(), 15000)
    try {
      const token = getAccessToken ? await getAccessToken() : undefined
      if (controller.signal.aborted) throw new Error('Request cancelled')
      const response = await fetch(`/api/reports/search?${new URLSearchParams({ startDate, endDate })}`, {
        signal: controller.signal, cache: 'no-store',
        headers: { Accept: 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      })
      if (response.status === 422) throw new Error('Choose a shorter date range: this report contains too many searches.')
      if (response.status === 401 || response.status === 403) throw new Error('Staff sign in is required to generate a report.')
      if (!response.ok) throw new Error('Failed to generate report. Please try again.')
      const data: unknown = await response.json()
      if (!validReport(data) || data.startDate !== startDate || data.endDate !== endDate) {
        throw new Error('Failed to generate report. Please try again.')
      }
      if (pending.current === controller && !controller.signal.aborted) setReport(data)
    } catch (failure) {
      if (pending.current === controller) setError(controller.signal.aborted
        ? 'The report request timed out. Please try again.'
        : failure instanceof Error ? failure.message : 'Failed to generate report. Please try again.')
    } finally {
      window.clearTimeout(timeout)
      if (pending.current === controller) {
        pending.current = null
        setLoading(false)
      }
    }
  }

  const timestamp = (value: string) => new Intl.DateTimeFormat('en-CA', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: report!.timezone,
  }).format(new Date(value))

  return <div className="page-stack search-report-page">
    <header><h1>Search report</h1><p>Generate a report of your recorded obituary searches.</p></header>
    <form className="content-card report-filters" onSubmit={generate} noValidate aria-label="Report date range">
      {(['start', 'end'] as const).map(field => <div key={field}>
        <label htmlFor={`report-${field}`}>{field === 'start' ? 'Start date' : 'End date'}</label>
        <input id={`report-${field}`} type="date" required min="0001-01-01" max="9999-12-31"
          value={field === 'start' ? startDate : endDate}
          aria-invalid={validation ? true : undefined} aria-describedby={validation ? 'report-validation' : undefined}
          onChange={e => change(field, e.target.value)} />
      </div>)}
      <button className="primary-button" type="submit" disabled={loading}>Generate report</button>
      {validation && <p id="report-validation" role="alert">{validation}</p>}
    </form>
    {loading && <p role="status">Loading report…</p>}
    {error && <p role="alert">{error}</p>}
    {report && <article className="report-results" aria-label="Generated search report">
      <header className="content-card">
        <h2>Obituary search report</h2>
        <p><strong>Selected date range: {report.startDate} to {report.endDate}</strong> ({report.timezone})</p>
        <p>{report.searches.length} recorded searches · {report.noticesFound.length} returned notice occurrences</p>
        <p>Sources and notices are listed per search. Repeated notices may appear in more than one search.
          Notice lists contain the rows returned by the search, which may be fewer than its total found.</p>
        {!report.hasSearches && <p role="status">No obituary searches were run during the selected date range.</p>}
      </header>
      <section className="content-card" aria-labelledby="report-sources">
        <h2 id="report-sources">Sources searched</h2>
        {report.sourcesSearched.length ? <ul>{report.sourcesSearched.map(s => <li key={s.searchId}>
          <strong>{s.name}</strong> · Search #{s.searchId} · {timestamp(s.searchedAt)}
          <span className="report-detail">{report.searches.find(search => search.searchId === s.searchId)?.totalFound} notices found</span>
        </li>)}</ul> : <p>No sources searched.</p>}
      </section>
      <section className="content-card" aria-labelledby="report-notices">
        <h2 id="report-notices">Notices found</h2>
        {report.noticesFound.length ? <ul>{report.noticesFound.map(n => <li key={`${n.searchId}:${n.noticeId}`}>
          <strong>{n.fullName}</strong> · Notice #{n.noticeId} · Search #{n.searchId}
          <span className="report-detail">{n.newspaper} · Published {n.publishedOn}</span>
        </li>)}</ul> : <p>No notices found.</p>}
      </section>
      <section className="content-card" aria-labelledby="report-matches">
        <h2 id="report-matches">Matches reviewed</h2>
        <p>A reviewed potential match does not necessarily represent a confirmed death.</p>
        {!report.reviewsAvailable ? <p role="status">Match review records are not available in this version. This section is incomplete.</p>
          : report.matchesReviewed.length ? <ul>{report.matchesReviewed.map(r => <li key={r.reviewReference}>
            <strong>{r.matchReference}</strong> · {r.syntheticClientReference} · Search #{r.searchId}
            <span className="report-detail">{timestamp(r.reviewedAt)} · {r.outcome}</span>
          </li>)}</ul> : <p>No matches reviewed.</p>}
      </section>
    </article>}
  </div>
}
