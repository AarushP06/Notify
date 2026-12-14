import { useEffect, useId, useState } from 'react'
import type { FormEvent } from 'react'
import type { GetAccessToken } from './auth'
import { Link, NavLink, useSearchParams } from 'react-router'
import { isSearchTooShort, lifeYears, searchNotices, TOO_SHORT_MESSAGE } from './noticeApi'
import type { NoticeSearchResult, NoticeSummary } from './noticeApi'
import './NoticeSearchPage.css'

export function ArrowIcon({ direction }: { direction: 'left' | 'right' }) {
  return (
    <svg width="13" height="13" viewBox="0 0 13 13" fill="none" aria-hidden="true" focusable="false">
      <path d={direction === 'left' ? 'M10.5 6.5h-8m3.5-3.5-3.5 3.5 3.5 3.5' : 'M2.5 6.5h8m-3.5-3.5 3.5 3.5-3.5 3.5'}
        stroke="currentColor" strokeWidth="1.3" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function PortraitPlaceholder({ className }: { className: string }) {
  return <span className={className} aria-hidden="true"><span className="portrait-head" /><span className="portrait-body" /></span>
}

function SearchForm({ initial, autoFocus, error, onSearch }: {
  initial: string
  autoFocus: boolean
  error: string | null
  onSearch: (name: string) => void
}) {
  const inputId = useId()
  const [draft, setDraft] = useState(initial)
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    onSearch(draft.trim())
  }
  return (
    <form className="notice-search-form" role="search" onSubmit={submit}>
      <label className="visually-hidden" htmlFor={inputId}>Name of the person</label>
      <div className={`notice-search-input${error ? ' has-error' : ''}`}>
        <input
          id={inputId}
          type="search"
          name="name"
          placeholder="Search by first or last name…"
          autoComplete="off"
          maxLength={100}
          autoFocus={autoFocus}
          value={draft}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${inputId}-error` : undefined}
          onChange={(event) => setDraft(event.target.value)}
        />
        <button type="submit" aria-label="Search">
          <svg width="18" height="18" viewBox="0 0 18 18" fill="none" aria-hidden="true" focusable="false">
            <circle cx="8" cy="8" r="5.5" stroke="currentColor" strokeWidth="1.8" />
            <path d="m12.2 12.2 3.3 3.3" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
          </svg>
        </button>
      </div>
      {error && <p className="notice-search-error" id={`${inputId}-error`} role="alert">{error}</p>}
    </form>
  )
}

function ResultCard({ notice, searchedName }: { notice: NoticeSummary; searchedName: string }) {
  const meta = [lifeYears(notice), notice.city].filter(Boolean).join('  ·  ')
  return (
    <li className="notice-card">
      <div className="notice-card-text">
        <h2><Link to={`/notices/${notice.id}`} state={{ searchedName }}>{notice.fullName}</Link></h2>
        <p className="notice-card-meta">{meta}</p>
        <p className="notice-card-excerpt">{notice.excerpt}</p>
        <p className="notice-card-source">Published in <span className="notice-source-badge">{notice.newspaper}</span></p>
        <Link className="notice-card-link" to={`/notices/${notice.id}`} state={{ searchedName }}
          aria-label={`View notice for ${notice.fullName}`}>
          View notice <ArrowIcon direction="right" />
        </Link>
      </div>
      <PortraitPlaceholder className="notice-card-portrait" />
    </li>
  )
}

type Loaded = { key: string; result: NoticeSearchResult }

/**
 * NTF-44 "Search public obituary notices": the Figma "Client / Search results" frame (448:16532) and
 * its states "No results" (450:817), "Search too short" (450:1067) and "Search unavailable" (450:1317).
 * The filter sidebar, sort and pagination are not part of the NTF-44 MVP.
 */
export default function NoticeSearchPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const [params, setParams] = useSearchParams()
  const name = (params.get('name') ?? '').trim()
  const [attempt, setAttempt] = useState(0)
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const [focusSearch, setFocusSearch] = useState(false)

  const tooShort = name !== '' && isSearchTooShort(name)
  const key = `${attempt}:${name}`

  useEffect(() => {
    if (name === '' || isSearchTooShort(name)) return
    const controller = new AbortController()
    void searchNotices(name, controller.signal, getAccessToken).then((result) => {
      if (!controller.signal.aborted) setLoaded({ key, result })
    })
    return () => controller.abort()
  }, [name, key, getAccessToken])

  const result = !name || tooShort || loaded?.key !== key ? null : loaded.result
  const loading = name !== '' && !tooShort && result === null
  const formError = tooShort ? TOO_SHORT_MESSAGE : result?.kind === 'invalid' ? result.message : null

  function search(next: string) {
    setFocusSearch(false)
    setParams(next ? { name: next } : {})
  }

  function clearSearch() {
    setFocusSearch(true)
    setParams({})
  }

  return (
    <div className="notice-search">
      <NavLink to="/" className="notice-back"><ArrowIcon direction="left" />Home</NavLink>

      <header className="notice-search-header">
        <h1>Search public obituary notices</h1>
        <SearchForm key={name} initial={name} autoFocus={focusSearch} error={formError} onSearch={search} />
      </header>

      <section className="notice-results" aria-label="Search results" aria-busy={loading}>
        {loading && <p className="notice-results-status" role="status">Searching notices…</p>}

        {result?.kind === 'unavailable' && (
          <div className="notice-banner" role="alert">
            <div>
              <p className="notice-banner-title">We couldn’t reach the notice service</p>
              <p>Your search was not lost. Check your connection and try again in a moment.</p>
            </div>
            <button className="notice-secondary-button" type="button" onClick={() => setAttempt((value) => value + 1)}>
              Try again
            </button>
          </div>
        )}

        {result?.kind === 'results' && (
          <>
            <p className="notice-results-count" role="status">
              {result.total} {result.total === 1 ? 'notice' : 'notices'} found for “{name}”
              {result.total > result.notices.length && <span> (showing the {result.notices.length} most recent)</span>}
            </p>
            {result.notices.length > 0 ? (
              <ul className="notice-list">
                {result.notices.map((notice) => <ResultCard key={notice.id} notice={notice} searchedName={name} />)}
              </ul>
            ) : (
              <div className="notice-empty">
                <h2>No notices found for “{name}”</h2>
                <p>Check the spelling or try only the last name.</p>
                <button className="notice-secondary-button" type="button" onClick={clearSearch}>Clear search</button>
              </div>
            )}
          </>
        )}
      </section>
    </div>
  )
}
