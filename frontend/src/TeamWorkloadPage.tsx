import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import type { GetAccessToken } from './auth'
import backIcon from './assets/figma/workload-arrow-left.svg'
import './TeamWorkloadPage.css'

type Sort = 'openDesc' | 'openAsc'
type Employee = { id: string; fullName: string; openInvestigations: number; transfers: number; avgDays: number }
type Summary = { openCases: number; pendingTransfers: number; unassigned: number;
  olderThan7Days: number; closedThisWeek: number; closedLastWeek: number }
type TransferStatus = 'WAITING_FOR_APPROVAL' | 'SENT_TO_POLICY_ADMINISTRATION' | 'REJECTED' | 'RECALLED'
type Workload = { employees: Employee[]; totalOpen: number; summary: Summary;
  transfersByStatus: { status: TransferStatus; count: number }[];
  sample: boolean; lastUpdated: string | null }
type State = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; workload: Workload }

const transferLabels: Record<TransferStatus, string> = {
  WAITING_FOR_APPROVAL: 'Waiting for approval',
  SENT_TO_POLICY_ADMINISTRATION: 'Sent to Policy administration',
  REJECTED: 'Rejected',
  RECALLED: 'Recalled',
}

function isWorkload(value: unknown): value is Workload {
  if (typeof value !== 'object' || value === null) return false
  const data = value as Partial<Workload>
  return Array.isArray(data.employees) && data.employees.every((employee) =>
    typeof employee.id === 'string' && typeof employee.fullName === 'string' &&
    typeof employee.openInvestigations === 'number' && typeof employee.transfers === 'number' &&
    typeof employee.avgDays === 'number') &&
    typeof data.summary === 'object' && data.summary !== null &&
    (['openCases', 'pendingTransfers', 'unassigned', 'olderThan7Days',
      'closedThisWeek', 'closedLastWeek'] as const).every((key) => typeof data.summary?.[key] === 'number') &&
    Array.isArray(data.transfersByStatus) && data.transfersByStatus.every((entry) =>
      typeof entry === 'object' && entry !== null && entry.status in transferLabels &&
      typeof entry.count === 'number') &&
    typeof data.totalOpen === 'number' && typeof data.sample === 'boolean' &&
    (data.lastUpdated === null || typeof data.lastUpdated === 'string')
}

