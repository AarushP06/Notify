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
type SourceIssue = { source: string; date: string }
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
  lastUpdated: string | null; hasData: boolean; sample: boolean; sourceIssue: SourceIssue | null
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
        ['notices', 'matches', 'assigned', 'closed', 'confirmed']
        .every((key) => isCount(item[key]))
    }) &&
    breakdown !== null && typeof breakdown === 'object' &&
    ['transferred', 'deathConfirmed', 'underReview', 'falsePositive', 'notReviewedYet']
      .every((key) => isCount(breakdown[key])) &&
    isFunnel(data.funnel) && (data.previousFunnel === null || isFunnel(data.previousFunnel)) &&
    (data.lastUpdated === null || typeof data.lastUpdated === 'string') &&
    typeof data.hasData === 'boolean' && typeof data.sample === 'boolean' &&
    (data.sourceIssue === null || (typeof data.sourceIssue === 'object' &&
      typeof (data.sourceIssue as Record<string, unknown>).source === 'string' &&
      typeof (data.sourceIssue as Record<string, unknown>).date === 'string'))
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

function totalsSummary(overview: Overview) {
  return `${countLabel(overview.collectedNotices, 'notice')} collected · ` +
    `${countLabel(overview.candidateMatches, 'candidate match', 'candidate matches')} · ` +
    `${countLabel(overview.openInvestigations, 'investigation')} open`
}

function lastUpdatedLabel(lastUpdated: string | null) {
  if (lastUpdated === null) return 'Not updated yet'
  const date = new Date(`${lastUpdated}T12:00:00Z`)
  return `Last updated ${new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Toronto', month: 'short', day: 'numeric', year: 'numeric',
  }).format(date)}`
}

function managerInsight(current: number, previous: number | null) {
  if (previous === null) return `${countLabel(current, 'possible match')} this period.`
  if (previous === 0) return current === 0
    ? "Possible matches didn't change this period."
    : 'Possible matches rose from zero this period.'
  const change = Math.round(Math.abs(current - previous) / previous * 100)
  if (current === previous) return "Possible matches didn't change this period."
  return `Possible matches ${current > previous ? 'rose' : 'fell'} ${change}% this period.`
}

function caseInsight(current: number, previous: number | null, compare: boolean, periodLabel: string) {
  if (!compare || previous === null) return `${countLabel(current, 'case')} closed in the last ${periodLabel}.`
  const difference = current - previous
  if (difference === 0) return 'You closed the same number of cases as in the previous period.'
  const amount = Math.abs(difference)
  return `You closed ${amount} ${difference > 0 ? 'more' : 'fewer'} ${amount === 1 ? 'case' : 'cases'} than in the previous period.`
}

function activityTrend(series: SeriesPoint[], previous: number, current: number,
  key: 'assigned' | 'closed' | 'notices' | 'matches' | 'confirmed', scale: number) {
  const average = series.reduce((total, point) => total + point[key], 0) / series.length
  return series.map((point, index) => previous + (current - previous) * index / Math.max(1, series.length - 1) +
    (point[key] - average) * scale)
}

function changeChip(current: number | null, previous: number | null,
  mode: 'count' | 'days' | 'percent' = 'count', precision = 1) {
  if (current === null || previous === null) return null
  const change = mode === 'percent' && previous !== 0
    ? Number(((current - previous) / previous * 100).toFixed(precision))
    : Number((current - previous).toFixed(1))
  const good = mode === 'days' ? change < 0 : change > 0
  return <div className="statistics-change-row">
    <span className={'statistics-change ' + (change === 0 ? 'neutral' : good ? 'good' : 'bad')}>
      {change >= 0 ? '+' : '−'}{Math.abs(change)}{mode === 'days' ? ' d' : mode === 'percent' ? '%' : ''}
    </span><span>vs prev.</span>
  </div>
}

