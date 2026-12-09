import { expect, test } from '@playwright/test'

const origin = process.env.E2E_HTTPS_ORIGIN ?? 'https://localhost:8443'

test('NTF-5: valid configuration serves UI and database without exposing backend secrets', async ({ page }) => {
  const marker = process.env.E2E_BACKEND_SECRET_MARKER
  // The runner must inject this same generated marker as the isolated DB password.
  expect(Boolean(marker?.trim()), 'synthetic backend marker supplied by test runner').toBe(true)
  const inspections: Promise<void>[] = []
  page.on('response', response => {
    if (!response.url().startsWith(`${origin}/`)) return
    const type = response.headers()['content-type'] ?? ''
    if (/text|javascript|json/.test(type)) {
      inspections.push(response.text().then(body => {
        expect(body.includes(marker!), 'backend marker absent from browser response').toBe(false)
      }))
    }
  })
  const response = await page.goto(origin)
  expect(response?.status()).toBe(200)
  await expect(page.getByRole('heading', { name: 'Obituaries', exact: true })).toBeVisible()
  const result = await page.evaluate(async () => {
    const status = await fetch('/api/status')
    const anonymous = await fetch('/api/me')
    return { status: status.status, body: await status.json(), anonymous: anonymous.status,
      storage: JSON.stringify([localStorage, sessionStorage]) }
  })
  expect(result.status).toBe(200)
  expect(result.body).toEqual({ application: 'UP', database: 'UP' })
  expect(result.anonymous).toBe(401)
  expect(result.storage.includes(marker!), 'backend marker absent from browser storage').toBe(false)
  // Inspect requested scripts/styles as well as the browser response listener above.
  // The isolated runner separately scans every emitted file, including lazy chunks.
  const assets = await page.evaluate(() => performance.getEntriesByType('resource')
    .map(entry => entry.name).filter(url => url.endsWith('.js') || url.endsWith('.css')))
  expect(assets.some(url => url.endsWith('.js'))).toBe(true)
  for (const url of assets) {
    const asset = await page.request.get(url)
    expect(asset.ok()).toBe(true)
    expect((await asset.text()).includes(marker!), 'backend marker absent from compiled asset').toBe(false)
  }
  await Promise.all(inspections)
})
