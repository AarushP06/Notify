/** NTF-48: collection times are saved as "HH:mm" (24-hour) and shown as 12-hour times. */

/** "06:00" -> { hour: 6, minute: "00", period: "AM" }; "21:30" -> { hour: 9, minute: "30", period: "PM" }. */
export function split(time: string) {
  const [hours, minute] = time.split(':')
  const value = Number(hours)
  return { hour: value % 12 === 0 ? 12 : value % 12, minute, period: value < 12 ? 'AM' : 'PM' as 'AM' | 'PM' }
}

export function join(hour: number, minute: string, period: 'AM' | 'PM') {
  const hours = (hour % 12) + (period === 'PM' ? 12 : 0)
  return `${String(hours).padStart(2, '0')}:${minute}`
}

/** "21:30" -> "9:30 PM". */
export function readableTime(time: string) {
  const { hour, minute, period } = split(time)
  return `${hour}:${minute} ${period}`
}
