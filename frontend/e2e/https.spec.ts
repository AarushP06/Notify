import { expect, test } from '@playwright/test'

const httpOrigin = process.env.E2E_HTTP_ORIGIN ?? 'http://localhost:8080'
const httpsOrigin = process.env.E2E_HTTPS_ORIGIN ?? 'https://localhost:8443'

test('NTF-7: HTTP navigation redirects once to a usable HTTPS UI and API', async ({ page }) => {
  const insecureRequests: string[] = []
  page.on('request', request => {
    if (request.url().startsWith('http:') && !request.isNavigationRequest()) {
      insecureRequests.push(request.url())
    }
  })
  const response = await page.goto(`${httpOrigin}/?ntf=7&device=browser`)
  expect(response?.status()).toBe(200)
  await expect(page).toHaveURL(`${httpsOrigin}/?ntf=7&device=browser`)
  const redirectedFrom = response!.request().redirectedFrom()
  expect(redirectedFrom?.url()).toBe(`${httpOrigin}/?ntf=7&device=browser`)
  expect(redirectedFrom?.redirectedFrom()).toBeNull()
  expect((await redirectedFrom!.response())?.status()).toBe(308)
  await expect(page.getByRole('heading', { name: 'Obituaries', exact: true })).toBeVisible()
  // Real same-origin browser fetch exercises the running proxy, app and PostgreSQL.
  const status = await page.evaluate(async () => {
    const result = await fetch('/api/status')
    return { url: result.url, status: result.status, body: await result.json() }
  })
  expect(status).toEqual({
    url: `${httpsOrigin}/api/status`, status: 200,
    body: { application: 'UP', database: 'UP' },
  })
  await page.getByRole('navigation', { name: 'Public navigation' })
    .getByRole('link', { name: 'Browse notices', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Browse notices', exact: true })).toBeVisible()
  expect(await page.evaluate(() => window.isSecureContext)).toBe(true)
  expect(insecureRequests).toEqual([])
})

test('NTF-7: proxy preserves API path/query and rejects forwarded-header spoofing', async ({ request }) => {
  const path = '/api/status?ntf=7&value=a%20b&next=%2Fhelp'
  const redirect = await request.get(`${httpOrigin}${path}`, {
    maxRedirects: 0,
    headers: { Host: 'attacker.invalid', Forwarded: 'proto=https;host=attacker.invalid',
      'X-Forwarded-Host': 'attacker.invalid', 'X-Forwarded-Proto': 'https' },
  })
  expect(redirect.status()).toBe(308)
  expect(redirect.headers().location).toBe(`${httpsOrigin}${path}`)
  expect(redirect.headers()['strict-transport-security']).toBeUndefined()
  const secure = await request.get(`${httpsOrigin}${path}`, {
    maxRedirects: 0,
    headers: { Forwarded: 'proto=http;host=attacker.invalid',
      'X-Forwarded-Proto': 'http', 'X-Forwarded-Prefix': '/attacker' },
  })
  expect(secure.status()).toBe(200)
  expect(await secure.json()).toEqual({ application: 'UP', database: 'UP' })
  // Spring emits HSTS only when it recognizes the original HTTPS request.
  expect(secure.headers()['strict-transport-security']).toBe('max-age=0')
  expect(secure.headers()['x-content-type-options']).toBe('nosniff')
  expect(secure.headers()['referrer-policy']).toBe('strict-origin-when-cross-origin')
  const anonymous = await request.get(`${httpsOrigin}/api/me`)
  expect(anonymous.status()).toBe(401)
  expect(anonymous.headers()['set-cookie'] === undefined).toBe(true)
})
