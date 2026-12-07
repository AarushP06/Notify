import { useEffect, useState } from 'react'
import type { GetAccessToken, User } from './auth'
import { NoticesChart, Sparkline } from './StatisticsCharts'
import type { SeriesPoint } from './StatisticsCharts'
import emptyChartIcon from './assets/icons/statistics-empty.svg'
import infoIcon from './assets/icons/statistics-info.svg'
import './StatisticsPage.css'

type Period = '7d' | '30d' | '90d'
type Overview = {
  collectedNotices: number
  candidateMatches: number
  openInvestigations: number
  avgDaysToClose: number | null
  previousCollectedNotices: number | null
  previousCandidateMatches: number | null
  previousOpenInvestigations: number | null
  previousAvgDaysToClose: number | null
  series: SeriesPoint[]
  lastUpdated: string | null
  hasData: boolean
  sample: boolean
}
type State = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; overview: Overview }

const periods: { value: Period; label: string }[] = [
  { value: '7d', label: '7 days' },
  { value: '30d', label: '30 days' },
  { value: '90d', label: '90 days' },
]

function isOverview(value: unknown): value is Overview {
  if (typeof value !== 'object' || value === null) return false
  const data = value as Record<string, unknown>
  return ['collectedNotices', 'candidateMatches', 'openInvestigations']
    .every((key) => typeof data[key] === 'number' && Number.isFinite(data[key]) && (data[key] as number) >= 0) &&
    ['avgDaysToClose', 'previousCollectedNotices', 'previousCandidateMatches',
      'previousOpenInvestigations', 'previousAvgDaysToClose']
      .every((key) => data[key] === null || (typeof data[key] === 'number' && Number.isFinite(data[key]))) &&
    Array.isArray(data.series) && data.series.every((point: unknown) => {
      if (typeof point !== 'object' || point === null) return false
      const item = point as Record<string, unknown>
      return typeof item.date === 'string' && typeof item.notices === 'number' &&
        typeof item.matches === 'number'
    }) &&
    (data.lastUpdated === null || typeof data.lastUpdated === 'string') &&
    typeof data.hasData === 'boolean' && typeof data.sample === 'boolean'
}

function formatDate(value: string) {
  const [year, month, day] = value.split('-').map(Number)
  const date = new Date(year, month - 1, day)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleDateString(undefined, {
    year: 'numeric', month: 'short', day: 'numeric',
  })
}

// Until E02/E03 store history for these metrics, shape the mock sparkline with the
// dated notice/match activity and the supplied previous/current endpoints.
function activityTrend(series: SeriesPoint[], previous: number, current: number,
  key: 'notices' | 'matches', scale: number) {
  const average = series.reduce((total, point) => total + point[key], 0) / series.length
  return series.map((point, index) => previous + (current - previous) * index / Math.max(1, series.length - 1) +
    (point[key] - average) * scale)
}

