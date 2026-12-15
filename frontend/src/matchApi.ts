import type { GetAccessToken } from './auth'

export type MatchDecision = 'SAME_PERSON' | 'DIFFERENT_PERSON' | 'NOT_SURE'
export type MatchStatus = 'PENDING' | 'CONFIRMED' | 'DISMISSED'
export type ComparisonResult = 'AGREES' | 'DIFFERS' | 'NEEDS_REVIEW' | 'NO_INFORMATION'
export type ComparedField = {
  field: 'FULL_NAME' | 'DATE_OF_BIRTH' | 'CITY' | 'SPOUSE' | 'DATE_OF_DEATH'
  clientValue: string | null
  noticeValue: string | null
  result: ComparisonResult
  hint: string | null
}
export type CandidateMatch = {
  id: string
  caseNumber: number
  score: number
  strength: 'STRONG' | 'POSSIBLE' | 'WEAK'
  status: MatchStatus
  decidedAt: string | null
  decidedBy: string | null
  decidedByName: string | null
  decisionReason: string | null
  client: { policyNumber: string; policyStatus: 'ACTIVE' | 'LAPSED' }
  notice: { id: number; newspaper: string; publishedOn: string; sourceUrl: string | null; noticeText: string }
  comparedFields: ComparedField[]
}

export type MatchResult =
  | { kind: 'found'; match: CandidateMatch }
  | { kind: 'not-found' }
  | { kind: 'conflict' }
  | { kind: 'invalid' }
  | { kind: 'unavailable' }

async function call(url: string, getAccessToken: GetAccessToken | undefined, init: RequestInit = {}) {
  const token = getAccessToken ? await getAccessToken() : undefined
  const headers = new Headers(init.headers)
  headers.set('Accept', 'application/json')
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (init.body) headers.set('Content-Type', 'application/json')
  return fetch(url, { ...init, headers, cache: 'no-store' })
}

async function result(response: Response): Promise<MatchResult> {
  if (response.status === 404) return { kind: 'not-found' }
  if (response.status === 409) return { kind: 'conflict' }
  if (response.status === 400) return { kind: 'invalid' }
  if (!response.ok) return { kind: 'unavailable' }
  try {
    return { kind: 'found', match: await response.json() as CandidateMatch }
  } catch {
    return { kind: 'unavailable' }
  }
}

export async function getMatch(id: string, getAccessToken?: GetAccessToken, signal?: AbortSignal): Promise<MatchResult> {
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)) {
    return { kind: 'not-found' }
  }
  try {
    return await result(await call(`/api/matches/${id}`, getAccessToken, { signal }))
  } catch {
    return { kind: 'unavailable' }
  }
}

export async function decideMatch(id: string, decision: MatchDecision, reason: string,
                                  getAccessToken?: GetAccessToken): Promise<MatchResult> {
  try {
    return await result(await call(`/api/matches/${id}/decision`, getAccessToken, {
      method: 'POST', body: JSON.stringify({ decision, reason: reason.trim() || null }),
    }))
  } catch {
    return { kind: 'unavailable' }
  }
}
