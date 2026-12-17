import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { database, employeeOrigin, managerOrigin, quoted, sql } from './stack'

// NTF-3 (US-01.6) Manage user accounts and US-01.5 Role-based access: UC-05 Manage User Accounts.

/** A name and email no other test (or project) uses, so the tests can run in parallel. */
function newPerson(label: string) {
  const id = randomUUID().slice(0, 8)
  return { fullName: `E2E ${label} ${id}`, email: `e2e-${label.toLowerCase()}-${id}@example.test` }
}

function roleInDatabase(email: string) {
  return sql(`SELECT role FROM user_account WHERE email = ${quoted(email)};`)
}

/** The page's confirmation message (the app header has its own "System connected" status). */
function notice(page: Page) {
  return page.getByRole('status').filter({ hasText: /^(Account created|Changes saved)/ })
}

function accountRow(page: Page, fullName: string) {
  return page.getByRole('row').filter({ has: page.getByRole('cell', { name: fullName, exact: true }) })
}

async function openAccounts(page: Page) {
  await page.goto(`${managerOrigin}/accounts`)
  await expect(page.getByRole('heading', { name: 'Accounts', level: 1 })).toBeVisible()
}

async function fillAccount(page: Page, person: { fullName: string; email: string }, role: 'Employee' | 'Manager') {
  const form = page.getByRole('complementary')
  await form.getByLabel('Full name').fill(person.fullName)
  await form.getByLabel('Work email').fill(person.email)
  await form.getByLabel('Role').selectOption({ label: role })
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
})

/** The account form scenarios run on desktop: the staff layout is wider than a phone screen until NTF-73. */
function desktopOnly(isMobile: boolean | undefined) {
  test.skip(Boolean(isMobile), 'Staff layout on phones is NTF-73 (Staff menu on mobile)')
}

test('NTF-3 Scenario 1: a manager creates an account with a role, and the change is logged', async ({ page, isMobile }) => {
  desktopOnly(isMobile)
  const person = newPerson('Create')
  await page.goto(managerOrigin)
  await expect(page.getByRole('link', { name: 'Accounts' })).toHaveAttribute('href', '/accounts')
  await openAccounts(page)

  await page.getByRole('button', { name: 'Create account' }).click()
  const form = page.getByRole('complementary')
  await expect(form.getByRole('heading', { name: 'Create account' })).toBeVisible()
  // A Manager, not an Employee: active employees would change the Team workload suite's numbers (same database).
  await fillAccount(page, person, 'Manager')
  await form.getByRole('checkbox', { name: 'Close cases' }).check()
  await form.getByRole('button', { name: 'Create account' }).click()

  await expect(notice(page)).toHaveText(
    `Account created for ${person.fullName} as Manager. They will get an email to set their password.`)
  const row = accountRow(page, person.fullName)
  await expect(row).toContainText(person.email)
  await expect(row).toContainText('Manager')
  await expect(row).toContainText('Active')
  await expect(row).toContainText('Close cases')
  expect(roleInDatabase(person.email)).toBe('MANAGER')

  // The account is still there after a reload, and its history records the creation.
  await page.reload()
  await row.getByRole('button', { name: `Edit ${person.fullName}` }).click()
  await expect(page.getByRole('region', { name: 'Activity history' })).toContainText('Account created')
})

test('NTF-3 Scenario 2: a manager changes the role of an existing account', async ({ page, isMobile }) => {
  desktopOnly(isMobile)
  const person = newPerson('Role')
  // A suspended employee: an active one would change the Team workload suite's numbers (same database).
  sql(`INSERT INTO user_account(id, auth_subject, full_name, email, role, language, active, created_at, updated_at)
    VALUES ('${randomUUID()}', ${quoted('auth0|ntf3-' + person.email)}, ${quoted(person.fullName)},
      ${quoted(person.email)}, 'EMPLOYEE', 'EN', false, now(), now());`)
  await openAccounts(page)

  const row = accountRow(page, person.fullName)
  await expect(row).toContainText('Employee')
  await expect(row).toContainText('Suspended')
  await row.getByRole('button', { name: `Edit ${person.fullName}` }).click()
  const form = page.getByRole('complementary')
  await expect(form.getByRole('heading', { name: 'Edit account' })).toBeVisible()
  await expect(form.getByLabel('Full name')).toHaveValue(person.fullName)
  await form.getByLabel('Role').selectOption({ label: 'Manager' })
  await form.getByRole('button', { name: 'Save changes' }).click()

  await expect(notice(page)).toHaveText(
    `Changes saved. ${person.fullName} is now Manager; the new role applies at their next sign-in.`)
  await expect(row).toContainText('Manager')
  expect(roleInDatabase(person.email)).toBe('MANAGER')

  await row.getByRole('button', { name: `Edit ${person.fullName}` }).click()
  await expect(page.getByRole('region', { name: 'Activity history' })).toContainText('Role changed')
})

test('NTF-3 Scenario 3: an invalid or duplicate email is refused with a message', async ({ page, isMobile }) => {
  desktopOnly(isMobile)
  const existing = newPerson('Taken')
  const created = await page.request.post(`${managerOrigin}/api/accounts`, {
    data: { ...existing, role: 'MANAGER', language: 'EN', permissions: [] },
  })
  expect(created.status()).toBe(201)
  await openAccounts(page)

  await page.getByRole('button', { name: 'Create account' }).click()
  const form = page.getByRole('complementary')
  const email = form.getByLabel('Work email')

  // Invalid email: refused in the browser, nothing is sent.
  const invalid = newPerson('Invalid')
  await fillAccount(page, { ...invalid, email: 'not-an-email' }, 'Employee')
  await form.getByRole('button', { name: 'Create account' }).click()
  await expect(form.getByText('Enter a valid email, like name@sunlife.com.')).toBeVisible()
  await expect(email).toHaveAttribute('aria-invalid', 'true')

  // Duplicate email: refused by the server, the form stays open with the message under the field.
  const duplicate = newPerson('Duplicate')
  await fillAccount(page, { ...duplicate, email: existing.email }, 'Employee')
  await form.getByRole('button', { name: 'Create account' }).click()
  await expect(form.getByText('This email is already used by another account.')).toBeVisible()
  await expect(form.getByRole('heading', { name: 'Create account' })).toBeVisible()

  // Neither account was created.
  expect(sql(`SELECT count(*) FROM user_account WHERE email = ${quoted(existing.email)};`)).toBe('1')
  expect(sql(`SELECT count(*) FROM user_account WHERE full_name IN (${quoted(invalid.fullName)},
    ${quoted(duplicate.fullName)});`)).toBe('0')
  await expect(accountRow(page, duplicate.fullName)).toHaveCount(0)
})

test('US-01.5: an employee cannot open Manage User Accounts', async ({ page }) => {
  await page.goto(employeeOrigin)
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Accounts' })).toHaveCount(0)

  await page.goto(`${employeeOrigin}/accounts`)
  await expect(page).toHaveURL(`${employeeOrigin}/access-denied`)
  await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible()

  expect((await page.request.get(`${employeeOrigin}/api/accounts`)).status()).toBe(403)
  const attempt = newPerson('Blocked')
  const refused = await page.request.post(`${employeeOrigin}/api/accounts`, {
    data: { ...attempt, role: 'MANAGER', language: 'EN', permissions: [] },
  })
  expect(refused.status()).toBe(403)
  expect(sql(`SELECT count(*) FROM user_account WHERE email = ${quoted(attempt.email)};`)).toBe('0')
})
