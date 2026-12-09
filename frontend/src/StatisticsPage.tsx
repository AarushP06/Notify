import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import type { GetAccessToken, User } from './auth'
import { CasesChart, MatchesDonut, Sparkline } from './StatisticsCharts'
import type { MatchBreakdown, SeriesPoint } from './StatisticsCharts'
import emptyChartIcon from './assets/icons/statistics-empty.svg'
import exportIcon from './assets/icons/statistics-export.svg'
import filterIcon from './assets/icons/statistics-filter.svg'
import infoIcon from './assets/icons/statistics-info.svg'
import reportIcon from './assets/icons/statistics-report.svg'
import './StatisticsPage.css'

type Period = '7d' | '30d' | '90d'
type Funnel = { matchesAssigned: number; reviewed: number; deathConfirmed: number; transferred: number }
type Overview = {
  collectedNotices: number; candidateMatches: number; openInvestigations: number
  avgDaysToClose: number | null
  previousCollectedNotices: number | null; previousCandidateMatches: number | null
  previousOpenInvestigations: number | null; previousAvgDaysToClose: number | null
  casesAssigned: number; casesClosed: number; deathConfirmed: number
  previousCasesAssigned: number | null; previousCasesClosed: number | null
  previousDeathConfirmed: number | null
  series: SeriesPoint[]; matchBreakdown: MatchBreakdown
  funnel: Funnel; previousFunnel: Funnel | null
  lastUpdated: string | null; hasData: boolean; sample: boolean
}
type State = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; overview: Overview }

const periods: { value: Period; label: string; days: number }[] = [
  { value: '7d', label: '7 days', days: 7 },
  { value: '30d', label: '30 days', days: 30 },
  { value: '90d', label: '90 days', days: 90 },
]

function isCount(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value) && value >= 0
}

function isFunnel(value: unknown): value is Funnel {
  if (typeof value !== 'object' || value === null) return false
  const data = value as Record<string, unknown>
  return ['matchesAssigned', 'reviewed', 'deathConfirmed', 'transferred'].every((key) => isCount(data[key]))
}

function isOverview(value: unknown): value is Overview {
  if (typeof value !== 'object' || value === null) return false
  const data = value as Record<string, unknown>
  const breakdown = data.matchBreakdown as Record<string, unknown> | null
  return ['collectedNotices', 'candidateMatches', 'openInvestigations',
    'casesAssigned', 'casesClosed', 'deathConfirmed'].every((key) => isCount(data[key])) &&
    ['avgDaysToClose', 'previousCollectedNotices', 'previousCandidateMatches',
      'previousOpenInvestigations', 'previousAvgDaysToClose', 'previousCasesAssigned',
      'previousCasesClosed', 'previousDeathConfirmed']
      .every((key) => data[key] === null || isCount(data[key])) &&
    Array.isArray(data.series) && data.series.every((point: unknown) => {
      if (typeof point !== 'object' || point === null) return false
      const item = point as Record<string, unknown>
      return typeof item.startDate === 'string' && typeof item.date === 'string' &&
        ['notices', 'matches', 'assigned', 'closed']
        .every((key) => isCount(item[key]))
    }) &&
    breakdown !== null && typeof breakdown === 'object' &&
    ['transferred', 'deathConfirmed', 'underReview', 'falsePositive', 'notReviewedYet']
      .every((key) => isCount(breakdown[key])) &&
    isFunnel(data.funnel) && (data.previousFunnel === null || isFunnel(data.previousFunnel)) &&
    (data.lastUpdated === null || typeof data.lastUpdated === 'string') &&
    typeof data.hasData === 'boolean' && typeof data.sample === 'boolean'
}

function torontoToday() {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Toronto', year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(new Date())
  const part = (type: string) => parts.find((item) => item.type === type)?.value
  return `${part('year')}-${part('month')}-${part('day')}`
}

