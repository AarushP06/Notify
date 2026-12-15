import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import type { GetAccessToken } from './auth'
import { isSearchTooShort, searchClientMatches, TOO_SHORT_MESSAGE } from './noticeApi'
import type { ClientMatch, ClientMatchResult } from './noticeApi'
import SearchForm from './NoticeSearchForm'

const attributes = { NAME: 'Name', BIRTH_YEAR: 'Birth year', CITY: 'City' }
const statuses = {
  POTENTIAL_MATCH: 'Potential match — investigation required',
  AMBIGUOUS: 'Ambiguous — name only; investigation required',
  CONFLICTING_INFORMATION: 'Conflicting information — excluded from potential matches',
}

function MatchCard({ match, searchedName }: { match: ClientMatch; searchedName: string }) {
  return <li className="notice-card client-match-card">
    <div className="notice-card-text">
      <h2>{match.client.fullName.trim()}</h2>
      <p className="notice-card-meta">Sample client {match.client.id} · Birth year: {match.client.birthYear ?? 'Unknown'} · City: {match.client.city?.trim() || 'Unknown'}</p>
      <p className="client-match-status">{statuses[match.status]}</p>
      <p>Obituary: <strong>{match.notice.fullName}</strong></p>
      <p className="notice-card-meta">Birth year: {match.notice.birthYear ?? 'Unknown'} · City: {match.notice.city || 'Unknown'} · Death date reported in notice: {match.notice.deathDate}</p>
      <p className="notice-card-source">{match.notice.newspaper}</p>
      <p>{match.noticeSource === 'DEVELOPMENT_FIXTURE' ? 'Fictional development obituary fixture' : 'Stored obituary notice; collection integration not verified'}</p>
      <p>Matching information: {match.matchingAttributes.map(attribute => attributes[attribute]).join(', ')}</p>
      {match.conflictingAttributes.length > 0 && <p>Conflicting information: {match.conflictingAttributes.map(attribute => attributes[attribute]).join(', ')}</p>}
      <Link className="notice-card-link" to={`/notices/${match.notice.id}`} state={{ searchedName, searchMode: 'clients' }}
        aria-label={`View notice for sample client ${match.client.id}`}>View notice</Link>
    </div>
  </li>
}

/** Staff mode of the existing /search page. Matching always runs in the backend. */
export default function ClientMatchSearch({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const [params, setParams] = useSearchParams()
  const name = (params.get('name') ?? '').trim()
  const [submitted, setSubmitted] = useState(false)
  const [attempt, setAttempt] = useState(0)
  const [loaded, setLoaded] = useState<{ key: string; result: ClientMatchResult } | null>(null)
  const key = `${attempt}:${name}`
  const invalid = (submitted || params.has('name')) && (isSearchTooShort(name) || name.length > 100)

  useEffect(() => {
    if (!name || isSearchTooShort(name) || name.length > 100) return
    const controller = new AbortController()
    void searchClientMatches(name, controller.signal, getAccessToken).then(result => {
      if (!controller.signal.aborted) setLoaded({ key, result })
    })
    return () => controller.abort()
  }, [name, key, getAccessToken])

  const result = !name || invalid || loaded?.key !== key ? null : loaded.result
  const loading = Boolean(name) && !invalid && result === null
  const error = invalid ? name.length > 100 ? 'Search for at most 100 characters.' : TOO_SHORT_MESSAGE
    : result?.kind === 'invalid' ? result.message : null

  return <>
    <header className="notice-search-header">
      <h1>Search client records</h1>
      <p className="client-match-privacy">Sample client records only. All clients are synthetic. Potential matches are unconfirmed and do not establish that a client is deceased.</p>
      <SearchForm key={name} initial={name} autoFocus={false} error={error} busy={loading} onSearch={next => {
        setSubmitted(true)
        setLoaded(null)
        if (next === name) setAttempt(value => value + 1)
        setParams({ mode: 'clients', name: next })
      }} />
    </header>
    <section className="notice-results" aria-label="Client matching results" aria-busy={loading}>
      {!name && !invalid && <p>Enter at least two letters of an obituary name to compare notices with sample client records.</p>}
      {loading && <p role="status">Searching potential matches…</p>}
      {result?.kind === 'unavailable' && <div className="notice-banner" role="alert">
        <div><p>We couldn’t reach the matching service.</p><p>Your search was not lost. Try again.</p></div>
        <button className="notice-secondary-button" onClick={() => setAttempt(value => value + 1)}>Try again</button>
      </div>}
      {result?.kind === 'denied' && <p role="alert">Sign in as an employee or manager to search sample client records.</p>}
      {result?.kind === 'results' && <>
        <p className="notice-results-count" role="status">{result.total + result.conflicts.length === 0
          ? 'No potential matches were found for your search criteria.'
          : `${result.total + result.conflicts.length} ${result.total + result.conflicts.length === 1 ? 'record' : 'records'}: ${result.total} potential ${result.total === 1 ? 'match' : 'matches'} (including ambiguous records) and ${result.conflicts.length} conflicting ${result.conflicts.length === 1 ? 'record' : 'records'}. Investigation required.`}</p>
        <p>Compared all {result.noticesSearched} notices matching your search criteria.</p>
        {result.matches.length > 0 && <ul className="notice-list">{result.matches.map(match =>
          <MatchCard key={`${match.client.id}:${match.notice.id}`} match={match} searchedName={name} />)}</ul>}
        {result.conflicts.length > 0 && <>
          <h2>Records with conflicting information</h2>
          <ul className="notice-list">{result.conflicts.map(match =>
            <MatchCard key={`${match.client.id}:${match.notice.id}`} match={match} searchedName={name} />)}</ul>
        </>}
      </>}
    </section>
  </>
}
