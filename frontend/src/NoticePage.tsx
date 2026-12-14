import { useEffect, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { ArrowIcon, PortraitPlaceholder } from './NoticeSearchPage'
import { getNotice, lifeYears, longDate } from './noticeApi'
import type { NoticeDetails, NoticeResult } from './noticeApi'
import './NoticeSearchPage.css'

function Fact({ label, value }: { label: string; value: string }) {
  return <div className="notice-fact"><dt>{label}</dt><dd>{value}</dd></div>
}

function NoticeView({ notice, searchedName, searchMode }: { notice: NoticeDetails; searchedName: string | null; searchMode: unknown }) {
  const firstName = notice.fullName.split(/\s+/)[0]
  const mode = searchMode === 'notices' || searchMode === 'clients' ? searchMode : null
  const searchLink = searchedName ? `/search?name=${encodeURIComponent(searchedName)}${mode ? `&mode=${mode}` : ''}` : mode ? `/search?mode=${mode}` : '/search'
  return (
    <article className="notice-page">
      <section className="notice-hero" aria-labelledby="notice-name">
        <div className="notice-hero-inner">
          <nav className="notice-breadcrumb" aria-label="Breadcrumb">
            <Link to="/">Home</Link><span aria-hidden="true">/</span>
            <Link to={searchLink}>Search results</Link><span aria-hidden="true">/</span>
            <span aria-current="page">{notice.fullName}</span>
          </nav>
          <div className="notice-hero-body">
            <PortraitPlaceholder className="notice-hero-portrait" />
            <div className="notice-hero-text">
              <p className="notice-pill">{notice.sourceUrl?.startsWith('https://example.com/notify-dev/notices/') ? 'Fictional development obituary fixture' : 'Public notice'}  ·  Published {longDate(notice.publishedOn)}</p>
              <h1 id="notice-name">{notice.fullName}</h1>
              <p className="notice-hero-years">{lifeYears(notice)}</p>
              {notice.city && <p className="notice-hero-place">{notice.city}</p>}
              {notice.sourceUrl && (
                <a className="notice-primary-button" href={notice.sourceUrl} target="_blank" rel="noopener noreferrer">
                  Read the full notice<span className="visually-hidden"> (opens {notice.newspaper} in a new tab)</span>
                </a>
              )}
            </div>
          </div>
        </div>
      </section>

      <div className="notice-content">
        <section className="notice-card-large">
          <div className="notice-text">
            <h2>Read {firstName}’s notice</h2>
            <blockquote>
              <span className="notice-quote-mark" aria-hidden="true">“</span>
              <p>{notice.noticeText}</p>
            </blockquote>
          </div>
          <div className="notice-details">
            <h2>Notice details</h2>
            <dl className="notice-facts">
              {notice.birthYear && <Fact label="Born" value={String(notice.birthYear)} />}
              <Fact label="Died" value={longDate(notice.deathDate)} />
              {notice.city && <Fact label="City" value={notice.city} />}
              <Fact label="Published in" value={`${notice.newspaper}, ${longDate(notice.publishedOn)}`} />
            </dl>
          </div>
        </section>
        <Link className="notice-back notice-back-bottom" to={searchLink}><ArrowIcon direction="left" />Back to search results</Link>
      </div>
    </article>
  )
}

type Loaded = { id: string; result: NoticeResult }

/** NTF-44: the full notice a search result links to (Figma "Client / Obituary notice", 321:3519). */
export default function NoticePage() {
  const { id = '' } = useParams()
  const location = useLocation()
  const searchMode = (location.state as { searchMode?: unknown } | null)?.searchMode
  const searchedName = (location.state as { searchedName?: unknown } | null)?.searchedName
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    void getNotice(id, controller.signal).then((result) => {
      if (!controller.signal.aborted) setLoaded({ id: `${attempt}:${id}`, result })
    })
    return () => controller.abort()
  }, [id, attempt])

  const result = loaded?.id === `${attempt}:${id}` ? loaded.result : null
  if (!result) return <p className="notice-results-status" role="status">Loading notice…</p>
  if (result.kind === 'found') {
    return <NoticeView searchMode={searchMode} notice={result.notice} searchedName={typeof searchedName === 'string' ? searchedName : null} />
  }
  return (
    <div className="notice-search">
      <Link to="/search" className="notice-back"><ArrowIcon direction="left" />Search notices</Link>
      {result.kind === 'not-found' ? (
        <div className="notice-empty">
          <h1>Notice not found</h1>
          <p>This notice may have been removed. Search again by name.</p>
          <Link className="notice-secondary-button" to="/search">Search notices</Link>
        </div>
      ) : (
        <div className="notice-banner" role="alert">
          <div>
            <p className="notice-banner-title">We couldn’t reach the notice service</p>
            <p>Check your connection and try again in a moment.</p>
          </div>
          <button className="notice-secondary-button" type="button" onClick={() => setAttempt((value) => value + 1)}>
            Try again
          </button>
        </div>
      )}
    </div>
  )
}
