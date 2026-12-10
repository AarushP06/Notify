import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import { database, origin, quoted, sql } from './stack'

// NTF-4 Client registration. The test stack replaces Auth0 sign-up with a fake user ID
// (DevIdentityProvider); everything else is the real page, API and PostgreSQL.

/** A unique synthetic last name, so desktop and mobile runs never see each other's rows. */
function uniqueName() { return `E2E-${randomUUID().slice(0, 8)}` }

function accounts(lastName: string) {
  return sql(`SELECT count(*) FROM client_account WHERE last_name=${quoted(lastName)};`)
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
})

test('NTF-4: a new client registers with valid details and the account is saved', async ({ page }, testInfo) => {
  const lastName = uniqueName()
  // The stack's browser is already signed in as a client, so open the page directly.
  await page.goto(`${origin}/register`)
  await expect(page.getByRole('heading', { name: 'Create your client account' })).toBeVisible()

  await page.getByLabel('First name').fill('Alex')
  await page.getByLabel('Last name').fill(lastName)
  await page.getByLabel('Email').fill(`${lastName.toLowerCase()}@example.test`)
  await page.getByLabel('Password', { exact: true }).fill(`Synthetic-${randomUUID().slice(0, 6)}Aa1`)
  await page.getByLabel(/Phone number/).fill('+1 514-555-0100')
  const registered = page.waitForResponse((response) =>
    response.url() === `${origin}/api/clients/register` && response.request().method() === 'POST')
  await page.getByRole('button', { name: 'Create account' }).click()

  expect((await registered).status()).toBe(201)
  await expect(page.getByRole('heading', { name: 'Your account is ready' })).toBeVisible()
  await expect(page.getByRole('status')).toHaveText(
    `Sign in with ${lastName.toLowerCase()}@example.test to start using Notify.`)
  const stored = JSON.parse(sql(`SELECT row_to_json(c) FROM (SELECT auth_subject, first_name, phone_number
    FROM client_account WHERE last_name=${quoted(lastName)}) c;`))
  expect(stored).toMatchObject({ first_name: 'Alex', phone_number: '+1 514-555-0100' })
  expect(stored.auth_subject).toMatch(/^auth0\|dev-/)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('account-ready.png'), fullPage: true })
})

test('NTF-4: missing or invalid details create no account and show the fields to fix', async ({ page }, testInfo) => {
  const lastName = uniqueName()
  await page.goto(`${origin}/register`)
  await page.getByLabel('Last name').fill(lastName)
  await page.getByLabel('Email').fill('not-an-email')
  const rejected = page.waitForResponse((response) =>
    response.url() === `${origin}/api/clients/register` && response.request().method() === 'POST')
  await page.getByRole('button', { name: 'Create account' }).click()

  expect((await rejected).status()).toBe(400)
  await expect(page.getByRole('alert')).toHaveText('Please correct the highlighted fields.')
  for (const field of ['First name', 'Email']) {
    await expect(page.getByLabel(field)).toHaveAttribute('aria-invalid', 'true')
  }
  await expect(page.getByLabel('Password', { exact: true })).toHaveAttribute('aria-invalid', 'true')
  await expect(page.getByLabel('Last name')).toHaveValue(lastName)
  await expect(page.getByRole('heading', { name: 'Your account is ready' })).toHaveCount(0)
  expect(accounts(lastName)).toBe('0')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('fields-to-fix.png'), fullPage: true })
})
