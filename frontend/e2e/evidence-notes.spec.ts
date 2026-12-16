import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import { caseNumberFor, database, employeeOrigin, quoted, sql } from './stack'

function openCase() {
  const id = randomUUID()
  const clientId = randomUUID()
  const noticeId = sql("SELECT id FROM obituary_notice WHERE source_url='https://example.com/notify-dev/notices/2';")
  const caseNumber = caseNumberFor(id)
  sql(`INSERT INTO client_record(id, policy_number, full_name, birth_date, city, policy_status)
    VALUES (${quoted(clientId)}, ${quoted(`L-E2E-${id.slice(0, 8)}`)}, 'Chantal Tremblay', '1955-05-08',
      'Québec', 'ACTIVE');
    INSERT INTO candidate_match(id, case_number, obituary_notice_id, client_record_id, score, status, created_at)
    VALUES (${quoted(id)}, ${caseNumber}, ${noticeId}, ${quoted(clientId)}, 96, 'PENDING', now());`)
  return { id, noticeId }
}

test.beforeAll(() => { expect(sql('SELECT current_database();')).toBe(database) })

test('NTF-47: a note and notice link appear in history and evidence, then the closed case refuses additions',
  async ({ page }) => {
    const { id, noticeId } = openCase()
    await page.goto(`${employeeOrigin}/investigations/${id}`)
    await expect(page.getByRole('heading', { name: 'Case details' })).toBeVisible()
    await expect(page.getByText('No evidence yet.', { exact: true })).toBeVisible()

    await page.getByRole('button', { name: '+ Add evidence' }).click()
    await page.getByRole('textbox', { name: 'Note', exact: true }).fill('Called the funeral home.\nNotice confirmed.')
    await page.getByRole('button', { name: 'Save', exact: true }).click()
    await expect(page.getByText('Note saved.')).toBeVisible()
    await expect(page.getByText('Called the funeral home.\nNotice confirmed.')).toBeVisible()
    await expect(page.getByRole('region', { name: 'History' }).getByText(/E2E Employee/)).toBeVisible()
    await expect(page.getByText('This case has no evidence yet. Add evidence before confirming a death.')).toHaveCount(0)

    await page.getByRole('button', { name: '+ Add evidence' }).click()
    await page.getByRole('radio', { name: 'Link' }).check()
    await page.getByRole('button', { name: "Link this case's obituary notice" }).click()
    await expect(page.getByRole('textbox', { name: 'Link', exact: true })).toHaveValue(`/notices/${noticeId}`)
    await page.getByRole('button', { name: 'Save', exact: true }).click()
    await expect(page.getByRole('region', { name: 'Evidence' }).getByRole('link', { name: `/notices/${noticeId}` }))
      .toHaveAttribute('href', `/notices/${noticeId}`)
    await expect(page.getByRole('region', { name: 'History' }).getByText('Evidence added')).toBeVisible()
    await page.getByRole('region', { name: 'Evidence' }).getByRole('link', { name: `/notices/${noticeId}` }).click()
    await expect(page).toHaveURL(`${employeeOrigin}/notices/${noticeId}`)
    await page.goBack()
    await expect(page.getByRole('heading', { name: 'Case details' })).toBeVisible()

    await page.getByLabel('Death confirmed').check()
    await page.getByLabel('Closing note').fill('The notice and call confirm the death.')
    await page.getByRole('button', { name: 'Close case' }).click()
    await expect(page.getByText('This case is closed. Evidence and notes can no longer be added.')).toBeVisible()
    await expect(page.getByRole('button', { name: '+ Add evidence' })).toHaveCount(0)
    const refusal = await page.request.post(`${employeeOrigin}/api/investigations/${id}/evidence`, {
      data: { kind: 'NOTE', content: 'Too late' },
    })
    expect(refusal.status()).toBe(409)
    expect(sql(`SELECT count(*) FROM evidence_check WHERE candidate_match_id=${quoted(id)};`)).toBe('2')
  })
