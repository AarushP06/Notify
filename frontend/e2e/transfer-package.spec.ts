import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import { caseNumberFor, database, employeeOrigin, managerOrigin, quoted, sql } from './stack'

// NTF-38 (US-04.1): an employee prepares the transfer package of a case closed as death confirmed,
// and a manager sees it on Transfers for review. Real pages, API and PostgreSQL.
// Each test opens its own case on the fictional dev notice 2, with a fresh client record, so the
// desktop and mobile runs never share one. NTF-47 is not merged, so evidence is added in the database.
const notice = 'https://example.com/notify-dev/notices/2'

function openCase() {
  const id = randomUUID()
  const clientId = randomUUID()
  const caseNumber = caseNumberFor(id)
  const noticeId = sql(`SELECT id FROM obituary_notice WHERE source_url=${quoted(notice)};`)
  expect(noticeId).toMatch(/^\d+$/)
  sql(`INSERT INTO client_record(id, policy_number, full_name, birth_date, city, policy_status)
    VALUES (${quoted(clientId)}, ${quoted(`L-E2E-${id.slice(0, 8)}`)}, 'Chantal Tremblay', '1955-05-08',
      'Québec', 'ACTIVE');
    INSERT INTO candidate_match(id, case_number, obituary_notice_id, client_record_id, score, status, created_at)
    VALUES (${quoted(id)}, ${caseNumber}, ${noticeId}, ${quoted(clientId)}, 96, 'PENDING', now());
    INSERT INTO evidence_check(candidate_match_id, kind, content, added_by, added_at)
    VALUES (${quoted(id)}, 'LINK', ${quoted(`https://example.com/evidence/${id}`)}, 'E2E Employee', now());`)
  return { id, caseNumber }
}

function packages(id: string) {
  return sql(`SELECT count(*) FROM transfer_package WHERE candidate_match_id = ${quoted(id)};`)
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
})

test('NTF-38 Scenario 1: the package is prepared and sent to the manager for review', async ({ page }, testInfo) => {
  const { id, caseNumber } = openCase()

  // The employee closes the case as death confirmed (NTF-40) on the case page.
  await page.goto(`${employeeOrigin}/investigations/${id}`)
  await expect(page.getByText('The death must be confirmed before a transfer can be prepared.')).toBeVisible()
  await page.getByLabel('Death confirmed').check()
  await page.getByLabel('Closing note').fill('Obituary and funeral home confirm it.')
  await page.getByRole('button', { name: 'Close case' }).click()
  await expect(page.getByText('This investigation is closed as death confirmed.')).toBeVisible()

  // Then prepares the transfer.
  const prepared = page.waitForResponse((response) =>
    response.url() === `${employeeOrigin}/api/investigations/${id}/transfer` &&
    response.request().method() === 'POST')
  await page.getByRole('button', { name: 'Prepare transfer' }).click()
  expect((await prepared).status()).toBe(201)
  await expect(page.getByText(/^Transfer package sent to a manager for review on /)).toBeVisible()
  await expect(page.getByRole('button', { name: 'Prepare transfer' })).toHaveCount(0)

  // The package holds the client details, the notice and the evidence, waiting for approval.
  const stored = JSON.parse(sql(`SELECT row_to_json(t) FROM (SELECT p.status, p.client_full_name,
      p.client_date_of_death, p.notice_newspaper, p.requested_by, e.content AS evidence
    FROM transfer_package p JOIN transfer_package_evidence e ON e.transfer_package_id = p.id
    WHERE p.candidate_match_id = ${quoted(id)}) t;`))
  expect(stored).toMatchObject({
    status: 'PENDING_APPROVAL', client_full_name: 'Chantal Tremblay', requested_by: 'E2E Employee',
    evidence: `https://example.com/evidence/${id}`,
  })
  expect(stored.client_date_of_death)
    .toBe(sql(`SELECT death_date FROM obituary_notice WHERE source_url = ${quoted(notice)};`))

  // It stays prepared after a reload.
  await page.reload()
  await expect(page.getByText(/^Transfer package sent to a manager for review on /)).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('transfer-prepared.png'), fullPage: true })

  // A manager sees it on Transfers, with what is needed to review it.
  await page.goto(`${managerOrigin}/transfers`)
  const card = page.getByRole('article', { name: `Case #${caseNumber} · Chantal Tremblay` })
  await expect(card).toBeVisible()
  await expect(card.getByText('Waiting for review')).toBeVisible()
  await expect(card.getByText(`L-E2E-${id.slice(0, 8)}`)).toBeVisible()
  await expect(card.getByText(`https://example.com/evidence/${id}`)).toBeVisible()
  await expect(card.getByText(/Prepared by E2E Employee on /)).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await card.screenshot({ path: testInfo.outputPath('transfer-for-review.png') })

  await card.getByRole('link', { name: 'Open the case' }).click()
  await expect(page).toHaveURL(`${managerOrigin}/investigations/${id}`)
  await expect(page.getByText(/^Transfer package sent to a manager for review on /)).toBeVisible()
})

test('NTF-38 Scenario 2: an investigation not confirmed gets no package', async ({ page }, testInfo) => {
  const { id } = openCase()

  await page.goto(`${employeeOrigin}/investigations/${id}`)
  await expect(page.getByText('In review')).toBeVisible()
  await expect(page.getByText('The death must be confirmed before a transfer can be prepared.')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Prepare transfer' })).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('transfer-not-confirmed.png'), fullPage: true })

  // The API refuses it too, whatever the page does.
  const direct = await page.request.post(`${employeeOrigin}/api/investigations/${id}/transfer`)
  expect(direct.status()).toBe(409)
  expect(await direct.json()).toMatchObject({
    code: 'DEATH_NOT_CONFIRMED',
    detail: 'The death must be confirmed before a transfer can be prepared. '
      + 'Close the investigation as death confirmed first.',
  })
  expect(packages(id)).toBe('0')
})

test('NTF-38: only managers see the transfers waiting for review', async ({ page }) => {
  await page.goto(`${employeeOrigin}/transfers`)
  await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible()

  const direct = await page.request.get(`${employeeOrigin}/api/transfers`)
  expect(direct.status()).toBe(403)
})