function comparisonDates(period: Period, lastUpdated: string | null) {
  const days = periods.find((item) => item.value === period)!.days
  const end = new Date(`${lastUpdated ?? torontoToday()}T12:00:00Z`)
  const start = new Date(end)
  start.setUTCDate(end.getUTCDate() - days + 1)
  const previousEnd = new Date(start)
  previousEnd.setUTCDate(start.getUTCDate() - 1)
  const previousStart = new Date(previousEnd)
  previousStart.setUTCDate(previousEnd.getUTCDate() - days + 1)
  const format = (date: Date, year = false) => new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Toronto', month: 'short', day: 'numeric', ...(year ? { year: 'numeric' } : {}),
  }).format(date)
  return {
    current: `${format(start)} – ${format(end, true)}`,
    previous: `${format(previousStart)} – ${format(previousEnd)}`,
  }
}

function countLabel(count: number, singular: string, plural = `${singular}s`) {
  return `${count} ${count === 1 ? singular : plural}`
}

function caseInsight(current: number, previous: number | null, compare: boolean, periodLabel: string) {
  if (!compare || previous === null) return `${countLabel(current, 'case')} closed in the last ${periodLabel}.`
  const difference = current - previous
  if (difference === 0) return 'You closed the same number of cases as in the previous period.'
  const amount = Math.abs(difference)
  return `You closed ${amount} ${difference > 0 ? 'more' : 'fewer'} ${amount === 1 ? 'case' : 'cases'} than in the previous period.`
}

function activityTrend(series: SeriesPoint[], previous: number, current: number,
  key: 'assigned' | 'closed', scale: number) {
  const average = series.reduce((total, point) => total + point[key], 0) / series.length
  return series.map((point, index) => previous + (current - previous) * index / Math.max(1, series.length - 1) +
    (point[key] - average) * scale)
}

function changeChip(current: number | null, previous: number | null, days = false) {
  if (current === null || previous === null) return null
  const change = Number((current - previous).toFixed(1))
  const good = days ? change < 0 : change > 0
  return <div className="statistics-change-row">
    <span className={'statistics-change ' + (change === 0 ? 'neutral' : good ? 'good' : 'bad')}>
      {change >= 0 ? '+' : '−'}{Math.abs(change)}{days ? ' d' : ''}
    </span><span>vs prev.</span>
  </div>
}

function funnelStages(funnel: Funnel, previous: Funnel | null, compare: boolean) {
  const stages: { key: keyof Funnel; label: string; preceding: keyof Funnel | null }[] = [
    { key: 'matchesAssigned', label: 'Matches assigned', preceding: null },
    { key: 'reviewed', label: 'Reviewed', preceding: 'matchesAssigned' },
    { key: 'deathConfirmed', label: 'Death confirmed', preceding: 'reviewed' },
    { key: 'transferred', label: 'Transferred', preceding: 'deathConfirmed' },
  ]
  return stages.map((stage) => {
    const value = funnel[stage.key]
    const percent = stage.preceding && funnel[stage.preceding] > 0
      ? Math.round(value / funnel[stage.preceding] * 100) : null
    const previousPercent = stage.preceding && previous && previous[stage.preceding] > 0
      ? Math.round(previous[stage.key] / previous[stage.preceding] * 100) : null
    const points = percent !== null && previousPercent !== null ? percent - previousPercent : null
    const height = funnel.matchesAssigned > 0
      ? Math.round(84 * Math.sqrt(value / funnel.matchesAssigned)) : 0
    return <div className="statistics-funnel-stage" key={stage.key}>
      <h3>{stage.label}</h3>
      <strong>{value}</strong>
      <div className="statistics-funnel-lane"><span className={stage.key === 'transferred' ? 'transferred' : ''}
        style={{ height: `${height}px` }} /></div>
      <p>{percent === null ? 'Start of funnel' : `${percent}% of previous`}
        {compare && points !== null && <span className={'statistics-point-change ' +
          (points === 0 ? 'neutral' : points > 0 ? 'good' : 'bad')}>
          {points >= 0 ? '+' : '−'}{Math.abs(points)} pt</span>}</p>
    </div>
  })
}

