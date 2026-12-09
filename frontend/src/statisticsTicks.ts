export function statisticsTicks(series: { assigned: number; closed: number }[]) {
  const maximum = Math.max(...series.map((point) => Math.max(point.assigned, point.closed)))
  if (maximum <= 3) return [0, 1, 2, 3, 4, 5]
  const targetStep = Math.max(1, maximum * 1.1 / 4)
  const magnitude = 10 ** Math.floor(Math.log10(targetStep))
  const step = [1, 2, 3, 4, 5, 6, 8, 10]
    .find((factor) => factor * magnitude >= targetStep)! * magnitude
  return Array.from({ length: 5 }, (_, index) => index * step)
}
