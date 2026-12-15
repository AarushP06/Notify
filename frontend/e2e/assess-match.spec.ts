import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { caseNumberFor, clientOrigin, employeeOrigin, managerOrigin, quoted, sql } from './stack'

const reviewId = '00000000-0000-0000-0000-000000004611'
const strongId = '00000000-0000-0000-0000-000000004612'
const weakId = '00000000-0000-0000-0000-000000004613'

function weakCandidate() {
  const id = randomUUID()
  const clientId = randomUUID()
  const noticeId = sql("SELECT id FROM obituary_notice WHERE source_url='https://example.com/notify-dev/notices/10';")
  expect(noticeId).toMatch(/^\d+$/)
  sql(`INSERT INTO client_record(id, policy_number, full_name, birth_date, city, policy_status)
    VALUES (${quoted(clientId)}, ${quoted(`L-E2E-${id.slice(0, 8)}`)}, 'Lucien Gagnon',
      '1944-06-02', 'Montréal', 'LAPSED');
    INSERT INTO candidate_match(id, case_number, obituary_notice_id, client_record_id, score, status, created_at)
    VALUES (${quoted(id)}, ${caseNumberFor(id)}, ${noticeId}, ${quoted(clientId)}, 41, 'PENDING', now());`)
  return id
}

function strongCandidate() {
  const id = randomUUID()
  const clientId = randomUUID()
  const noticeId = sql("SELECT id FROM obituary_notice WHERE source_url='https://example.com/notify-dev/notices/2';")
  expect(noticeId).toMatch(/^\d+$/)
  sql(`INSERT INTO client_record(id, policy_number, full_name, birth_date, city, spouse_name, policy_status)
    VALUES (${quoted(clientId)}, ${quoted(`L-E2E-${id.slice(0, 8)}`)}, 'Chantal Tremblay',
      '1955-05-08', 'Québec', 'Robert Roy', 'ACTIVE');
    INSERT INTO candidate_match(id, case_number, obituary_notice_id, client_record_id, score, status, created_at)
    VALUES (${quoted(id)}, ${caseNumberFor(id)}, ${noticeId}, ${quoted(clientId)}, 96, 'PENDING', now());`)
  return id
}

async function saveDecision(page: Page, project: string) {
  const save = page.getByRole('button', { name: 'Save decision' })
  // The mobile emulator's pointer hit test can use a stale scroll position on this long page.
  // Keyboard activation also checks that the decision form remains accessible.
  if (project === 'mobile-chromium') await save.press('Enter')
  else await save.click()
}

test('NTF-46: employee compares all sample strengths and sees the weak warning', async ({ page }, testInfo) => {
  await page.goto(`${employeeOrigin}/investigations/matches/${strongId}`)
  await expect(page.getByRole('heading', { name: 'Assess match' })).toBeVisible()
  await expect(page.getByText('96% match confidence')).toBeVisible()
  await expect(page.getByRole('link', { name: 'Investigations' })).toHaveClass(/active/)

  await page.goto(`${employeeOrigin}/investigations/matches/${reviewId}`)
  await expect(page.getByText('Needs review')).toBeVisible()
  await expect(page.getByText(/married surname and a birth surname/)).toBeVisible()
  await expect(page.getByRole('region', { name: 'Client record' })).toContainText('L-48213')
  await expect(page.getByRole('region', { name: 'Obituary notice' })).toContainText('La Presse')

  await page.goto(`${employeeOrigin}/investigations/matches/${weakId}`)
  await expect(page.getByText('41% match confidence')).toBeVisible()
  await expect(page.getByText(/Weak match: 41%/)).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('assess-weak-match.png'), fullPage: true })
})

