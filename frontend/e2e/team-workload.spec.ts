import { expect, test } from '@playwright/test'
import { database, employeeOrigin, emptyManagerOrigin, managerOrigin, quoted, sql } from './stack'

const accounts = [
  ['00000000-0000-0000-0000-000000000001', 'Marie Dubois', 'EMPLOYEE', true],
  ['00000000-0000-0000-0000-000000000002', 'Karim Haddad', 'EMPLOYEE', true],
  ['00000000-0000-0000-0000-000000000003', 'Anna Roy', 'EMPLOYEE', true],
  ['00000000-0000-0000-0000-000000000004', 'Inactive Employee', 'EMPLOYEE', false],
  ['00000000-0000-0000-0000-000000000005', 'Another Manager', 'MANAGER', true],
] as const

test.beforeAll(() => {
  expect(sql('SELECT current_database();')).toBe(database)
  const values = accounts.map(([id, name, role, active]) =>
    `('${id}', 'auth0|ntf29-${id}', ${quoted(name)}, ${quoted(id + '@example.test')},
      '${role}', 'EN', ${active}, now(), now())`).join(',\n')
  sql(`INSERT INTO user_account(id, auth_subject, full_name, email, role, language, active,
    created_at, updated_at) VALUES ${values} ON CONFLICT DO NOTHING;`)
})

test('NTF-29: manager sees real employees, sample totals and sortable workload', async ({ page }, testInfo) => {
  await page.goto(managerOrigin)
  await page.getByRole('link', { name: 'Team workload' }).click()
  await expect(page).toHaveURL(`${managerOrigin}/workload`)
  await page.reload() // Spring Boot must serve the deep link too.
  await expect(page.getByRole('heading', { name: 'Team workload' })).toBeVisible()
  await expect(page.getByText('Sample data')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Reassign cases' })).toBeDisabled()
  await expect(page.getByRole('button', { name: 'Reassign cases' })).toHaveAttribute('title', 'Coming soon')

  const api = await page.request.get(`${managerOrigin}/api/workload?sort=openDesc`)
  expect(api.status()).toBe(200)
  expect(api.headers()['cache-control']).toContain('no-store')
  const workload = await api.json()
  expect(workload.sample).toBe(true)
  expect(workload.employees).toHaveLength(3)
  expect(workload.employees.map((employee: { fullName: string }) => employee.fullName).sort())
    .toEqual(['Anna Roy', 'Karim Haddad', 'Marie Dubois'])
  expect(workload.totalOpen).toBe(workload.summary.openCases)
  expect(workload.totalOpen).toBe(workload.summary.unassigned + workload.employees.reduce(
    (sum: number, employee: { openInvestigations: number }) => sum + employee.openInvestigations, 0))
  expect(workload.summary).toMatchObject({ pendingTransfers: 2, unassigned: 3,
    olderThan7Days: 3, closedThisWeek: 8, closedLastWeek: 6 })
  expect(workload.transfersByStatus).toHaveLength(4)

  const table = page.getByRole('table', { name: 'Cases per employee' })
  const names = () => table.locator('tbody tr td:first-child').allTextContents()
  const descending = workload.employees.map((employee: { fullName: string }) => employee.fullName)
  await expect.poll(names).toEqual([...descending, 'Unassigned'])
  const openHeader = page.getByRole('columnheader', { name: /Open/ })
  await expect(openHeader).toHaveAttribute('aria-sort', 'descending')
  for (const employee of workload.employees) {
    const share = Math.round(employee.openInvestigations / workload.totalOpen * 100)
    const row = table.getByRole('row').filter({ has: page.getByRole('cell', { name: employee.fullName }) })
    await expect(row.getByRole('img', { name: `${share}% of team open cases for ${employee.fullName}` }))
      .toHaveAttribute('style', `width: ${share}%;`)
    await expect(row.getByRole('cell', { name: employee.avgDays.toFixed(1) })).toBeVisible()
  }
  await expect(page.getByRole('region', { name: 'Transfers by status' })).toContainText('Waiting for approval')

  await openHeader.getByRole('button', { name: 'Open' }).click()
  await expect(openHeader).toHaveAttribute('aria-sort', 'ascending')
  await expect.poll(names).toEqual([...descending.reverse(), 'Unassigned'])
  const ascendingApi = await page.request.get(`${managerOrigin}/api/workload?sort=openAsc`)
  expect(ascendingApi.status()).toBe(200)
  expect((await ascendingApi.json()).employees.map((employee: { fullName: string }) => employee.fullName))
    .toEqual(descending)
  await page.screenshot({ path: testInfo.outputPath('team-workload.png'), fullPage: true })
})

test('NTF-29: employee cannot open workload and returns to statistics', async ({ page }) => {
  await page.goto(employeeOrigin)
  await expect(page.getByRole('link', { name: 'Team workload' })).toHaveCount(0)
  expect((await page.request.get(`${employeeOrigin}/api/workload`)).status()).toBe(403)
  await page.goto(`${employeeOrigin}/workload`)
  await expect(page).toHaveURL(`${employeeOrigin}/statistics`)
  await expect(page.getByRole('heading', { name: 'My statistics' })).toBeVisible()
})

test('NTF-29: empty source shows zeros and no sample badge', async ({ page }) => {
  const api = await page.request.get(`${emptyManagerOrigin}/api/workload`)
  expect(api.status()).toBe(200)
  const workload = await api.json()
  expect(workload.sample).toBe(false)
  expect(workload.summary).toMatchObject({ openCases: 0, pendingTransfers: 0, unassigned: 0,
    olderThan7Days: 0, closedThisWeek: 0, closedLastWeek: 0 })
  expect(workload.transfersByStatus).toEqual([])
  expect(workload.employees.every((employee: { openInvestigations: number; transfers: number; avgDays: number }) =>
    employee.openInvestigations === 0 && employee.transfers === 0 && employee.avgDays === 0)).toBe(true)
  await page.goto(`${emptyManagerOrigin}/workload`)
  await expect(page.getByRole('heading', { name: 'Team workload' })).toBeVisible()
  await expect(page.getByText('Sample data')).toHaveCount(0)
  await expect(page.getByText('No transfer data yet.')).toBeVisible()
  await expect(page.getByRole('table', { name: 'Cases per employee' })
    .locator('tbody tr:last-child td:first-child')).toHaveText('Unassigned')
})