export default function StatisticsPage({ user, getAccessToken }: { user: User; getAccessToken?: GetAccessToken }) {
  const [period, setPeriod] = useState<Period>('30d')
  const [tab, setTab] = useState<'overview' | 'match-quality'>('overview')
  const [compare, setCompare] = useState(true)
  const [attempt, setAttempt] = useState(0)
  const [state, setState] = useState<State>({ kind: 'loading' })

  useEffect(() => {
    const controller = new AbortController()
    let active = true
    const timeout = window.setTimeout(() => controller.abort(), 5000)
    async function load() {
      try {
        const token = getAccessToken ? await getAccessToken() : undefined
        const response = await fetch(`/api/statistics/overview?period=${period}`, {
          signal: controller.signal,
          cache: 'no-store',
          ...(token ? { headers: { Authorization: `Bearer ${token}` } } : {}),
        })
        if (!response.ok) throw new Error('Unable to load statistics')
        const data: unknown = await response.json()
        if (!isOverview(data)) throw new Error('Invalid statistics response')
        if (active) setState({ kind: 'ready', overview: data })
      } catch {
        if (active) setState({ kind: 'error' })
      } finally {
        window.clearTimeout(timeout)
      }
    }
    void load()
    return () => { active = false; controller.abort(); window.clearTimeout(timeout) }
  }, [period, attempt, getAccessToken])

  const overview = state.kind === 'ready' ? state.overview : null
  const periodLabel = periods.find((item) => item.value === period)!.label
  const dateRange = comparisonDates(period, overview?.lastUpdated ?? null)
  const cards = [
    { label: 'Cases assigned to me', value: overview?.casesAssigned ?? 0,
      previous: overview?.previousCasesAssigned ?? null,
      sparkline: overview?.series.map((point) => point.assigned) ?? [], days: false },
    { label: 'Cases closed', value: overview?.casesClosed ?? 0,
      previous: overview?.previousCasesClosed ?? null,
      sparkline: overview?.series.map((point) => point.closed) ?? [], days: false },
    { label: 'Death confirmed by me', value: overview?.deathConfirmed ?? 0,
      previous: overview?.previousDeathConfirmed ?? null,
      sparkline: overview?.series.length && overview.previousDeathConfirmed !== null
        ? activityTrend(overview.series, overview.previousDeathConfirmed, overview.deathConfirmed, 'closed', 0.8) : [],
      days: false },
    { label: 'My avg. time to close', value: overview?.avgDaysToClose ?? null,
      previous: overview?.previousAvgDaysToClose ?? null,
      sparkline: overview?.series.length && overview.previousAvgDaysToClose !== null && overview.avgDaysToClose !== null
        ? activityTrend(overview.series, overview.previousAvgDaysToClose, overview.avgDaysToClose, 'assigned', 0.025) : [],
      days: true },
  ]

  function changePeriod(value: Period) {
    if (value === period) return
    setState({ kind: 'loading' })
    setPeriod(value)
  }

  function retry() {
    setState({ kind: 'loading' })
    setAttempt((value) => value + 1)
  }

  return <div className="statistics-page">
    <header className="statistics-page-head">
      <div className="statistics-heading">
        <div className="statistics-title-row">
          <h1>{user.role === 'MANAGER' ? 'Statistics' : 'My statistics'}</h1>
          <span className={'statistics-badge ' + (user.role === 'MANAGER' ? 'manager' : 'employee')}>
            {user.role === 'MANAGER' ? 'Manager view' : 'Employee view'}
          </span>
          {overview?.sample && <span className="statistics-badge sample"
            title="Demo numbers until obituary collection is connected">Sample data</span>}
        </div>
        <p className="statistics-updated">{dateRange.current}
          {compare ? `, compared with ${dateRange.previous}` : ''}</p>
      </div>
      <div className="statistics-page-actions">
        <span title="Coming soon"><button type="button" disabled title="Coming soon" className="statistics-action">
          <img src={exportIcon} alt="" />Export</button></span>
        <span title="Coming soon"><button type="button" disabled title="Coming soon" className="statistics-action report">
          <img src={reportIcon} alt="" />Create report</button></span>
      </div>
    </header>

    <div className="statistics-tabs" role="tablist" aria-label="Statistics views">
      <button type="button" role="tab" aria-selected={tab === 'overview'}
        className={tab === 'overview' ? 'active' : ''} onClick={() => setTab('overview')}>Overview</button>
      <button type="button" role="tab" aria-selected={tab === 'match-quality'}
        className={tab === 'match-quality' ? 'active' : ''} onClick={() => setTab('match-quality')}>Match quality</button>
    </div>

    {tab === 'match-quality' ? <div className="statistics-coming-soon content-card">
      <h2>Match quality</h2><p>Coming soon</p>
    </div> : <>
      <div className="statistics-controls">
        <div className="statistics-periods" role="group" aria-label="Statistics period">
          {periods.map((option) => <button key={option.value} type="button"
            className={period === option.value ? 'active' : ''} aria-pressed={period === option.value}
            onClick={() => changePeriod(option.value)}>{option.label}</button>)}
          <span title="Coming soon"><button type="button" disabled title="Coming soon">Custom</button></span>
        </div>
        <span title="Coming soon"><button className="statistics-filter" type="button" disabled title="Coming soon">
          Filters <img src={filterIcon} alt="" /></button></span>
        <label className="statistics-compare">
          <input type="checkbox" role="switch" checked={compare} onChange={(event) => setCompare(event.target.checked)} />
          <span className="statistics-switch" aria-hidden="true" />Compare to previous period
        </label>
      </div>

      {state.kind === 'loading' ? <p className="statistics-feedback" role="status">Loading statistics…</p> :
        state.kind === 'error' ? <div className="statistics-error content-card" role="alert">
          <h2>Could not load statistics</h2>
          <p>Please check your connection and try again.</p>
          <button className="primary-button" type="button" onClick={retry}>Try again</button>
        </div> : <>
          {overview?.hasData && <div className="statistics-info">
            <span className="statistics-info-icon"><img src={infoIcon} alt="" /></span>
            <div className="statistics-info-copy">
              <strong>{caseInsight(overview.casesClosed, overview.previousCasesClosed, compare, periodLabel)}</strong>
              <p>{countLabel(overview.collectedNotices, 'notice')} collected · {countLabel(overview.openInvestigations, 'investigation')} open</p>
            </div>
            <button type="button" onClick={() => setTab('match-quality')}>See match quality →</button>
          </div>}

          <div className="statistics-cards">
            {cards.map((card) => {
              const good = card.days ? (card.previous !== null && card.value !== null && card.value <= card.previous)
                : (card.previous !== null && card.value !== null && card.value >= card.previous)
              return <div className="statistics-card" key={card.label}>
                <h2>{card.label}</h2>
                <div className="statistics-card-body">
                  <div className="statistics-card-numbers">
                    <strong>{card.value === null ? '—' : card.days ? `${card.value.toFixed(1)} days` : card.value}</strong>
                    {overview?.hasData && compare && changeChip(card.value, card.previous, card.days)}
                  </div>
                  {overview?.hasData && card.sparkline.length > 1 && <Sparkline values={card.sparkline} good={good} />}
                </div>
              </div>
            })}
          </div>

          {overview?.hasData && overview.series.length > 0 && <div className="statistics-charts-row">
            <CasesChart series={overview.series} assigned={overview.casesAssigned} closed={overview.casesClosed}
              range={dateRange.current}
              period={period === '7d' ? 'one point per day' : period === '30d' ? 'one point every 2 days' : 'one point per week'} />
            <MatchesDonut total={overview.candidateMatches} breakdown={overview.matchBreakdown} />
          </div>}

          {overview?.hasData && <section className="statistics-funnel" aria-label="My match funnel">
            <div className="statistics-funnel-head">
              <div><h2>My match funnel</h2><p>How many matches move from one stage to the next</p></div>
              <Link to="/investigations">View cases →</Link>
            </div>
            <div className="statistics-funnel-stages">
              {funnelStages(overview.funnel, overview.previousFunnel, compare)}
            </div>
          </section>}

          {!overview?.hasData && <div className="statistics-empty content-card">
            <span className="statistics-empty-icon"><img src={emptyChartIcon} alt="" /></span>
            <h2>No data available yet</h2>
            <p>Statistics will appear once obituary notices have been collected.</p>
          </div>}
        </>}
    </>}
    {/* TODO NTF-36 and NTF-29: connect match quality, filters, reporting, and real case data. */}
  </div>
}