export default function TeamWorkloadPage({ getAccessToken }: { getAccessToken?: GetAccessToken }) {
  const [sort, setSort] = useState<Sort>('openDesc')
  const [attempt, setAttempt] = useState(0)
  const [state, setState] = useState<State>({ kind: 'loading' })

  useEffect(() => {
    const controller = new AbortController()
    let active = true
    const timeout = window.setTimeout(() => controller.abort(), 5000)
    async function load() {
      try {
        const token = getAccessToken ? await getAccessToken() : undefined
        const response = await fetch(`/api/workload?sort=${sort}`, {
          signal: controller.signal, cache: 'no-store',
          ...(token ? { headers: { Authorization: `Bearer ${token}` } } : {}),
        })
        if (!response.ok) throw new Error('Unable to load workload')
        const data: unknown = await response.json()
        if (!isWorkload(data)) throw new Error('Invalid workload response')
        if (active) setState({ kind: 'ready', workload: data })
      } catch {
        if (active) setState({ kind: 'error' })
      } finally {
        window.clearTimeout(timeout)
      }
    }
    void load()
    return () => { active = false; controller.abort(); window.clearTimeout(timeout) }
  }, [sort, attempt, getAccessToken])

  const workload = state.kind === 'ready' ? state.workload : null
  const employees = [...(workload?.employees ?? [])].sort((a, b) =>
    (sort === 'openDesc' ? b.openInvestigations - a.openInvestigations
      : a.openInvestigations - b.openInvestigations) || a.fullName.localeCompare(b.fullName) ||
    a.id.localeCompare(b.id))
  const updated = workload?.lastUpdated
    ? new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric', year: 'numeric', timeZone: 'UTC' })
      .format(new Date(`${workload.lastUpdated}T00:00:00Z`)) : null
  const transferTotal = workload?.transfersByStatus.reduce((sum, entry) => sum + entry.count, 0) ?? 0
  const closedChange = workload ? workload.summary.closedThisWeek - workload.summary.closedLastWeek : 0

  return <div className="team-workload-page">
    <header className="team-workload-header">
      <div>
        <div className="statistics-title-row"><h1>Team workload</h1>
          {workload?.sample && <span className="statistics-badge sample"
            title="Demo numbers until investigations are connected">Sample data</span>}</div>
        <p>Open cases and pending transfers across the team</p>
      </div>
      <div className="team-workload-actions">
        <Link className="team-workload-back" to="/"><img src={backIcon} alt="" />Back</Link>
        <span title="Coming soon"><button className="team-workload-reassign" type="button"
          disabled title="Coming soon">Reassign cases</button></span>
      </div>
    </header>
    {state.kind === 'loading' ? <p className="statistics-feedback" role="status">Loading team workload…</p> :
      state.kind === 'error' ? <div className="statistics-error content-card" role="alert">
        <h2>Could not load team workload</h2><p>Please check your connection and try again.</p>
        <button className="primary-button" type="button" onClick={() => { setState({ kind: 'loading' }); setAttempt((value) => value + 1) }}>Try again</button>
      </div> : <>
        <section className="team-workload-summary" aria-label="Team workload summary">
          <div><span>Open cases</span><strong>{workload!.summary.openCases.toLocaleString()}</strong>
            <small className="amber">{workload!.summary.olderThan7Days} older than 7 days</small></div>
          <div><span>Pending transfers</span><strong>{workload!.summary.pendingTransfers.toLocaleString()}</strong>
            <small className="amber">Waiting for approval</small></div>
          <div><span>Unassigned</span><strong>{workload!.summary.unassigned.toLocaleString()}</strong>
            <small>Need an owner</small></div>
          <div><span>Closed this week</span><strong>{workload!.summary.closedThisWeek.toLocaleString()}</strong>
            <small className={closedChange > 0 ? 'good' : ''}>
              {closedChange > 0 ? '+' : ''}{closedChange} vs last week</small></div>
        </section>
        <div className="team-workload-grid">
        <section className="team-workload-card" aria-labelledby="workload-card-title">
          <h2 id="workload-card-title">Cases per employee</h2>
          <table className="team-workload-table" aria-labelledby="workload-card-title">
            <thead><tr>
              <th scope="col">Employee</th>
              <th scope="col" aria-sort={sort === 'openDesc' ? 'descending' : 'ascending'}>
                <button type="button" onClick={() => setSort((value) => value === 'openDesc' ? 'openAsc' : 'openDesc')}>
                  Open <span aria-hidden="true">{sort === 'openDesc' ? '↓' : '↑'}</span>
                </button>
              </th>
              <th scope="col">Load</th>
              <th scope="col">Transfers</th>
              <th scope="col">Avg. days</th>
            </tr></thead>
            <tbody>{employees.length === 0 && <tr><td colSpan={5} className="team-workload-empty">
              <h3>No employees yet</h3><p>Active employee accounts will appear here.</p>
            </td></tr>}{employees.map((employee) => {
              const load = workload!.totalOpen > 0
                ? Math.round(employee.openInvestigations / workload!.totalOpen * 100) : 0
              return <tr key={employee.id}>
                <td>{employee.fullName}</td>
                <td className="team-workload-number">{employee.openInvestigations}</td>
                <td><div className="team-workload-load">
                  <span className="team-workload-track"><span className="team-workload-bar" role="img"
                    aria-label={`${load}% of team open cases for ${employee.fullName}`}
                    style={{ width: `${load}%` }} /></span>
                  <span className="team-workload-percent">{load}%</span>
                </div></td>
                <td className="team-workload-number">{employee.transfers}</td>
                <td className="team-workload-number">{employee.avgDays.toFixed(1)}</td>
              </tr>
            })}<tr className="team-workload-unassigned">
              <td>Unassigned</td>
              <td className="team-workload-number">{workload!.summary.unassigned}</td>
              <td><div className="team-workload-load">
                <span className="team-workload-track"><span className="team-workload-bar" role="img"
                  aria-label={`${workload!.totalOpen > 0 ? Math.round(workload!.summary.unassigned / workload!.totalOpen * 100) : 0}% of team open cases unassigned`}
                  style={{ width: `${workload!.totalOpen > 0 ? Math.round(workload!.summary.unassigned / workload!.totalOpen * 100) : 0}%` }} /></span>
                <span className="team-workload-percent">{workload!.totalOpen > 0
                  ? Math.round(workload!.summary.unassigned / workload!.totalOpen * 100) : 0}%</span>
              </div></td>
              <td className="team-workload-number">0</td>
              <td className="team-workload-number">—</td>
            </tr></tbody>
          </table>
          <p className="team-workload-updated">{updated ? `Last updated ${updated}` : 'Not updated yet'}</p>
        </section>
        <section className="team-workload-card team-workload-transfers" aria-labelledby="transfers-title">
          <h2 id="transfers-title">Transfers by status</h2>
          {workload!.transfersByStatus.length === 0 ? <p className="team-workload-transfers-empty">No transfer data yet.</p> :
            <ul>{workload!.transfersByStatus.map(({ status, count }) =>
              <li key={status}><div><span>{transferLabels[status]}</span><strong>{count}</strong></div>
                <span className="team-workload-status-track"><span className={`team-workload-status-bar ${status.toLowerCase()}`}
                  style={{ width: `${transferTotal > 0 ? count / transferTotal * 100 : 0}%` }} /></span>
              </li>)}</ul>}
        </section>
        </div>
      </>}
  </div>
}
