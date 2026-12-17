import { randomUUID } from 'node:crypto'
import { expect, test, type Page } from '@playwright/test'
import { database, quoted, signInOrigin, signInPassword, sql } from './stack'

// NTF-57 Seamless sign-in without the Auth0 login page, on the real page, API, JWT checks and PostgreSQL.
// signInOrigin is Notify built with sign-in configured; the backend talks to the stack's fake Auth0
// (e2e/fake-auth0.ts), which accepts any @e2e.test address with signInPassword.

/** A unique address per test and browser, so the sign-in limits of one test never touch another. */
function uniqueEmail(role: 'manager' | 'client') { return `${role}.${randomUUID().slice(0, 8)}@e2e.test` }

/** Fails the test if the browser loads anything from another host (such as the Auth0 login page). */
function onlyNotify(page: Page) {
  const elsewhere: string[] = []
  page.on('request', (request) => {
    if (new URL(request.url()).origin !== signInOrigin) elsewhere.push(request.url())
  })
  return elsewhere
}

async function signIn(page: Page, email: string, password: string) {
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
}

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
})

test('NTF-57: staff sign in on Notify\'s own page, stay signed in, and sign out', async ({ page }, testInfo) => {
  const elsewhere = onlyNotify(page)
  await page.goto(`${signInOrigin}/sign-in`)
  await expect(page.getByRole('heading', { name: 'Welcome to Notify' })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('sign-in-page.png'), fullPage: true })

  const answer = page.waitForResponse((response) =>
    response.url() === `${signInOrigin}/api/auth/sign-in` && response.request().method() === 'POST')
  await signIn(page, uniqueEmail('manager'), signInPassword)
  const response = await answer
  expect(response.status()).toBe(200)
  expect(response.headers()['cache-control']).toContain('no-store')
  expect(response.headers()['set-cookie']).toBeUndefined() // No server session: the token is the session.

  await expect(page).toHaveURL(`${signInOrigin}/`)
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toBeVisible()
  const stored = await page.evaluate(() => JSON.parse(localStorage.getItem('notify.session') ?? 'null'))
  expect(stored.accessToken.split('.')).toHaveLength(3)
  expect(stored.expiresAt).toBeGreaterThan(Date.now())

  // The token is accepted by the API (JWT signature, issuer, audience and roles claim).
  const me = await page.request.get(`${signInOrigin}/api/me`, {
    headers: { Authorization: `Bearer ${stored.accessToken}` },
  })
  expect(me.status()).toBe(200)
  expect((await me.json()).role).toBe('MANAGER')

  // A reload and a deep link keep the person signed in.
  await page.goto(`${signInOrigin}/transfers`)
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('signed-in.png'), fullPage: true })

  await page.getByRole('button', { name: 'Sign out' }).click()
  await expect(page).toHaveURL(`${signInOrigin}/sign-in`)
  expect(await page.evaluate(() => localStorage.getItem('notify.session'))).toBeNull()
  await page.goto(`${signInOrigin}/transfers`)
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toHaveCount(0)

  expect(elsewhere).toEqual([])
})

test('NTF-57: a wrong password shows a clear message and keeps the person on the page', async ({ page }, testInfo) => {
  const elsewhere = onlyNotify(page)
  const email = uniqueEmail('manager')
  await page.goto(`${signInOrigin}/sign-in`)

  await signIn(page, email, `wrong-${randomUUID()}`)

  await expect(page.getByRole('alert')).toHaveText('The email or password is incorrect.')
  await expect(page).toHaveURL(`${signInOrigin}/sign-in`)
  await expect(page.getByLabel('Email')).toHaveValue(email)
  await expect(page.getByLabel('Password')).toHaveValue('')
  await page.screenshot({ path: testInfo.outputPath('sign-in-wrong-password.png'), fullPage: true })
  expect(await page.evaluate(() => localStorage.getItem('notify.session'))).toBeNull()
  expect(elsewhere).toEqual([])
})

test('NTF-57: repeated wrong passwords are stopped before Auth0 would lock the account', async ({ page }) => {
  const email = uniqueEmail('client')
  await page.goto(`${signInOrigin}/sign-in`)

  for (let attempt = 1; attempt <= 5; attempt++) {
    await signIn(page, email, `wrong-${randomUUID()}`)
    await expect(page.getByRole('alert')).toHaveText('The email or password is incorrect.')
  }
  const refused = page.waitForResponse(`${signInOrigin}/api/auth/sign-in`)
  await signIn(page, email, signInPassword) // Even the right password waits until the window ends.
  const response = await refused
  expect(response.status()).toBe(429)
  expect(Number(response.headers()['retry-after'])).toBeGreaterThan(0)
  await expect(page.getByRole('alert')).toHaveText('Too many sign-in attempts. Please wait a few minutes and try again.')
})

test('NTF-24 + NTF-57: a signed-in manager\'s token is sent, so the transfer destination saves', async ({ page }) => {
  const address = `e2e.${randomUUID().slice(0, 8)}@sunlife.com`
  await page.goto(`${signInOrigin}/sign-in`)
  await signIn(page, uniqueEmail('manager'), signInPassword)
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toBeVisible()

  await page.goto(`${signInOrigin}/transfers/destination`)
  await page.getByLabel('Destination team').selectOption('CLAIMS')
  await page.getByLabel('Delivery method').selectOption('SECURE_EMAIL')
  await page.getByLabel('Delivery address').fill(address)
  const saved = page.waitForResponse((response) =>
    response.url() === `${signInOrigin}/api/transfer-destinations` && response.request().method() === 'POST')
  await page.getByRole('button', { name: 'Save destination' }).click()

  const response = await saved
  expect(response.status()).toBe(201)
  expect(response.request().headers()['authorization']).toMatch(/^Bearer [\w-]+\.[\w-]+\.[\w-]+$/)
  expect(sql(`SELECT count(*) FROM transfer_destination WHERE address=${quoted(address)};`)).toBe('1')
})