function funnelStages(overview: Overview, compare: boolean, manager: boolean) {
  const { funnel, previousFunnel: previous } = overview
  const stages: { key: keyof Funnel | 'collectedNotices'; label: string; preceding: keyof Funnel | 'collectedNotices' | null }[] = [
    ...(manager ? [{ key: 'collectedNotices' as const, label: 'Notices collected', preceding: null }] : []),
    { key: 'matchesAssigned', label: manager ? 'Possible matches' : 'Matches assigned',
      preceding: manager ? 'collectedNotices' : null },
    { key: 'reviewed', label: 'Reviewed', preceding: 'matchesAssigned' },
    { key: 'deathConfirmed', label: 'Death confirmed', preceding: 'reviewed' },
    { key: 'transferred', label: 'Transferred', preceding: 'deathConfirmed' },
  ]
  const currentValue = (key: keyof Funnel | 'collectedNotices') => key === 'collectedNotices'
    ? overview.collectedNotices : funnel[key]
  const previousValue = (key: keyof Funnel | 'collectedNotices') => key === 'collectedNotices'
    ? overview.previousCollectedNotices : previous?.[key] ?? null
  return stages.map((stage) => {
    const value = currentValue(stage.key)
    const preceding = stage.preceding ? currentValue(stage.preceding) : null
    const precedingPrevious = stage.preceding ? previousValue(stage.preceding) : null
    const valuePrevious = previousValue(stage.key)
    const precision = manager && stage.key === 'matchesAssigned' ? 1 : 0
    const percent = preceding !== null && preceding > 0
      ? Number((value / preceding * 100).toFixed(precision)) : null
    const previousPercent = precedingPrevious !== null && precedingPrevious > 0 && valuePrevious !== null
      ? Number((valuePrevious / precedingPrevious * 100).toFixed(precision)) : null
    const points = percent !== null && previousPercent !== null
      ? Number((percent - previousPercent).toFixed(precision)) : null
    const firstValue = manager ? overview.collectedNotices : funnel.matchesAssigned
    const height = firstValue > 0
      ? Math.round(84 * Math.sqrt(value / firstValue)) : 0
    return <div className="statistics-funnel-stage" key={stage.key}>
      <h3>{stage.label}</h3>
      <strong>{value.toLocaleString()}</strong>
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
  const manager = user.role === 'MANAGER'
  const [period, setPeriod] = useState<Period>('30d')
  const [tab, setTab] = useState<'overview' | 'match-quality' | 'sources'>('overview')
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
  const employeeCards = [
    { label: 'Cases assigned to me', value: overview?.casesAssigned ?? 0,
      previous: overview?.previousCasesAssigned ?? null,
      sparkline: overview?.series.map((point) => point.assigned) ?? [], mode: 'count' as const },
    { label: 'Cases closed', value: overview?.casesClosed ?? 0,
      previous: overview?.previousCasesClosed ?? null,
      sparkline: overview?.series.map((point) => point.closed) ?? [], mode: 'count' as const },
    { label: 'Death confirmed by me', value: overview?.deathConfirmed ?? 0,
      previous: overview?.previousDeathConfirmed ?? null,
      sparkline: overview?.series.length && overview.previousDeathConfirmed !== null
        ? activityTrend(overview.series, overview.previousDeathConfirmed, overview.deathConfirmed, 'closed', 0.8) : [],
      mode: 'count' as const },
    { label: 'My avg. time to close', value: overview?.avgDaysToClose ?? null,
      previous: overview?.previousAvgDaysToClose ?? null,
      sparkline: overview?.series.length && overview.previousAvgDaysToClose !== null && overview.avgDaysToClose !== null
        ? activityTrend(overview.series, overview.previousAvgDaysToClose, overview.avgDaysToClose, 'assigned', 0.025) : [],
      mode: 'days' as const },
  ]
  const managerCards = [
    { label: 'Notices collected', value: overview?.collectedNotices ?? 0,
      previous: overview?.previousCollectedNotices ?? null,
      sparkline: overview?.series.length && overview.previousCollectedNotices !== null
        ? activityTrend(overview.series, overview.previousCollectedNotices, overview.collectedNotices,
          'notices', 0.3) : [], mode: 'percent' as const, precision: 1 },
    { label: 'Possible matches', value: overview?.candidateMatches ?? 0,
      previous: overview?.previousCandidateMatches ?? null,
      sparkline: overview?.series.length && overview.previousCandidateMatches !== null
        ? activityTrend(overview.series, overview.previousCandidateMatches, overview.candidateMatches,
          'matches', 0.3) : [], mode: 'percent' as const, precision: 0 },
    { label: 'Death confirmed', value: overview?.deathConfirmed ?? 0,
      previous: overview?.previousDeathConfirmed ?? null,
      sparkline: overview?.series.length && overview.previousDeathConfirmed !== null
        ? activityTrend(overview.series, overview.previousDeathConfirmed, overview.deathConfirmed,
          'confirmed', 0.4) : [], mode: 'count' as const, precision: 1 },
    { label: 'Avg. time to close', value: overview?.avgDaysToClose ?? null,
      previous: overview?.previousAvgDaysToClose ?? null,
      sparkline: overview?.series.length && overview.previousAvgDaysToClose !== null && overview.avgDaysToClose !== null
        ? activityTrend(overview.series, overview.previousAvgDaysToClose, overview.avgDaysToClose, 'matches', 0.015) : [],
      mode: 'days' as const, precision: 1 },
  ]
  const cards = manager ? managerCards : employeeCards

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
        {state.kind === 'ready' && <p className="statistics-last-updated">
          {lastUpdatedLabel(overview?.lastUpdated ?? null)}</p>}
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
      {manager && <button type="button" role="tab" aria-selected={tab === 'sources'}
        className={tab === 'sources' ? 'active' : ''} onClick={() => setTab('sources')}>
        Sources <span className="statistics-tab-count">{overview?.sourceIssue ? 1 : 0}</span></button>}
    </div>

    {tab !== 'overview' ? <div className="statistics-coming-soon content-card">
      <h2>{tab === 'sources' ? 'Sources' : 'Match quality'}</h2><p>Coming soon</p>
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
              <strong>{manager
                ? managerInsight(overview.candidateMatches, overview.previousCandidateMatches)
                : caseInsight(overview.casesClosed, overview.previousCasesClosed, compare, periodLabel)}</strong>
              {manager ? overview.sourceIssue && <p>One source ({overview.sourceIssue.source}) did not collect on{' '}
                {new Date(`${overview.sourceIssue.date}T12:00:00Z`).toLocaleDateString('en-US', {
                  timeZone: 'America/Toronto', month: 'short', day: 'numeric',
                })}, so some numbers may be incomplete.</p>
                : <p>{totalsSummary(overview)}</p>}
            </div>
            {(!manager || overview.sourceIssue) && <button type="button"
              onClick={() => setTab(manager ? 'sources' : 'match-quality')}>
              {manager ? 'Open Sources →' : 'See match quality →'}</button>}
          </div>}

          <div className="statistics-cards">
            {cards.map((card) => {
              const good = card.mode === 'days' ? (card.previous !== null && card.value !== null && card.value <= card.previous)
                : (card.previous !== null && card.value !== null && card.value >= card.previous)
              return <div className="statistics-card" key={card.label}>
                <h2>{card.label}</h2>
                <div className="statistics-card-body">
                  <div className="statistics-card-numbers">
                    <strong>{card.value === null ? '—' : card.mode === 'days'
                      ? `${card.value.toFixed(1)} days` : card.value.toLocaleString()}</strong>
                    {overview?.hasData && compare && changeChip(card.value, card.previous, card.mode,
                      'precision' in card ? card.precision : undefined)}
                  </div>
                  {overview?.hasData && card.sparkline.length > 1 && <Sparkline values={card.sparkline} good={good} />}
                </div>
              </div>
            })}
          </div>

          {!overview?.hasData && overview && <p className="statistics-empty-summary">{totalsSummary(overview)}</p>}

          {overview?.hasData && overview.series.length > 0 && <div className="statistics-charts-row">
            <CasesChart series={overview.series} manager={manager}
              firstTotal={manager ? overview.candidateMatches : overview.casesAssigned}
              secondTotal={manager ? overview.deathConfirmed : overview.casesClosed}
              range={dateRange.current}
              period={period === '7d' ? 'one point per day' : period === '30d' ? 'one point every 2 days' : 'one point per week'} />
            <MatchesDonut total={overview.candidateMatches} breakdown={overview.matchBreakdown} manager={manager} />
          </div>}

          {overview?.hasData && <section className={'statistics-funnel' + (manager ? ' manager' : '')}
            aria-label={manager ? 'Match funnel' : 'My match funnel'}>
            <div className="statistics-funnel-head">
              <div><h2>{manager ? 'Match funnel' : 'My match funnel'}</h2>
                <p>How many matches move from one stage to the next</p></div>
              <Link to="/investigations">View cases →</Link>
            </div>
            <div className="statistics-funnel-stages">
              {funnelStages(overview, compare, manager)}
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
