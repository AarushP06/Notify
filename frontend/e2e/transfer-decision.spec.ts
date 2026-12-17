import { randomUUID } from 'node:crypto'
import { expect, test, type Page } from '@playwright/test'
import { caseNumberFor, database, employeeOrigin, managerOrigin, quoted, sql } from './stack'

// NTF-33 (US-04.2): a manager approves or rejects a transfer package (NTF-38), the employee who prepared
// it is notified, and a rejection reopens the investigation with the reason. Real pages, API and PostgreSQL.
// managerOrigin and employeeOrigin are app containers signed in as "E2E Manager" and "E2E Employee".
// Each test opens its own case on the fictional dev notice 2, so desktop and mobile runs never share one.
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
  return { id, caseNumber, clientId }
}

/** The employee closes the case as death confirmed (NTF-40) and prepares the package (NTF-38), via the API. */
async function pendingTransfer(page: Page) {
  const opened = openCase()
  const closed = await page.request.post(`${employeeOrigin}/api/investigations/${opened.id}/close`, {
    data: { outcome: 'DEATH_CONFIRMED', closingNote: 'Obituary and funeral home confirm it.' },
  })
  expect(closed.status()).toBe(200)
  const prepared = await page.request.post(`${employeeOrigin}/api/investigations/${opened.id}/transfer`)
  expect(prepared.status()).toBe(201)
  return { ...opened, transferId: (await prepared.json()).id as number }
}

function transfer(id: number) {
  return JSON.parse(sql(`SELECT row_to_json(t) FROM (SELECT status, decided_by, decision_reason
    FROM transfer_package WHERE id = ${id}) t;`))
}

function card(page: Page, caseNumber: number) {
  return page.getByRole('article', { name: `Case #${caseNumber} · Chantal Tremblay` })
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
})

test('NTF-33 Scenario 1: the manager approves and the employee is notified', async ({ page }, testInfo) => {
  const { id, caseNumber, transferId } = await pendingTransfer(page)

  await page.goto(`${managerOrigin}/transfers`)
  const review = card(page, caseNumber)
  await expect(review.getByText('Waiting for review')).toBeVisible()
  await review.screenshot({ path: testInfo.outputPath('transfer-waiting-for-review.png') })
  const approved = page.waitForResponse(`${managerOrigin}/api/transfers/${transferId}/approve`)
  await review.getByRole('button', { name: 'Approve' }).click()
  expect((await approved).status()).toBe(200)
  await expect(review.getByText(/^Approved by E2E Manager on /)).toBeVisible()
  await expect(review.getByRole('button')).toHaveCount(0)
  expect(transfer(transferId)).toMatchObject({ status: 'APPROVED', decided_by: 'E2E Manager' })
  await review.screenshot({ path: testInfo.outputPath('transfer-approved.png') })

  // The employee who prepared it sees it on their home page, and the case says so.
  await page.goto(`${employeeOrigin}/`)
  const message = page.getByText(`Your transfer for case #${caseNumber} (Chantal Tremblay) was approved by a manager.`)
  await expect(message).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('employee-notification.png'), fullPage: true })
  await message.locator('xpath=ancestor::li').getByRole('link', { name: 'Open the case' }).click()
  await expect(page).toHaveURL(`${employeeOrigin}/investigations/${id}`)
  await expect(page.getByText(/^Transfer approved by E2E Manager on /)).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})

test('NTF-33 Scenario 2: a rejection reopens the investigation with the reason attached', async ({ page }, testInfo) => {
  const { id, caseNumber, clientId, transferId } = await pendingTransfer(page)
  const reason = `The birth year in the notice does not match the policy (${id.slice(0, 8)}).`

  await page.goto(`${managerOrigin}/transfers`)
  const review = card(page, caseNumber)
  await review.getByRole('button', { name: 'Reject' }).click()
  // No reason, no rejection.
  await review.getByRole('button', { name: 'Confirm rejection' }).click()
  await expect(review.getByRole('alert')).toHaveText('Give a reason for rejecting this transfer.')
  await review.getByLabel('Reason for rejecting').fill(reason)
  await review.screenshot({ path: testInfo.outputPath('transfer-reject-reason.png') })
  const rejected = page.waitForResponse(`${managerOrigin}/api/transfers/${transferId}/reject`)
  await review.getByRole('button', { name: 'Confirm rejection' }).click()
  expect((await rejected).status()).toBe(200)
  await expect(review.getByText(`Rejected by E2E Manager on`, { exact: false })).toContainText(reason)
  expect(transfer(transferId)).toMatchObject({ status: 'REJECTED', decided_by: 'E2E Manager', decision_reason: reason })

  // The investigation is open again: no longer death confirmed, and the client is not marked deceased.
  expect(sql(`SELECT status FROM review_record WHERE candidate_match_id = ${quoted(id)};`)).toBe('IN_REVIEW')
  expect(sql(`SELECT coalesce(date_of_death::text, 'none') FROM client_record WHERE id = ${quoted(clientId)};`))
    .toBe('none')

  // The employee is told why, and the reason is on the case page and in its history.
  await page.goto(`${employeeOrigin}/`)
  await expect(page.getByText(new RegExp(`^Your transfer for case #${caseNumber} \\(Chantal Tremblay\\) was rejected by a manager: `)))
    .toContainText(reason)
  await page.goto(`${employeeOrigin}/investigations/${id}`)
  await expect(page.getByText('In review')).toBeVisible()
  const box = page.locator('.investigation-rejected')
  await expect(box).toContainText('Transfer rejected by E2E Manager on')
  await expect(box).toContainText(reason)
  await expect(page.getByText('Transfer rejected: investigation reopened')).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('transfer-rejected-case.png'), fullPage: true })

  // Once the case is closed again, a new package can be prepared.
  const closed = await page.request.post(`${employeeOrigin}/api/investigations/${id}/close`, {
    data: { outcome: 'DEATH_CONFIRMED', closingNote: 'Birth year checked with the funeral home.' },
  })
  expect(closed.status()).toBe(200)
  await page.reload()
  await page.getByRole('button', { name: 'Prepare transfer' }).click()
  await expect(page.getByText(/^Transfer package sent to a manager for review on /)).toBeVisible()
  expect(sql(`SELECT string_agg(status, ',' ORDER BY id) FROM transfer_package
    WHERE candidate_match_id = ${quoted(id)};`)).toBe('REJECTED,PENDING_APPROVAL')
})

test('NTF-33 Scenario 3: an employee cannot approve or reject a transfer', async ({ page }) => {
  const { transferId } = await pendingTransfer(page)

  const approve = await page.request.post(`${employeeOrigin}/api/transfers/${transferId}/approve`)
  expect(approve.status()).toBe(403)
  const reject = await page.request.post(`${employeeOrigin}/api/transfers/${transferId}/reject`, {
    data: { reason: 'Not allowed.' },
  })
  expect(reject.status()).toBe(403)
  expect(transfer(transferId)).toMatchObject({ status: 'PENDING_APPROVAL', decided_by: null })

  await page.goto(`${employeeOrigin}/transfers`)
  await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible()
})
