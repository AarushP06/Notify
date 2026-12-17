import { randomUUID } from 'node:crypto'
import { test, expect } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'
import { caseNumberFor, employeeOrigin, origin, quoted, sql } from './stack.ts'

// Isolated PostgreSQL fixtures, no intercepted report responses and no production seed data.
test('NTF-37: report lists persisted sources and notices with the generated dates', async ({ page }, info) => {
  const month = info.project.name === 'desktop-chromium' ? '01' : '02'
  const day = `2035-${month}-11`
  const source = `Synthetic report index ${info.project.name}`
  const name = `Fictional Report ${info.project.name}`
  const id = sql(`INSERT INTO notice_search_execution (performed_by, executed_at, source, total_found)
    VALUES ('E2E Employee', '${day}T17:00:00Z', ${quoted(source)}, 1) RETURNING id;`).split('\n')[0].trim()
  sql(`INSERT INTO notice_search_result (search_id, notice_id, full_name, newspaper, published_on)
    VALUES (${id}, 37001, ${quoted(name)}, 'Synthetic publisher', '${day}');
    INSERT INTO notice_search_execution (performed_by, executed_at, source, total_found)
    VALUES ('E2E Employee', '2034-01-01T12:00:00Z', 'Outside report period', 0),
           ('Another employee', '${day}T12:00:00Z', 'Another employee source', 0);`)
  const client = randomUUID()
  const match = randomUUID()
  const notice = sql(`INSERT INTO obituary_notice (full_name, death_date, newspaper, published_on, notice_text, source_url, collected_at)
    VALUES (${quoted(name)}, '${day}', 'Synthetic publisher', '${day}', 'Fictional report notice',
      ${quoted(`https://example.com/ntf37/${match}`)}, '${day}T12:00:00Z') RETURNING id;`).split('\n')[0].trim()
  sql(`UPDATE notice_search_result SET notice_id = ${notice} WHERE search_id = ${id};
    INSERT INTO client_record (id, policy_number, full_name, birth_date, city, policy_status)
      VALUES (${quoted(client)}, ${quoted(`NTF37-${client.slice(0, 8)}`)}, 'Fictional client', '1950-01-01', 'Sample city', 'ACTIVE');
    INSERT INTO candidate_match (id, case_number, obituary_notice_id, client_record_id, score, status, created_at)
      VALUES (${quoted(match)}, ${caseNumberFor(match)}, ${notice}, ${quoted(client)}, 90, 'PENDING', '${day}T12:00:00Z');
    INSERT INTO match_decision (candidate_match_id, decision, decided_at, decided_by) VALUES
      (${quoted(match)}, 'NOT_SURE', '${day}T05:00:00Z', 'E2E Employee'),
      (${quoted(match)}, 'NOT_SURE', '${day}T23:00:00Z', 'E2E Employee'),
      (${quoted(match)}, 'NOT_SURE', '${day}T04:59:59Z', 'E2E Employee'),
      (${quoted(match)}, 'NOT_SURE', '2035-${month}-12T05:00:00Z', 'E2E Employee'),
      (${quoted(match)}, 'NOT_SURE', '${day}T12:00:00Z', 'Another employee');`)
  const snapshot = () => sql(`SELECT row_to_json(s) FROM notice_search_execution s WHERE id = ${id};
    SELECT row_to_json(r) FROM notice_search_result r WHERE search_id = ${id} ORDER BY notice_id;
    SELECT row_to_json(d) FROM match_decision d WHERE candidate_match_id = ${quoted(match)} ORDER BY id;`)
  const before = snapshot()
  await page.goto(`${employeeOrigin}/`)
  await page.getByRole('link', { name: 'Reports', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Search report', exact: true })).toBeVisible()
  await page.getByLabel('Start date').fill(day)
  await page.getByLabel('End date').fill(day)
  await capture(page, info.project.name, '01-selected-dates')
  const reply = page.waitForResponse(r => r.url().includes('/api/reports/search?'))
  await page.getByRole('button', { name: 'Generate report' }).click()
  const api = await reply
  expect(api.status()).toBe(200)
  const body = await api.json()
  expect(body).toMatchObject({ startDate: day, endDate: day, hasSearches: true, reviewsAvailable: true })
  expect(body.searches).toHaveLength(1)
  expect(body.sourcesSearched).toMatchObject([{ name: source, searchId: Number(id) }])
  expect(body.noticesFound).toMatchObject([{ fullName: name, noticeId: Number(notice) }])
  expect(body.matchesReviewed).toHaveLength(2)
  expect(body.matchesReviewed).toMatchObject([
    { matchReference: match, syntheticClientReference: client, outcome: 'NOT_SURE' },
    { matchReference: match, syntheticClientReference: client, outcome: 'NOT_SURE' },
  ])
  expect(new Set(body.matchesReviewed.map((r: { reviewReference: string }) => r.reviewReference)).size).toBe(2)
  const report = page.getByRole('article', { name: 'Generated search report' })
  await expect(report.getByText(`Selected date range: ${day} to ${day}`, { exact: false })).toBeVisible()
  await expect(report.getByText(source, { exact: true })).toBeVisible()
  await expect(report.getByText(name, { exact: true })).toBeVisible()
  await expect(report.getByRole('heading', { name: 'Matches reviewed' })).toBeVisible()
  await expect(report.getByRole('region', { name: 'Matches reviewed' }).getByRole('listitem')).toHaveCount(2)
  await expect(report.getByRole('region', { name: 'Matches reviewed' }).getByText(match, { exact: true })).toHaveCount(2)
  await expect(report.getByText('Outside report period')).toHaveCount(0)
  await expect(report.getByText('Another employee source')).toHaveCount(0)
  expect(snapshot()).toBe(before)
  await capture(page, info.project.name, '02-recorded-search-report')
  await page.getByLabel('Start date').fill('2036-01-01')
  await expect(report.getByText(`Selected date range: ${day} to ${day}`, { exact: false })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('heading', { name: 'Search report', exact: true })).toBeVisible()
})

test('NTF-37: empty period displays an empty report and explanatory message', async ({ page }, info) => {
  await page.goto(`${employeeOrigin}/reports`)
  await page.getByLabel('Start date').fill('1901-01-01')
  await page.getByLabel('End date').fill('1901-01-02')
  const reply = page.waitForResponse(r => r.url().includes('/api/reports/search?'))
  await page.getByRole('button', { name: 'Generate report' }).click()
  const api = await reply
  expect(api.status()).toBe(200)
  expect(await api.json()).toMatchObject({ startDate: '1901-01-01', endDate: '1901-01-02', hasSearches: false,
    searches: [], sourcesSearched: [], noticesFound: [], matchesReviewed: [] })
  await expect(page.getByText(/Selected date range: 1901-01-01 to 1901-01-02/)).toBeVisible()
  await expect(page.getByText('No obituary searches were run during the selected date range.')).toBeVisible()
  await expect(page.getByText('No sources searched.')).toBeVisible()
  await expect(page.getByText('No notices found.')).toBeVisible()
  await expect(page.getByText('No matches reviewed.')).toBeVisible()
  await expect(page.getByText(/Fictional Report/)).toHaveCount(0)
  await capture(page, info.project.name, '03-empty-report')
})

test('NTF-37: reversed dates show validation without requesting a report', async ({ page }, info) => {
  let requests = 0
  page.on('request', r => { if (r.url().includes('/api/reports/search?')) requests++ })
  await page.goto(`${employeeOrigin}/reports`)
  await page.getByLabel('Start date').fill('2026-12-14')
  await page.getByLabel('End date').fill('2026-12-11')
  await page.getByRole('button', { name: 'Generate report' }).click()
  await expect(page.getByRole('alert')).toContainText('start date must be on or before the end date')
  expect(requests).toBe(0)
  await capture(page, info.project.name, '04-invalid-dates')
})

test('NTF-37: client cannot access the report API or staff form', async ({ page }) => {
  const response = await page.request.get(`${origin}/api/reports/search?startDate=2026-12-11&endDate=2026-12-11`)
  expect(response.status()).toBe(403)
  await page.goto(`${origin}/reports`)
  await expect(page).toHaveURL(`${origin}/`)
  await expect(page.getByLabel('Start date')).toHaveCount(0)
})

test('NTF-37: real employee search records returned notices and a zero-result search', async ({ page }, info) => {
  const suffix = info.project.name === 'desktop-chromium' ? 'Desktop' : 'Mobile'
  const name = `Fictional ReportTracking ${suffix}`
  sql(`INSERT INTO obituary_notice (full_name, death_date, newspaper, published_on, notice_text, source_url, collected_at)
    VALUES (${quoted(name)}, '2026-12-10', 'Synthetic publisher', '2026-12-11', 'Fictional obituary',
    'https://example.com/ntf37/${suffix}', '2026-12-11T12:00:00Z');`)
  const response = await page.request.get(`${employeeOrigin}/api/public/notices?name=${encodeURIComponent(name)}`)
  expect(response.status()).toBe(200)
  expect((await response.json()).total).toBe(1)
  const zero = await page.request.get(`${employeeOrigin}/api/public/notices?name=NoSuchNotice${suffix}`)
  expect((await zero.json()).total).toBe(0)
  expect(Number(sql(`SELECT count(*) FROM notice_search_result WHERE full_name = ${quoted(name)}`))).toBe(1)
  expect(Number(sql(`SELECT count(*) FROM notice_search_execution WHERE performed_by = 'E2E Employee' AND total_found = 0`))).toBeGreaterThan(0)
})

async function capture(page: import('@playwright/test').Page, project: string, state: string) {
  if (!process.env.E2E_EVIDENCE_DIR) return
  await mkdir(process.env.E2E_EVIDENCE_DIR, { recursive: true })
  await page.screenshot({ path: join(process.env.E2E_EVIDENCE_DIR, `${project}-${state}.png`), fullPage: true })
}
