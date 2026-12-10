import { Area, CartesianGrid, Cell, ComposedChart, Line, LineChart, Pie, PieChart,
  ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { statisticsTicks } from './statisticsTicks'

export type SeriesPoint = { startDate: string; date: string; notices: number; matches: number; assigned: number; closed: number; confirmed: number }
export type MatchBreakdown = {
  transferred: number; deathConfirmed: number; underReview: number
  falsePositive: number; notReviewedYet: number
}

const matchStages: { key: keyof MatchBreakdown; label: string; color: string }[] = [
  { key: 'transferred', label: 'Transferred', color: '#1e7d4f' },
  { key: 'deathConfirmed', label: 'Death confirmed', color: '#0f1a33' },
  { key: 'underReview', label: 'Under review', color: '#2456b8' },
  { key: 'falsePositive', label: 'False positive', color: '#c0392b' },
  { key: 'notReviewedYet', label: 'Not reviewed yet', color: '#667085' },
]

function shortDate(value: string) {
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year, month - 1, day).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })
}

export function Sparkline({ values, good }: { values: number[]; good: boolean }) {
  return <span className="statistics-sparkline" aria-hidden="true">
    <ResponsiveContainer width="100%" height={40} initialDimension={{ width: 90, height: 40 }}>
      <LineChart data={values.map((value) => ({ value }))} margin={{ top: 4, right: 3, bottom: 4, left: 3 }}>
        <Line type="monotone" dataKey="value" stroke={good ? '#1e7d4f' : '#c0392b'}
          strokeWidth={2} dot={false} activeDot={false} isAnimationActive={false} />
      </LineChart>
    </ResponsiveContainer>
  </span>
}

export function CasesChart({ series, firstTotal, secondTotal, period, range, manager }: {
  series: SeriesPoint[]; firstTotal: number; secondTotal: number; period: string; range: string; manager: boolean
}) {
  const firstKey = manager ? 'matches' : 'assigned'
  const secondKey = manager ? 'confirmed' : 'closed'
  const firstLabel = manager ? 'Possible matches' : 'Assigned'
  const secondLabel = manager ? 'Death confirmed' : 'Closed'
  const ticks = statisticsTicks(series.map((point) => ({ assigned: point[firstKey], closed: point[secondKey] })))

  return <section className="statistics-chart-card" aria-label={manager
    ? 'Possible matches and confirmed deaths chart' : 'Cases over time chart'}>
    <div className="statistics-chart-head">
      <div>
        <h2>{manager ? 'Possible matches and confirmed deaths' : 'Cases over time'}</h2>
        <p>{range} · {period}</p>
      </div>
      <div className="statistics-legend" aria-label="Chart legend">
        <span><i className="statistics-legend-dot assigned" />{firstLabel} {firstTotal.toLocaleString()}</span>
        <span><i className="statistics-legend-dot closed" />{secondLabel} {secondTotal.toLocaleString()}</span>
      </div>
    </div>
    <div className="statistics-chart-plot">
      <ResponsiveContainer width="100%" height={236} initialDimension={{ width: 610, height: 236 }}>
        <ComposedChart data={series} margin={{ top: 12, right: 8, bottom: 0, left: -12 }}>
          <CartesianGrid vertical={false} stroke="#e1e4ea" />
          <XAxis dataKey="date" tickFormatter={shortDate} tickLine={false} axisLine={false}
            tick={{ fill: '#667085', fontSize: 11 }} minTickGap={24} />
          <YAxis allowDecimals={false} tickLine={false} axisLine={false}
            domain={[0, ticks[ticks.length - 1]]} ticks={ticks} tick={{ fill: '#667085', fontSize: 11 }} />
          <Tooltip labelFormatter={(label) => shortDate(String(label))} shared
            cursor={{ stroke: '#98a2b3', strokeDasharray: '3 3', strokeWidth: 1 }}
            contentStyle={{ background: '#0f1a33', border: 0, borderRadius: 8, color: '#fff' }}
            labelStyle={{ color: '#fff' }} itemStyle={{ color: '#fff' }} />
          <Area type="monotone" dataKey={firstKey} fill="#f0f2f5" stroke="none"
            activeDot={false} tooltipType="none" legendType="none" isAnimationActive={false} />
          <Line type="monotone" dataKey={firstKey} name={firstLabel} stroke="#0f1a33"
            strokeWidth={2} dot={false} activeDot={{ r: 5, fill: '#fff', stroke: '#0f1a33', strokeWidth: 2 }} isAnimationActive={false} />
          <Line type="monotone" dataKey={secondKey} name={secondLabel} stroke="#1e7d4f"
            strokeWidth={2} dot={false} activeDot={{ r: 5, fill: '#fff', stroke: '#1e7d4f', strokeWidth: 2 }} isAnimationActive={false} />
        </ComposedChart>
      </ResponsiveContainer>
    </div>
  </section>
}

export function MatchesDonut({ total, breakdown, manager }: { total: number; breakdown: MatchBreakdown; manager: boolean }) {
  const slices = matchStages.map((stage) => ({ ...stage, value: breakdown[stage.key] }))
  return <section className="statistics-donut-card" aria-label={manager ? 'Where possible matches are' : 'Where my matches are'}>
    <h2>{manager ? 'Where possible matches are' : 'Where my matches are'}</h2>
    <p>{total.toLocaleString()} {manager ? 'possible ' : ''}{total === 1 ? 'match' : 'matches'}{manager ? '' : ' assigned'}</p>
    <div className="statistics-donut" role="img" aria-label={`${total} ${total === 1 ? 'match' : 'matches'} by status`}>
      <PieChart width={140} height={140}>
        <Pie data={slices} dataKey="value" innerRadius={52} outerRadius={70} stroke="#fff"
          strokeWidth={2} isAnimationActive={false}>
          {slices.map((slice) => <Cell key={slice.key} fill={slice.color} />)}
        </Pie>
      </PieChart>
      <div className="statistics-donut-center"><strong>{total}</strong><span>{total === 1 ? 'match' : 'matches'}</span></div>
    </div>
    <div className="statistics-donut-legend">
      {slices.map((slice) => <div key={slice.key}>
        <i style={{ background: slice.color }} /><span>{slice.label}</span><strong>{slice.value}</strong>
      </div>)}
    </div>
  </section>
}
