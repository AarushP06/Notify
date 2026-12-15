import { mkdir } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { expect, test } from '@playwright/test'
import type { Page, TestInfo } from '@playwright/test'
import { origin, quoted, sql } from './stack'

const employeeOrigin = process.env.E2E_EMPLOYEE_ORIGIN!
if (!employeeOrigin?.startsWith('https://localhost:')) throw new Error('Run npm run test:e2e to provision the employee HTTPS stack')

async function screenshot(page: Page, info: TestInfo, name: string) {
  // Presentation evidence stays outside the source checkout.
  const directory = join(tmpdir(), 'notify-ntf45-screenshots', process.env.E2E_SUPPORT_PROJECT!, info.project.name)
  await mkdir(directory, { recursive: true })
  await page.screenshot({ path: join(directory, `${name}.png`), fullPage: true })
}

test('NTF-45: employee finds potential matches with evidence, ambiguity and separate conflicts', async ({ page }, info) => {
  await page.goto(employeeOrigin)
  await page.getByRole('link', { name: 'Search records', exact: true }).click()
  await page.reload()
  await expect(page.getByRole('heading', { name: 'Search client records', exact: true })).toBeVisible()
  expect(await page.evaluate(() => window.isSecureContext)).toBe(true)
  await page.getByLabel('Name of the person').fill('Jean Tremblay')
  const response = page.waitForResponse(result => result.url().includes('/api/client-matches?name='))
  await page.getByLabel('Name of the person').press('Enter')
  const actual = await response
  expect(actual.status()).toBe(200)
  const body = await actual.json()
  expect(body.total).toBe(3)
  expect(body.matches.map((match: { client: { id: string } }) => match.client.id)).toEqual(['SYN-001', 'SYN-002', 'SYN-004'])
  expect(body.conflicts).toHaveLength(2)
  const first = page.getByRole('listitem').filter({ hasText: 'Sample client SYN-001' })
  await expect(first).toContainText('Potential match — investigation required')
  await expect(first).toContainText('Matching information: Name, Birth year, City')
  await expect(first).toContainText('Obituary: Jean Tremblay')
  await expect(first).toContainText('Fictional development obituary fixture')
  await expect(page.getByText('Ambiguous — name only; investigation required')).toBeVisible()
  await expect(page.getByText('All clients are synthetic.', { exact: false })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await screenshot(page, info, 'potential-match')
  await first.getByRole('link', { name: 'View notice for sample client SYN-001' }).click()
  await expect(page).toHaveURL(`${employeeOrigin}/notices/${body.matches[0].notice.id}`)
  await expect(page.getByRole('heading', { level: 1, name: 'Jean Tremblay', exact: true })).toBeVisible()
  await expect(page.getByText(/Fictional development obituary fixture.*Published/)).toBeVisible()
  await page.getByRole('link', { name: 'Search results', exact: true }).click()
  await expect(page.getByLabel('Name of the person')).toHaveValue('Jean Tremblay')
  await expect(page.getByText(/Sample client SYN-001/)).toBeVisible()
})

test('NTF-45: valid search returns empty API results and clear no-results message', async ({ page }, info) => {
  await page.goto(`${employeeOrigin}/search`)
  await page.getByLabel('Name of the person').fill('Fictional Zzyx')
  const response = page.waitForResponse(result => result.url().includes('/api/client-matches?name='))
  await page.getByRole('button', { name: 'Search', exact: true }).click()
  expect((await (await response).json()).matches).toEqual([])
  await expect(page.getByRole('status').filter({ hasText: 'No potential matches' })).toHaveText('No potential matches were found for your search criteria.')
  await expect(page.getByRole('listitem')).toHaveCount(0)
  await screenshot(page, info, 'no-matches')
})

test('NTF-45: only synthetic profiles appear and portal data stays unchanged', async ({ page }, info) => {
  const subject = `auth0|ntf45-${info.project.name}`
  sql(`INSERT INTO client_account(auth_subject,first_name,last_name,phone_number,created_at)
    VALUES (${quoted(subject)},'Jean','Tremblay','NTF45-PRIVATE',now()) ON CONFLICT (auth_subject) DO NOTHING;`)
  const snapshot = () => sql(`SELECT row_to_json(c) FROM client_account c WHERE auth_subject=${quoted(subject)};`)
  const before = snapshot()
  await page.goto(`${employeeOrigin}/search?name=Jean`)
  await expect(page.getByText(/Sample client SYN-001/)).toBeVisible()
  const response = await page.request.get(`${employeeOrigin}/api/client-matches?name=Jean`)
  expect(response.status()).toBe(200)
  const body = await response.json()
  for (const match of [...body.matches, ...body.conflicts]) {
    expect(match.client.id).toMatch(/^SYN-\d{3}$/)
    expect(Object.keys(match.client).sort()).toEqual(['birthYear', 'city', 'fullName', 'id'])
  }
  expect(JSON.stringify(body)).not.toMatch(/NTF45-PRIVATE|auth0\||authSubject|phoneNumber|email/)
  await expect(page.locator('main')).not.toContainText('NTF45-PRIVATE')
  expect(snapshot()).toBe(before)
  const forbidden = await page.request.get(`${employeeOrigin}/api/client-matches?name=Jean&dataSource=real`)
  expect(forbidden.status()).toBe(400)
  const clientDenied = await page.request.get(`${origin}/api/client-matches?name=Jean`)
  expect(clientDenied.status()).toBe(403)
  await screenshot(page, info, 'synthetic-privacy')
})

test('NTF-45: invalid criteria show field validation and send no matching request', async ({ page }, info) => {
  await page.goto(`${employeeOrigin}/search`)
  await expect(page.getByLabel('Name of the person')).toBeVisible()
  const requests: string[] = []
  page.on('request', request => { if (request.url().includes('/api/client-matches')) requests.push(request.url()) })
  for (const name of ['', '   ', 'T']) {
    await page.getByLabel('Name of the person').fill(name)
    await page.getByRole('button', { name: 'Search', exact: true }).click()
    await expect(page.getByRole('alert')).toHaveText('Enter at least 2 letters to search.')
    await expect(page.getByLabel('Name of the person')).toHaveAttribute('aria-invalid', 'true')
  }
  expect(requests).toEqual([])
  const rejected = await page.request.get(`${employeeOrigin}/api/client-matches?name=T`)
  expect(rejected.status()).toBe(400)
  expect((await rejected.json()).fieldErrors.name).toBe('Enter at least 2 letters to search.')
  await screenshot(page, info, 'invalid-search')
})
