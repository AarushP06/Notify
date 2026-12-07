import { Area, CartesianGrid, ComposedChart, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { statisticsTicks } from './statisticsTicks'

export type SeriesPoint = { date: string; notices: number; matches: number }

function shortDate(value: string) {
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year, month - 1, day).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })
}

export function Sparkline({ values, good }: { values: number[]; good: boolean }) {
  return <span className="statistics-sparkline" aria-hidden="true">
    <ResponsiveContainer width="100%" height={38} initialDimension={{ width: 80, height: 38 }}>
      <LineChart data={values.map((value) => ({ value }))} margin={{ top: 4, right: 2, bottom: 4, left: 2 }}>
        <Line type="monotone" dataKey="value" stroke={good ? '#1e7d4f' : '#c0392b'}
          strokeWidth={2} dot={false} isAnimationActive={false} />
      </LineChart>
    </ResponsiveContainer>
  </span>
}

export function NoticesChart({ series, notices, matches, period }: {
  series: SeriesPoint[]; notices: number; matches: number; period: string
}) {
  const ticks = statisticsTicks(series)

  return <section className="statistics-chart-card" aria-label="Notices over time chart">
    <div className="statistics-chart-head">
      <div>
        <h2>Notices over time</h2>
        <p>{shortDate(series[0].date)} – {shortDate(series[series.length - 1].date)} · {period}</p>
      </div>
      <div className="statistics-legend" aria-label="Chart legend">
        <span><i className="statistics-legend-dot notices" />Collected notices <strong>{notices.toLocaleString()}</strong></span>
        <span><i className="statistics-legend-dot matches" />Candidate matches <strong>{matches.toLocaleString()}</strong></span>
      </div>
    </div>
    <div className="statistics-chart-plot">
      <ResponsiveContainer width="100%" height={260} initialDimension={{ width: 700, height: 260 }}>
        <ComposedChart data={series} margin={{ top: 12, right: 12, bottom: 0, left: -12 }}>
          <CartesianGrid vertical={false} stroke="#e1e4ea" />
          <XAxis dataKey="date" tickFormatter={shortDate} tickLine={false} axisLine={false}
            tick={{ fill: '#667085', fontSize: 11 }} minTickGap={24} />
          <YAxis allowDecimals={false} tickLine={false} axisLine={false}
            domain={[0, ticks[4]]} ticks={ticks}
            tick={{ fill: '#667085', fontSize: 11 }} />
          <Tooltip labelFormatter={(label) => shortDate(String(label))} shared
            cursor={{ stroke: '#98a2b3', strokeDasharray: '4 4', strokeWidth: 1 }}
            contentStyle={{ background: '#0f1a33', border: 0, borderRadius: 6, color: '#fff' }}
            labelStyle={{ color: '#fff' }} itemStyle={{ color: '#fff' }} />
          <Area type="monotone" dataKey="notices" fill="#f0f2f5" stroke="none"
            activeDot={false} tooltipType="none" legendType="none" isAnimationActive={false} />
          <Line type="monotone" dataKey="notices" name="Collected notices" stroke="#0f1a33"
            strokeWidth={2} dot={false} activeDot={{ r: 5, fill: '#0f1a33', stroke: '#fff', strokeWidth: 2 }} isAnimationActive={false} />
          <Line type="monotone" dataKey="matches" name="Candidate matches" stroke="#1e7d4f"
            strokeWidth={2} dot={false} activeDot={{ r: 5, fill: '#1e7d4f', stroke: '#fff', strokeWidth: 2 }} isAnimationActive={false} />
        </ComposedChart>
      </ResponsiveContainer>
    </div>
  </section>
}
