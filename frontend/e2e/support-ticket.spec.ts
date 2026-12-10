import { execFileSync } from 'node:child_process'
import { randomUUID } from 'node:crypto'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { expect, test } from '@playwright/test'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
const origin = process.env.E2E_SUPPORT_ORIGIN!
const project = process.env.E2E_SUPPORT_PROJECT ?? ''
const database = process.env.E2E_SUPPORT_DB!
const envFile = process.env.E2E_SUPPORT_ENV_FILE!
if (!/^ntf42-e2e-[0-9a-f-]{36}$/.test(project) || !origin || !database || !envFile) {
  throw new Error('Run support tests with npm run test:e2e to provision an isolated stack')
}

function sql(query: string) {
  // Address the Compose service, never a generated container name. SQL uses stdin.
  return execFileSync('docker', ['compose', '--env-file', envFile, '-p', project,
    '-f', resolve(root, 'compose.yaml'), '-f', resolve(root, 'compose.support-test.yaml'),
    'exec', '-T', 'db', 'sh', '-c',
    'exec psql -X -A -t -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
  { input: query, encoding: 'utf8' }).trim()
}
function quoted(value: string) { return `'${value.replaceAll("'", "''")}'` }

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
  sql(`INSERT INTO client_account(auth_subject,first_name,last_name,created_at)
    VALUES ('auth0|ntf42-e2e','Synthetic','E2E',now()) ON CONFLICT (auth_subject) DO NOTHING;`)
})

test('NTF-42: signed-in client submits and sees the actual PostgreSQL ticket number', async ({ page }, testInfo) => {
  const subject = `NTF42-${randomUUID()}`
  const description = `Synthetic support problem ${randomUUID()}`
  await page.goto(origin)
  await page.getByRole('navigation', { name: 'Public navigation' })
    .getByRole('link', { name: 'Submit a support ticket' }).click()
  await expect(page).toHaveURL(`${origin}/support/new`)
  await page.reload() // Spring Boot must also serve the deep link.
  await expect(page.getByRole('heading', { name: 'Submit a support ticket' })).toBeVisible()
  expect(await page.evaluate(() => window.isSecureContext)).toBe(true)
  await page.getByLabel(/Subject/).fill(subject)
  await page.getByLabel(/Description/).fill(description)
  const start = Date.now()
  const created = page.waitForResponse(result => result.url() === `${origin}/api/support-tickets` && result.request().method() === 'POST')
  await page.getByRole('button', { name: 'Submit ticket' }).click()
  const response = await created
  expect(response.status()).toBe(201)
  const { ticketNumber } = await response.json()
  expect(ticketNumber).toMatch(/^SUP-\d{6,}$/)
  await expect(page.getByRole('status')).toContainText('Ticket submitted successfully')
  await expect(page.getByRole('status')).toContainText(ticketNumber)
  const stored = JSON.parse(sql(`SELECT row_to_json(t) FROM (SELECT s.subject,s.description,s.ticket_number,
    c.auth_subject,s.created_at FROM support_ticket s JOIN client_account c ON c.id=s.client_account_id
    WHERE s.subject=${quoted(subject)}) t;`))
  expect(stored).toMatchObject({ subject, description, ticket_number: ticketNumber, auth_subject: 'auth0|ntf42-e2e' })
  expect(new Date(stored.created_at).getTime()).toBeGreaterThanOrEqual(start - 1000)
  expect(new Date(stored.created_at).getTime()).toBeLessThanOrEqual(Date.now() + 1000)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('confirmation.png'), fullPage: true })
})

test('NTF-42: missing subject shows an error, sends no creation request and persists nothing', async ({ page }, testInfo) => {
  const description = `NTF42-invalid-${randomUUID()}`
  await page.goto(`${origin}/support/new`)
  await page.getByLabel(/Description/).fill(description)
  const requests: string[] = []
  page.on('request', request => {
    if (request.method() === 'POST' && request.url().endsWith('/api/support-tickets')) requests.push(request.url())
  })
  const count = () => sql(`SELECT count(*) FROM support_ticket WHERE description=${quoted(description)};`)
  expect(count()).toBe('0')
  await page.getByRole('button', { name: 'Submit ticket' }).click()
  await expect(page.getByRole('alert')).toHaveText('Subject is required.')
  await expect(page.getByLabel(/Subject/)).toBeFocused()
  await expect(page.getByLabel(/Subject/)).toHaveAttribute('aria-invalid', 'true')
  await expect(page.getByLabel(/Description/)).toHaveValue(description)
  await expect(page.getByText('Ticket submitted successfully')).toHaveCount(0)
  await expect(page.getByText(/Ticket number:/)).toHaveCount(0)
  expect(requests).toEqual([])
  expect(count()).toBe('0')
  // Independently exercise backend validation through the real secured API.
  const invalid = await page.request.post(`${origin}/api/support-tickets`, { data: { description } })
  expect(invalid.status()).toBe(400)
  expect((await invalid.json()).fieldErrors.subject).toBe('Subject is required.')
  expect(count()).toBe('0')
  await page.screenshot({ path: testInfo.outputPath('missing-subject.png'), fullPage: true })
})