test('NTF-46: dismissing a weak match saves it and a stale decision shows conflict', async ({ page }, testInfo) => {
  const id = weakCandidate()
  const url = `${employeeOrigin}/investigations/matches/${id}`
  await page.goto(url)
  await page.getByRole('radio', { name: /Different person/ }).check()
  await saveDecision(page, testInfo.project.name)
  await expect(page.getByText('Dismissed')).toBeVisible()
  await expect(page.getByText('Marked as a different person.')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Save decision' })).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('assess-dismissed-match.png'), fullPage: true })

  expect(sql(`SELECT status FROM candidate_match WHERE id=${quoted(id)};`)).toBe('DISMISSED')
  expect(sql(`SELECT count(*) FROM match_decision WHERE candidate_match_id=${quoted(id)};`)).toBe('1')

  const staleId = weakCandidate()
  await page.goto(`${employeeOrigin}/investigations/matches/${staleId}`)
  await expect(page.getByRole('radio', { name: /Same person/ })).toBeVisible()
  // Another employee decides it after this page loaded, leaving this form stale.
  expect((await page.request.post(`${employeeOrigin}/api/matches/${staleId}/decision`, {
    data: { decision: 'DIFFERENT_PERSON' },
  })).status()).toBe(200)
  await page.getByRole('radio', { name: /Same person/ }).check()
  await saveDecision(page, testInfo.project.name)
  await expect(page.getByRole('alert')).toContainText('already been decided')
})

test('NTF-46: manager confirms a match and the saved state survives reload', async ({ page }, testInfo) => {
  const id = strongCandidate()
  await page.goto(`${managerOrigin}/investigations/matches/${id}`)
  await expect(page.getByText('96% match confidence')).toBeVisible()
  await page.getByRole('radio', { name: /Same person/ }).check()
  await saveDecision(page, testInfo.project.name)
  await expect(page.getByText('Confirmed match', { exact: true })).toBeVisible()
  await expect(page.getByText('Marked as the same person.')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Save decision' })).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('assess-confirmed-match.png'), fullPage: true })
  await page.reload()
  await expect(page.getByText('Confirmed match', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Change decision' })).toHaveCount(0)
  expect(sql(`SELECT status || '|' || decided_by FROM candidate_match WHERE id=${quoted(id)};`))
    .toBe('CONFIRMED|E2E Manager')
  expect(sql(`SELECT decision FROM match_decision WHERE candidate_match_id=${quoted(id)};`))
    .toBe('SAME_PERSON')
})

test('NTF-46: Not sure yet leaves review pending and records the reason', async ({ page }, testInfo) => {
  const id = strongCandidate()
  await page.goto(`${employeeOrigin}/investigations/matches/${id}`)
  const notSure = page.getByRole('radio', { name: /Not sure yet/ })
  // The mobile emulator can hit-test against a stale scroll position on this long page.
  // Space activates the native radio through the keyboard without changing what is tested.
  if (testInfo.project.name === 'mobile-chromium') await notSure.press('Space')
  else await notSure.check()
  await page.getByRole('textbox', { name: 'Reason (optional)' }).fill('Need to check the policy file')
  await saveDecision(page, testInfo.project.name)
  await expect(page.getByText('Review pending')).toBeVisible()
  await expect(page.getByText('Marked as not sure yet.')).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('assess-review-pending.png'), fullPage: true })
  await page.reload()
  await expect(page.getByText('Review pending')).toBeVisible()
  const change = page.getByRole('button', { name: 'Change decision' })
  if (testInfo.project.name === 'mobile-chromium') await change.press('Enter')
  else await change.click()
  await expect(page.getByRole('button', { name: 'Save decision' })).toBeDisabled()
  expect(sql(`SELECT status FROM candidate_match WHERE id=${quoted(id)};`)).toBe('PENDING')
  expect(sql(`SELECT decision || '|' || reason FROM match_decision WHERE candidate_match_id=${quoted(id)};`))
    .toBe('NOT_SURE|Need to check the policy file')
})

test('NTF-46: an unknown match shows the 404 page', async ({ page }) => {
  await page.goto(`${employeeOrigin}/investigations/matches/${randomUUID()}`)
  await expect(page.getByRole('heading', { name: "This match doesn't exist" })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Back to investigations' })).toHaveAttribute('href', '/investigations')
})

test('NTF-46: a client cannot open the assess match page', async ({ page }) => {
  await page.goto(`${clientOrigin}/investigations/matches/${reviewId}`)
  await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible()
})
