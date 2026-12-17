import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import { database, employeeOrigin, quoted, sql } from './stack'

// NTF-40 (US-03.3): close an NTF-46 case as death confirmed, signed in as an employee.
// Each test opens its own case on the fictional dev notice 2, with a fresh client record, so the
// desktop and mobile runs never share one. NTF-47 is not merged, so evidence is added in the database.
const notice = 'https://example.com/notify-dev/notices/2'

function openCase(evidenceItems: number) {
  const id = randomUUID()
  const clientId = randomUUID()
  const noticeId = sql(`SELECT id FROM obituary_notice WHERE source_url=${quoted(notice)};`)
  expect(noticeId).toMatch(/^\d+$/)
  // Case numbers far above the dev samples (1042-1044), different for every case.
  const caseNumber = 400000 + Number.parseInt(id.slice(0, 7), 16)
  sql(`INSERT INTO client_record(id, policy_number, full_name, birth_date, city, policy_status)
    VALUES (${quoted(clientId)}, ${quoted(`L-E2E-${id.slice(0, 8)}`)}, 'Chantal Tremblay', '1955-05-08',
      'Québec', 'ACTIVE');
    INSERT INTO candidate_match(id, case_number, obituary_notice_id, client_record_id, score, status, created_at)
    VALUES (${quoted(id)}, ${caseNumber}, ${noticeId}, ${quoted(clientId)}, 96, 'PENDING', now());`)
  for (let i = 0; i < evidenceItems; i++) {
    sql(`INSERT INTO evidence_check(candidate_match_id, kind, content, added_by, added_at)
      VALUES (${quoted(id)}, 'LINK', 'https://example.com/evidence/${i}', 'E2E Employee', now());`)
  }
  return { id, clientId, caseNumber }
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
})

test('NTF-40 Scenario 1: closing with evidence confirms the death', async ({ page }, testInfo) => {
  const { id, clientId, caseNumber } = openCase(1)
  // Start where an employee does: the NTF-46 Assess match page of the case.
  await page.goto(`${employeeOrigin}/investigations/matches/${id}`)
  await page.getByRole('link', { name: 'Close case' }).click()
  await expect(page).toHaveURL(`${employeeOrigin}/investigations/${id}`)
  await expect(page.getByRole('region', { name: 'Case details' }).getByText(`#${caseNumber}`)).toBeVisible()
  await expect(page.getByText('In review')).toBeVisible()

  await page.getByLabel('Death confirmed').check()
  await page.getByLabel('Closing note').fill('Obituary and funeral home confirm it.')
  await page.getByRole('button', { name: 'Close case' }).click()

  await expect(page.getByText('This investigation is closed as death confirmed.')).toBeVisible()
  await expect(page.getByText('Closed', { exact: true })).toBeVisible()
  await expect(page.getByText('Confirmed deceased')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Close case' })).toHaveCount(0)

  expect(sql(`SELECT status || ',' || outcome || ',' || closed_by FROM review_record
    WHERE candidate_match_id = ${quoted(id)};`)).toBe('CLOSED,DEATH_CONFIRMED,E2E Employee')
  // The client record gets the date of death the notice reports.
  expect(sql(`SELECT date_of_death FROM client_record WHERE id = ${quoted(clientId)};`))
    .toBe(sql(`SELECT death_date FROM obituary_notice WHERE source_url = ${quoted(notice)};`))

  // The closed case stays closed after a reload (Spring Boot serves the deep link).
  await page.reload()
  await expect(page.getByText('This investigation is closed as death confirmed.')).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('close-case-confirmed.png'), fullPage: true })
})

test('NTF-40 Scenario 2: closing without evidence keeps the case open', async ({ page }, testInfo) => {
  const { id, clientId, caseNumber } = openCase(0)
  await page.goto(`${employeeOrigin}/investigations/${id}`)
  await expect(page.getByRole('region', { name: 'Case details' }).getByText(`#${caseNumber}`)).toBeVisible()
  await expect(page.getByText('This case has no evidence yet. Add evidence before confirming a death.')).toBeVisible()

  await page.getByLabel('Death confirmed').check()
  await page.getByLabel('Closing note').fill('The obituary matches.')
  await page.getByRole('button', { name: 'Close case' }).click()

  await expect(page.getByRole('alert'))
    .toHaveText('Add evidence to this investigation before closing it as death confirmed.')
  await expect(page.getByText('In review')).toBeVisible()
  await expect(page.getByLabel('Closing note')).toHaveValue('The obituary matches.')

  expect(sql(`SELECT count(*) FROM review_record WHERE candidate_match_id = ${quoted(id)};`)).toBe('0')
  expect(sql(`SELECT coalesce(date_of_death::text, 'none') FROM client_record WHERE id = ${quoted(clientId)};`))
    .toBe('none')
  await page.screenshot({ path: testInfo.outputPath('close-case-no-evidence.png'), fullPage: true })
})
