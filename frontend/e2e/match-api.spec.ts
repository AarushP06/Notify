import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import { caseNumberFor, clientOrigin, database, employeeOrigin, managerOrigin, quoted, sql } from './stack'

const reviewId = '00000000-0000-0000-0000-000000004611'
const strongId = '00000000-0000-0000-0000-000000004612'
const weakId = '00000000-0000-0000-0000-000000004613'

type ComparedField = { field: string; result: string; noticeValue: string | null; hint: string | null }
type Match = { id: string; score: number; strength: string; status: string; caseNumber: number;
  decidedBy: string | null; comparedFields: ComparedField[];
  client: { policyNumber: string }; notice: { sourceUrl: string; noticeText: string } }

function field(match: Match, name: string) {
  return match.comparedFields.find((item) => item.field === name)
}

function newCandidate() {
  const id = randomUUID()
  const clientId = randomUUID()
  const policy = `L-E2E-${id.slice(0, 8)}`
  const noticeId = sql("SELECT id FROM obituary_notice WHERE source_url='https://example.com/notify-dev/notices/1';")
  expect(noticeId).toMatch(/^\d+$/)
  sql(`INSERT INTO client_record(id, policy_number, full_name, birth_date, city, spouse_name, policy_status)
    VALUES (${quoted(clientId)}, ${quoted(policy)}, 'Jean Tremblay', '1948-03-12',
      'Laval', 'Louise Tremblay', 'ACTIVE');
    INSERT INTO candidate_match(id, case_number, obituary_notice_id, client_record_id, score, status, created_at)
    VALUES (${quoted(id)}, ${caseNumberFor(id)}, ${noticeId}, ${quoted(clientId)}, 41, 'PENDING', now());`)
  return id
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
  expect(sql(`SELECT count(*) FROM candidate_match WHERE id IN
    (${quoted(reviewId)}, ${quoted(strongId)}, ${quoted(weakId)});`)).toBe('3')
})

test('NTF-46: dev samples expose strong, needs-review and weak comparisons', async ({ request }) => {
  const reviewResponse = await request.get(`${employeeOrigin}/api/matches/${reviewId}`)
  expect(reviewResponse.status()).toBe(200)
  expect(reviewResponse.headers()['cache-control']).toContain('no-store')
  const review = await reviewResponse.json() as Match
  expect(review).toMatchObject({ caseNumber: 1042, score: 94, strength: 'STRONG', status: 'PENDING' })
  expect(review.client.policyNumber).toBe('L-48213')
  expect(review.notice.sourceUrl).toContain('/notify-dev/notices/1')
  expect(review.notice.noticeText).toContain('Jean Tremblay')
  expect(field(review, 'DATE_OF_BIRTH')).toMatchObject({ result: 'AGREES',
    noticeValue: '1948-03-12 (age 78)' })
  expect(field(review, 'SPOUSE')).toMatchObject({ result: 'NEEDS_REVIEW',
    hint: 'a married surname and a birth surname can refer to the same person' })
  expect(field(review, 'DATE_OF_DEATH')?.result).toBe('NO_INFORMATION')

  const strongResponse = await request.get(`${managerOrigin}/api/matches/${strongId}`)
  expect(strongResponse.status()).toBe(200)
  const strong = await strongResponse.json() as Match
  expect(strong).toMatchObject({ score: 96, strength: 'STRONG' })
  expect(field(strong, 'SPOUSE')?.result).toBe('AGREES')

  const weakResponse = await request.get(`${employeeOrigin}/api/matches/${weakId}`)
  expect(weakResponse.status()).toBe(200)
  const weak = await weakResponse.json() as Match
  expect(weak).toMatchObject({ score: 41, strength: 'WEAK', status: 'PENDING' })
  expect(field(weak, 'DATE_OF_BIRTH')?.result).toBe('NO_INFORMATION')
  expect(field(weak, 'CITY')?.result).toBe('NO_INFORMATION')
  expect((await request.get(`${clientOrigin}/api/matches/${weakId}`)).status()).toBe(403)
  expect((await request.get(`${employeeOrigin}/api/matches/${randomUUID()}`)).status()).toBe(404)
})

test('NTF-46: an employee dismisses a match once and history is persisted', async ({ request }) => {
  const id = newCandidate()
  const path = `/api/matches/${id}/decision`
  expect((await request.post(`${clientOrigin}${path}`, { data: { decision: 'DIFFERENT_PERSON' } })).status()).toBe(403)
  const dismissed = await request.post(`${employeeOrigin}${path}`, {
    data: { decision: 'DIFFERENT_PERSON', reason: 'Different record' },
  })
  expect(dismissed.status()).toBe(200)
  expect(await dismissed.json()).toMatchObject({ status: 'DISMISSED',
    decidedBy: 'E2E Employee', decisionReason: 'Different record' })
  expect(sql(`SELECT status FROM candidate_match WHERE id=${quoted(id)};`)).toBe('DISMISSED')
  expect(sql(`SELECT decision || '|' || decided_by || '|' || reason FROM match_decision
    WHERE candidate_match_id=${quoted(id)};`)).toBe('DIFFERENT_PERSON|E2E Employee|Different record')
  expect((await request.post(`${managerOrigin}${path}`, { data: { decision: 'SAME_PERSON' } })).status()).toBe(409)
  expect(sql(`SELECT count(*) FROM match_decision WHERE candidate_match_id=${quoted(id)};`)).toBe('1')
})

test('NTF-46: manager can keep a match pending, then confirm it', async ({ request }) => {
  const id = newCandidate()
  const path = `${managerOrigin}/api/matches/${id}/decision`
  expect((await request.post(path, { data: { decision: 'UNKNOWN' } })).status()).toBe(400)
  expect((await request.post(path, { data: { decision: 'NOT_SURE', reason: 'Need evidence' } })).status()).toBe(200)
  expect(sql(`SELECT status FROM candidate_match WHERE id=${quoted(id)};`)).toBe('PENDING')
  const confirmed = await request.post(path, { data: { decision: 'SAME_PERSON' } })
  expect(confirmed.status()).toBe(200)
  expect(await confirmed.json()).toMatchObject({ status: 'CONFIRMED', decidedBy: 'E2E Manager' })
  expect(sql(`SELECT string_agg(decision, ',' ORDER BY id) FROM match_decision
    WHERE candidate_match_id=${quoted(id)};`)).toBe('NOT_SURE,SAME_PERSON')
})
