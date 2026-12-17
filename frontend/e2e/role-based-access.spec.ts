import { randomUUID } from 'node:crypto'
import { expect, test } from '@playwright/test'
import { clientOrigin, employeeOrigin, managerOrigin, signInOrigin, signInPassword } from './stack'

const managerScreens = [
  { path: '/accounts', heading: 'Accounts' },
  { path: '/transfers', heading: 'Transfers' },
  { path: '/transfers/destination', heading: 'Transfer destination' },
]

test('NTF-11: employee is refused on every manager-only screen', async ({ page }) => {
  for (const screen of managerScreens) {
    await page.goto(`${employeeOrigin}${screen.path}`)
    await expect(page).toHaveURL(`${employeeOrigin}/access-denied`)
    await expect(page.getByRole('heading', { name: 'Access denied' })).toBeVisible()
    await expect(page.getByRole('heading', { name: screen.heading, exact: true })).toHaveCount(0)
  }
  expect(await page.evaluate(async () => (await fetch('/api/workload')).status)).toBe(403)
})

test('NTF-11: manager can open the manager screens', async ({ page }) => {
  for (const screen of managerScreens) {
    await page.goto(`${managerOrigin}${screen.path}`)
    await expect(page.getByRole('heading', { name: screen.heading, exact: true })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Access denied' })).toHaveCount(0)
  }
  await page.reload()
  await expect(page.getByRole('heading', { name: 'Transfer destination' })).toBeVisible()
})

test('NTF-11: the menu matches the signed-in role', async ({ page }) => {
  await page.goto(`${signInOrigin}/sign-in`)
  await page.getByLabel('Email').fill(`manager.${randomUUID().slice(0, 8)}@e2e.test`)
  await page.getByLabel('Password').fill(signInPassword)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page).toHaveURL(`${signInOrigin}/`)
  await expect(page.getByRole('heading', { name: /^Welcome back, / })).toBeVisible()
  const managerNav = page.getByRole('navigation', { name: 'Main navigation' })
  for (const label of ['Home', 'Investigations', 'Statistics', 'Accounts', 'Transfers']) {
    await expect(managerNav.getByRole('link', { name: label, exact: true })).toBeVisible()
  }

  await page.getByRole('button', { name: 'Sign out' }).click()
  await expect(page).toHaveURL(`${signInOrigin}/sign-in`)
  await page.getByLabel('Email').fill(`employee.${randomUUID().slice(0, 8)}@e2e.test`)
  await page.getByLabel('Password').fill(signInPassword)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page).toHaveURL(`${signInOrigin}/`)
  await expect(page.getByRole('heading', { name: 'Home', exact: true })).toBeVisible()
  const employeeNav = page.getByRole('navigation', { name: 'Main navigation' })
  for (const label of ['Home', 'Investigations', 'Statistics']) {
    await expect(employeeNav.getByRole('link', { name: label, exact: true })).toBeVisible()
  }
  for (const label of ['Accounts', 'Transfers']) {
    await expect(employeeNav.getByRole('link', { name: label, exact: true })).toHaveCount(0)
  }
})

test('NTF-11: client only sees the client portal', async ({ page }) => {
  await page.goto(clientOrigin)
  await expect(page.getByRole('heading', { name: 'Obituaries' })).toBeVisible()
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toHaveCount(0)
  for (const path of ['/investigations', '/statistics', '/accounts']) {
    await page.goto(`${clientOrigin}${path}`)
    await expect(page).toHaveURL(`${clientOrigin}/`)
    await expect(page.getByRole('heading', { name: 'Obituaries' })).toBeVisible()
    await expect(page.getByRole('navigation', { name: 'Main navigation' })).toHaveCount(0)
  }
  // App.tsx currently leaves /workload to the public catch-all route.
  await page.goto(`${clientOrigin}/workload`)
  await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible()
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toHaveCount(0)
  expect((await page.request.get(`${clientOrigin}/api/statistics/overview`)).status()).toBe(403)
})

test('NTF-11: signed-out visitor is asked to sign in', async ({ page }) => {
  for (const path of ['/', '/investigations', '/statistics', '/accounts']) {
    await page.goto(`${signInOrigin}${path}`)
    await expect(page).toHaveURL(`${signInOrigin}/`)
    await expect(page.getByRole('heading', { name: 'Obituaries' })).toBeVisible()
    await expect(page.getByRole('link', { name: 'Staff sign in' })).toBeVisible()
    await expect(page.getByRole('navigation', { name: 'Main navigation' })).toHaveCount(0)
  }
  expect((await page.request.get(`${signInOrigin}/api/statistics/overview`)).status()).toBe(401)
})
