import { useEffect, useState } from 'react'
import type { GetAccessToken, User } from './auth'
import emptyChartIcon from './assets/icons/statistics-empty.svg'
import './StatisticsPage.css'

type Period = '7d' | '30d' | '90d'
type Overview = {
  collectedNotices: number
  candidateMatches: number
  openInvestigations: number
  lastUpdated: string | null
  hasData: boolean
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
    (data.lastUpdated === null || typeof data.lastUpdated === 'string') && typeof data.hasData === 'boolean'
}

function formatDate(value: string) {
  const [year, month, day] = value.split('-').map(Number)
  const date = new Date(year, month - 1, day)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleDateString(undefined, {
    year: 'numeric', month: 'short', day: 'numeric',
  })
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
    { label: 'Collected notices', value: overview?.collectedNotices ?? 0 },
    { label: 'Candidate matches', value: overview?.candidateMatches ?? 0 },
    { label: 'Open investigations', value: overview?.openInvestigations ?? 0 },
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
          <div className="statistics-cards">
            {cards.map((card) => <div className="statistics-card" key={card.label}>
              <h2>{card.label}</h2>
              <strong>{card.value.toLocaleString()}</strong>
            </div>)}
          </div>
          {!overview?.hasData && <div className="statistics-empty content-card">
            <span className="statistics-empty-icon"><img src={emptyChartIcon} alt="" /></span>
            <h2>No data available yet</h2>
            <p>Statistics will appear once obituary notices have been collected.</p>
          </div>}
        </>}
      {/* TODO NTF-36, NTF-29, Reports: add charts, match funnel, tabs, and report actions. */}
    </div>
  )
}
