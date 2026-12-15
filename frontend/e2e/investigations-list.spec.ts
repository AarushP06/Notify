import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { database, employeeOrigin, managerOrigin, quoted, sql } from './stack'

// The Investigations list: open cases from /investigations instead of typing their address.
// Each test makes its own cases on the fictional dev notice 2, with fresh client records, so the desktop
// and mobile runs never share one. Other suites add cases too, so rows are found by their case number.
const notice = 'https://example.com/notify-dev/notices/2'

function openCase(name: string, status: 'PENDING' | 'CONFIRMED' | 'DISMISSED', createdAt: string) {
  const id = randomUUID()
  const clientId = randomUUID()
  const noticeId = sql(`SELECT id FROM obituary_notice WHERE source_url=${quoted(notice)};`)
  expect(noticeId).toMatch(/^\d+$/)
  // Case numbers far above the dev samples (1042-1044), different for every case.
  const caseNumber = 500000 + Number.parseInt(id.slice(0, 7), 16)
  sql(`INSERT INTO client_record(id, policy_number, full_name, birth_date, city, policy_status)
    VALUES (${quoted(clientId)}, ${quoted(`L-E2E-${id.slice(0, 8)}`)}, ${quoted(name)}, '1955-05-08', 'Québec', 'ACTIVE');
    INSERT INTO candidate_match(id, case_number, obituary_notice_id, client_record_id, score, status, created_at)
    VALUES (${quoted(id)}, ${caseNumber}, ${noticeId}, ${quoted(clientId)}, 87, ${quoted(status)}, ${createdAt});`)
  return { id, caseNumber, policy: `L-E2E-${id.slice(0, 8)}` }
}

function row(page: Page, caseNumber: number) {
  return page.getByRole('row').filter({ has: page.getByRole('cell', { name: `#${caseNumber}`, exact: true }) })
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
})

test('Scenarios 1 and 2: cases are listed newest first and open from their row', async ({ page }) => {
  // Created in the future, so both rows stay near the top whatever other suites add meanwhile.
  const older = openCase('Older E2E Client', 'PENDING', "now() + interval '1 day'")
  const newer = openCase('Newer E2E Client', 'PENDING', "now() + interval '2 days'")

  await page.goto(employeeOrigin)
  await page.getByRole('navigation').getByRole('link', { name: 'Investigations' }).click()
  await expect(page).toHaveURL(`${employeeOrigin}/investigations`)
  await expect(page.getByRole('table', { name: 'Investigation cases' })).toBeVisible()

  const numbers = await page.getByRole('row').locator('td:first-child').allTextContents()
  expect(numbers.indexOf(`#${newer.caseNumber}`)).toBeLessThan(numbers.indexOf(`#${older.caseNumber}`))
  const first = row(page, older.caseNumber)
  await expect(first.getByText('Older E2E Client')).toBeVisible()
  await expect(first.getByText(`Policy ${older.policy}`)).toBeVisible()
  await expect(first.getByText('87%')).toBeVisible()
  await expect(first.getByText('Pending')).toBeVisible()
  await expect(first.getByText('Open', { exact: true })).toBeVisible()

  await first.getByRole('link', { name: `Assess match for case ${older.caseNumber}` }).click()
  await expect(page).toHaveURL(`${employeeOrigin}/investigations/matches/${older.id}`)
  await expect(page.getByRole('heading', { name: 'Assess match' })).toBeVisible()

  await page.goBack()
  await row(page, older.caseNumber).getByRole('link', { name: `Open case ${older.caseNumber}` }).click()
  await expect(page).toHaveURL(`${employeeOrigin}/investigations/${older.id}`)
  await expect(page.getByRole('region', { name: 'Case details' }).getByText(`#${older.caseNumber}`)).toBeVisible()
})

test('Scenario 3: final matches can be viewed but are not offered for a new decision', async ({ page }) => {
  const dismissed = openCase('Dismissed E2E Client', 'DISMISSED', "now() + interval '1 day'")
  const confirmed = openCase('Confirmed E2E Client', 'CONFIRMED', "now() + interval '1 day'")

  // A manager sees the same list (deep link: Spring Boot serves /investigations too).
  await page.goto(`${managerOrigin}/investigations`)
  for (const [created, label] of [[dismissed, 'Dismissed'], [confirmed, 'Confirmed']] as const) {
    const line = row(page, created.caseNumber)
    await expect(line.getByText(label, { exact: true })).toBeVisible()
    await expect(line.getByRole('link', { name: /^Assess match/ })).toHaveCount(0)
    await expect(line.getByRole('link', { name: `View match for case ${created.caseNumber}` }))
      .toHaveAttribute('href', `/investigations/matches/${created.id}`)
  }
})

test('Scenarios 4 and 5: an empty list and a failed load explain themselves', async ({ page }) => {
  // The shared stack is never empty and never down, so this test answers the list request itself.
  let calls = 0
  await page.route('**/api/investigations', async (route) => {
    calls += 1
    if (calls === 1) await route.fulfill({ status: 503, body: '' })
    else await route.fulfill({ status: 200, contentType: 'application/json', body: '[]' })
  })

  await page.goto(`${employeeOrigin}/investigations`)
  await expect(page.getByRole('alert')).toContainText('The investigations could not be loaded.')
  await page.getByRole('button', { name: 'Try again' }).click()
  await expect(page.getByText(/There are no investigation cases yet/)).toBeVisible()
  await expect(page.getByRole('table')).toHaveCount(0)
  expect(calls).toBe(2)
})
