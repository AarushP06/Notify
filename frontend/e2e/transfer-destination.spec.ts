import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import { database, managerOrigin, origin, quoted, sql } from './stack'

// NTF-24 US-04.7 Set the transfer destination, on the real page, API and PostgreSQL.
// managerOrigin is an app container signed in as a manager; origin is signed in as a client.

/** A unique synthetic address, so desktop and mobile runs never see each other's rows. */
function uniqueAddress() { return `e2e.${randomUUID().slice(0, 8)}@sunlife.com` }

function rows(address: string) {
  return sql(`SELECT count(*) FROM transfer_destination WHERE address=${quoted(address)};`)
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
})

test('NTF-24: a manager saves a team, method and valid address for future transfers', async ({ page }, testInfo) => {
  const address = uniqueAddress()
  await page.goto(`${managerOrigin}/transfers`)
  await page.getByRole('link', { name: 'Set the transfer destination' }).click()
  await expect(page).toHaveURL(`${managerOrigin}/transfers/destination`)
  await page.reload() // Spring Boot must also serve the deep link.
  await expect(page.getByRole('heading', { name: 'Transfer destination' })).toBeVisible()

  await page.getByLabel('Destination team').selectOption('CLAIMS')
  await page.getByLabel('Delivery method').selectOption('SECURE_EMAIL')
  await page.getByLabel('Delivery address').fill(address)
  const start = Date.now()
  const saved = page.waitForResponse((response) =>
    response.url() === `${managerOrigin}/api/transfer-destinations` && response.request().method() === 'POST')
  await page.getByRole('button', { name: 'Save destination' }).click()

  expect((await saved).status()).toBe(201)
  await expect(page.getByRole('status').filter({ hasText: 'Destination saved' })).toHaveText(
    'Destination saved. Transfers approved from now on go to Claims.')
  const stored = JSON.parse(sql(`SELECT row_to_json(t) FROM (SELECT team, method, saved_by, saved_at
    FROM transfer_destination WHERE address=${quoted(address)}) t;`))
  expect(stored).toMatchObject({ team: 'CLAIMS', method: 'SECURE_EMAIL', saved_by: 'E2E Manager' })
  expect(new Date(stored.saved_at).getTime()).toBeGreaterThanOrEqual(start - 1000)
  expect(new Date(stored.saved_at).getTime()).toBeLessThanOrEqual(Date.now() + 1000)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('destination-saved.png'), fullPage: true })
})

test('NTF-24: an incomplete email is not saved and the message explains the format', async ({ page }, testInfo) => {
  const address = uniqueAddress().replace('.com', '') // e.g. e2e.1a2b3c4d@sunlife
  await page.goto(`${managerOrigin}/transfers/destination`)
  await page.getByLabel('Delivery method').selectOption('SECURE_EMAIL')
  await page.getByLabel('Delivery address').fill(address)
  await page.getByRole('button', { name: 'Save destination' }).click()

  await expect(page.getByText('Enter a full email address, for example name@sunlife.com.')).toBeVisible()
  await expect(page.getByLabel('Delivery address')).toHaveAttribute('aria-invalid', 'true')
  await expect(page.getByLabel('Delivery address')).toHaveValue(address)
  await expect(page.getByText(/Destination saved/)).toHaveCount(0)
  expect(rows(address)).toBe('0')
  // The API refuses it too, whatever the page does.
  const direct = await page.request.post(`${managerOrigin}/api/transfer-destinations`,
    { data: { team: 'CLAIMS', method: 'SECURE_EMAIL', address } })
  expect(direct.status()).toBe(400)
  expect((await direct.json()).fieldErrors.address).toBe('Enter a full email address, for example name@sunlife.com.')
  expect(rows(address)).toBe('0')
  await page.screenshot({ path: testInfo.outputPath('incomplete-email.png'), fullPage: true })
})

test('NTF-24: only a manager can change the destination', async ({ page }) => {
  const address = uniqueAddress()
  // Signed in as a client: the API refuses the change and nothing is stored.
  const refused = await page.request.post(`${origin}/api/transfer-destinations`,
    { data: { team: 'CLAIMS', method: 'SECURE_EMAIL', address } })
  expect(refused.status()).toBe(403)
  expect(rows(address)).toBe('0')
  // And the page never shows a client the destination form.
  await page.goto(`${origin}/transfers/destination`)
  await expect(page.getByRole('heading', { name: 'Transfer destination' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Save destination' })).toHaveCount(0)
})
