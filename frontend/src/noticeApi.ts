import type { GetAccessToken } from './auth'

/** NTF-44: public obituary notice search (GET /api/public/notices). */

export type NoticeSummary = {
  id: number
  fullName: string
  birthYear: number | null
  deathDate: string
  city: string | null
  newspaper: string
  publishedOn: string
  excerpt: string
}

export type NoticeDetails = Omit<NoticeSummary, 'excerpt'> & { noticeText: string; sourceUrl: string | null; noticeSource: 'DEVELOPMENT_FIXTURE' | 'STORED_NOTICE' }

export type NoticeSearchResult =
  | { kind: 'results'; total: number; notices: NoticeSummary[] }
  | { kind: 'invalid'; message: string }
  | { kind: 'unavailable' }

export const MIN_SEARCH_LETTERS = 2
export const TOO_SHORT_MESSAGE = 'Enter at least 2 letters to search.'

/** The same rule as the API: at least two letters, ignoring spaces, digits and punctuation. */
export function isSearchTooShort(name: string) {
  return (name.match(/\p{L}/gu)?.length ?? 0) < MIN_SEARCH_LETTERS
}

async function getJson(url: string, signal: AbortSignal, getAccessToken?: GetAccessToken) {
async function getJson(url: string, signal: AbortSignal, token?: string) {
  const controller = new AbortController()
  const abort = () => controller.abort()
  signal.addEventListener('abort', abort)
  const timeout = window.setTimeout(abort, 8000)
  try {
    const token = getAccessToken ? await getAccessToken() : undefined
    if (signal.aborted) controller.abort()
    return await fetch(url, { signal: controller.signal, cache: 'no-store',
      headers: { Accept: 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) } })
    return await fetch(url, { signal: controller.signal, cache: 'no-store', headers: { Accept: 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) } })
  } finally {
    window.clearTimeout(timeout)
    signal.removeEventListener('abort', abort)
  }
}

export async function searchNotices(name: string, signal: AbortSignal, getAccessToken?: GetAccessToken): Promise<NoticeSearchResult> {
  try {
    const response = await getJson(`/api/public/notices?name=${encodeURIComponent(name)}`, signal, getAccessToken)
    if (response.status === 400) {
      const problem: unknown = await response.json().catch(() => null)
      const detail = typeof problem === 'object' && problem !== null ? (problem as Record<string, unknown>).detail : null
      return { kind: 'invalid', message: typeof detail === 'string' ? detail : TOO_SHORT_MESSAGE }
    }
    if (!response.ok) return { kind: 'unavailable' }
    const data = await response.json() as { total?: unknown; notices?: unknown }
    if (typeof data.total !== 'number' || !Array.isArray(data.notices)) return { kind: 'unavailable' }
    return { kind: 'results', total: data.total, notices: data.notices as NoticeSummary[] }
  } catch {
    return { kind: 'unavailable' }
  }
}

export type NoticeResult = { kind: 'found'; notice: NoticeDetails } | { kind: 'not-found' } | { kind: 'unavailable' }

export async function getNotice(id: string, signal: AbortSignal): Promise<NoticeResult> {
  if (!/^\d+$/.test(id)) return { kind: 'not-found' }
  try {
    const response = await getJson(`/api/public/notices/${id}`, signal)
    if (response.status === 404) return { kind: 'not-found' }
    if (!response.ok) return { kind: 'unavailable' }
    return { kind: 'found', notice: await response.json() as NoticeDetails }
  } catch {
    return { kind: 'unavailable' }
  }
}

/** "1948 – 2026", or "2026" when the birth year is unknown. */
export function lifeYears(notice: Pick<NoticeSummary, 'birthYear' | 'deathDate'>) {
  const died = notice.deathDate.slice(0, 4)
  return notice.birthYear ? `${notice.birthYear} – ${died}` : died
}

/** "October 21, 2026" from an ISO date, without time-zone shifts. */
export function longDate(isoDate: string) {
  const [year, month, day] = isoDate.split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day))
    .toLocaleDateString('en-CA', { year: 'numeric', month: 'long', day: 'numeric', timeZone: 'UTC' })
}

export type MatchAttribute = 'NAME' | 'BIRTH_YEAR' | 'CITY'
export type ClientMatch = {
  client: { id: string; fullName: string; birthYear: number | null; city: string | null }
  notice: NoticeSummary
  noticeSource: 'DEVELOPMENT_FIXTURE' | 'STORED_NOTICE'
  status: 'POTENTIAL_MATCH' | 'AMBIGUOUS' | 'CONFLICTING_INFORMATION'
  matchingAttributes: MatchAttribute[]
  conflictingAttributes: MatchAttribute[]
}
export type ClientMatchResult =
  | { kind: 'results'; total: number; noticesSearched: number; noticeTotal: number; matches: ClientMatch[]; conflicts: ClientMatch[] }
  | { kind: 'invalid'; message: string }
  | { kind: 'denied' }
  | { kind: 'unavailable' }

export async function searchClientMatches(name: string, signal: AbortSignal, getAccessToken?: GetAccessToken): Promise<ClientMatchResult> {
  try {
    const token = getAccessToken ? await getAccessToken().catch(() => undefined) : undefined
    if (getAccessToken && !token) return { kind: 'denied' }
    if (signal.aborted) return { kind: 'unavailable' }
    const response = await getJson(`/api/client-matches?name=${encodeURIComponent(name)}`, signal, token)
    if (response.status === 401 || response.status === 403) return { kind: 'denied' }
    if (response.status === 400) {
      const problem = await response.json() as { detail?: string }
      return { kind: 'invalid', message: typeof problem.detail === 'string' ? problem.detail : TOO_SHORT_MESSAGE }
    }
    if (!response.ok) return { kind: 'unavailable' }
    const data = await response.json() as Omit<Extract<ClientMatchResult, { kind: 'results' }>, 'kind'> & { syntheticClients?: boolean }
    if (data.syntheticClients !== true || typeof data.total !== 'number' || !Array.isArray(data.matches) || !Array.isArray(data.conflicts)) return { kind: 'unavailable' }
    return { ...data, kind: 'results' }
  } catch {
    return { kind: 'unavailable' }
  }
}