export default function StatisticsPage({ user, getAccessToken }: { user: User; getAccessToken?: GetAccessToken }) {
  const [period, setPeriod] = useState<Period>('30d')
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

  const isManager = user.role === 'MANAGER'
  const overview = state.kind === 'ready' ? state.overview : null
  const cards = [
    { label: 'Collected notices', value: overview?.collectedNotices ?? 0,
      previous: overview?.previousCollectedNotices, sparkline: overview?.series.map((point) => point.notices) ?? [], lowerBetter: false },
    { label: 'Candidate matches', value: overview?.candidateMatches ?? 0,
      previous: overview?.previousCandidateMatches, sparkline: overview?.series.map((point) => point.matches) ?? [], lowerBetter: false },
    { label: 'Open investigations', value: overview?.openInvestigations ?? 0,
      previous: overview?.previousOpenInvestigations,
      sparkline: overview?.series.length && overview.previousOpenInvestigations != null
        ? activityTrend(overview.series, overview.previousOpenInvestigations, overview.openInvestigations, 'matches', 0.3) : [],
      lowerBetter: true },
    { label: 'Avg. time to close', value: overview?.avgDaysToClose ?? null,
      previous: overview?.previousAvgDaysToClose,
      sparkline: overview?.series.length && overview.previousAvgDaysToClose != null && overview.avgDaysToClose != null
        ? activityTrend(overview.series, overview.previousAvgDaysToClose, overview.avgDaysToClose, 'notices', 0.025) : [],
      lowerBetter: true, days: true },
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

  return (
    <div className="statistics-page">
      <div className="statistics-heading">
        <div className="statistics-title-row">
          <h1>{isManager ? 'Statistics' : 'My statistics'}</h1>
          <span className={'statistics-badge ' + (isManager ? 'manager' : 'employee')}>
            {isManager ? 'Manager view' : 'Employee view'}
          </span>
          {overview?.sample && <span className="statistics-badge sample"
            title="Demo numbers until obituary collection is connected">Sample data</span>}
        </div>
        <p className="statistics-updated">
          {overview?.lastUpdated ? `Last updated ${formatDate(overview.lastUpdated)}` : 'Not updated yet'}
        </p>
      </div>

      <div className="statistics-periods" role="group" aria-label="Statistics period">
        {periods.map((option) => <button key={option.value} type="button"
          className={period === option.value ? 'active' : ''}
          aria-pressed={period === option.value}
          onClick={() => changePeriod(option.value)}>{option.label}</button>)}
      </div>

      {state.kind === 'loading' ? <p className="statistics-feedback" role="status">Loading statistics…</p> :
        state.kind === 'error' ? <div className="statistics-error content-card" role="alert">
          <h2>Could not load statistics</h2>
          <p>Please check your connection and try again.</p>
          <button className="primary-button" type="button" onClick={retry}>Try again</button>
        </div> : <>
          {overview?.hasData && <div className="statistics-info">
            <span className="statistics-info-icon"><img src={infoIcon} alt="" /></span>
            <div>
              <strong>{overview.candidateMatches.toLocaleString()} new candidate matches in the last {periods.find((item) => item.value === period)?.label}.</strong>
              {overview.previousCandidateMatches != null && <p>That's {Math.abs(overview.candidateMatches - overview.previousCandidateMatches)}
                {overview.candidateMatches >= overview.previousCandidateMatches ? ' more' : ' fewer'} than the previous {periods.find((item) => item.value === period)?.label}.</p>}
            </div>
          </div>}
          <div className="statistics-cards">
            {cards.map((card) => {
              const change = card.previous == null || card.value == null ? null :
                Number((card.value - card.previous).toFixed(1))
              const good = change != null && (card.lowerBetter ? change < 0 : change > 0)
              return <div className="statistics-card" key={card.label}>
              <h2>{card.label}</h2>
              <div className="statistics-card-body">
                <div className="statistics-card-numbers">
                  <strong>{card.value == null ? '—' : card.days ? `${card.value.toFixed(1)} days` : card.value.toLocaleString()}</strong>
                  {overview?.hasData && change != null && <div className="statistics-change-row">
                    <span className={'statistics-change ' + (change === 0 ? 'neutral' : good ? 'good' : 'bad')}>
                      {change >= 0 ? '+' : ''}{change}{card.days ? ' days' : ''}
                    </span><span>vs prev.</span>
                  </div>}
                </div>
                {overview?.hasData && card.sparkline.length > 1 && <Sparkline values={card.sparkline} good={good || change === 0} />}
              </div>
            </div>})}
          </div>
          {overview?.hasData && overview.series.length > 0 && <NoticesChart series={overview.series}
            notices={overview.collectedNotices} matches={overview.candidateMatches}
            period={period === '7d' ? 'one point per day' : period === '30d' ? 'one point every 2 days' : 'one point per week'} />}
          {!overview?.hasData && <div className="statistics-empty content-card">
            <span className="statistics-empty-icon"><img src={emptyChartIcon} alt="" /></span>
            <h2>No data available yet</h2>
            <p>Statistics will appear once obituary notices have been collected.</p>
          </div>}
        </>}
      {/* TODO NTF-36 and NTF-29: add match quality, sources, donut, funnel, and report actions. */}
    </div>
  )
}
