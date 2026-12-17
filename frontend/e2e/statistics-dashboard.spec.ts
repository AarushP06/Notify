import { expect, test } from '@playwright/test'
import { employeeOrigin, emptyEmployeeOrigin, managerOrigin } from './stack'

type OverviewTotals = {
  collectedNotices: number
  candidateMatches: number
  openInvestigations: number
  casesAssigned: number
  casesClosed: number
  deathConfirmed: number
  lastUpdated: string | null
}

function totalsSummary(data: OverviewTotals) {
  const label = (count: number, singular: string, plural = `${singular}s`) =>
    `${count} ${count === 1 ? singular : plural}`
  return `${label(data.collectedNotices, 'notice')} collected · ` +
    `${label(data.candidateMatches, 'candidate match', 'candidate matches')} · ` +
    `${label(data.openInvestigations, 'investigation')} open`
}

test('NTF-35: employee sees their totals and the last-updated date', async ({ page }) => {
  await page.goto(`${employeeOrigin}/statistics`)
  await page.reload()
  await expect(page.getByRole('heading', { name: 'My statistics' })).toBeVisible()

  const api = await page.evaluate(async () => {
    const response = await fetch('/api/statistics/overview?period=30d')
    return { status: response.status, cacheControl: response.headers.get('cache-control'),
      body: await response.json() }
  })
  expect(api.status).toBe(200)
  expect(api.cacheControl).toContain('no-store')
  const totals = api.body as OverviewTotals
  expect(totals.lastUpdated).not.toBeNull()
  await expect(page.getByText(totalsSummary(totals))).toBeVisible()
  for (const [heading, value] of [
    ['Cases assigned to me', totals.casesAssigned],
    ['Cases closed', totals.casesClosed],
    ['Death confirmed by me', totals.deathConfirmed],
  ] as const) {
    await expect(page.getByRole('heading', { name: heading }).locator('..')
      .getByText(value.toLocaleString(), { exact: true })).toBeVisible()
  }
  await expect(page.getByText(/^Last updated /)).toBeVisible()
  await expect(page.getByRole('tab', { name: /Sources/ })).toHaveCount(0)
})

test('NTF-35: manager sees the team view', async ({ page }) => {
  await page.goto(`${managerOrigin}/statistics`)
  await expect(page.getByRole('heading', { name: 'Statistics', exact: true })).toBeVisible()
  await expect(page.getByText('Manager view')).toBeVisible()
  await expect(page.getByText('Sample data')).toBeVisible()
  await expect(page.getByRole('tab', { name: /Sources/ })).toBeVisible()
})

test('NTF-35: changing the period reloads the totals', async ({ page }) => {
  await page.goto(`${employeeOrigin}/statistics`)
  await expect(page.getByRole('heading', { name: 'My statistics' })).toBeVisible()
  const periodGroup = page.getByRole('group', { name: 'Statistics period' })
  const range = page.getByText(/, compared with /)
  let previousRange = await range.textContent()
  for (const [label, period] of [['7 days', '7d'], ['90 days', '90d']] as const) {
    const responsePromise = page.waitForResponse(response =>
      response.url().includes(`/api/statistics/overview?period=${period}`))
    const button = periodGroup.getByRole('button', { name: label })
    await button.click()
    const response = await responsePromise
    expect(response.status()).toBe(200)
    await expect(button).toHaveAttribute('aria-pressed', 'true')
    await expect(range).not.toHaveText(previousRange ?? '')
    previousRange = await range.textContent()
  }
})

test('NTF-35: no data shows zeros and a clear message', async ({ page }) => {
  const api = await page.request.get(`${emptyEmployeeOrigin}/api/statistics/overview?period=30d`)
  expect(api.status()).toBe(200)
  const totals = await api.json() as OverviewTotals
  expect([totals.collectedNotices, totals.candidateMatches, totals.openInvestigations,
    totals.casesAssigned, totals.casesClosed, totals.deathConfirmed]).toEqual([0, 0, 0, 0, 0, 0])

  await page.goto(`${emptyEmployeeOrigin}/statistics`)
  await expect(page.getByRole('heading', { name: 'My statistics' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'No data available yet' })).toBeVisible()
  await expect(page.getByText(totalsSummary(totals))).toBeVisible()
  await expect(page.getByText('Sample data')).toHaveCount(0)
  for (const heading of ['Cases assigned to me', 'Cases closed', 'Death confirmed by me']) {
    await expect(page.getByRole('heading', { name: heading }).locator('..')
      .getByText('0', { exact: true })).toBeVisible()
  }
})

test('NTF-35: a failed load shows an error and Try again works', async ({ page }) => {
  const pattern = '**/api/statistics/overview?period=30d'
  await page.route(pattern, route => route.fulfill({ status: 500, body: '{}' }))
  await page.goto(`${employeeOrigin}/statistics`)
  await expect(page.getByRole('heading', { name: 'Could not load statistics' })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Try again' })).toBeVisible()
  await page.unroute(pattern)
  await page.getByRole('button', { name: 'Try again' }).click()
  await expect(page.getByRole('heading', { name: 'Cases assigned to me' })).toBeVisible()
  await expect(page.getByText(/^Last updated /)).toBeVisible()
})
