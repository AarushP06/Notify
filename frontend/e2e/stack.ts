import { execFileSync } from 'node:child_process'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

// Shared by the NTF-4 and NTF-24 suites: the isolated stack that run-e2e.ts starts and removes.
const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
export const origin = process.env.E2E_SUPPORT_ORIGIN!
export const managerOrigin = process.env.E2E_MANAGER_ORIGIN!
export const employeeOrigin = process.env.E2E_EMPLOYEE_ORIGIN!
export const emptyManagerOrigin = process.env.E2E_EMPTY_MANAGER_ORIGIN!
export const emptyEmployeeOrigin = process.env.E2E_EMPTY_EMPLOYEE_ORIGIN!
export const clientOrigin = process.env.E2E_CLIENT_ORIGIN!
/** NTF-57: Notify with real sign-in (fake Auth0), and the one password that fake accepts. */
export const signInOrigin = process.env.E2E_SIGNIN_ORIGIN!
export const signInPassword = process.env.E2E_SIGNIN_PASSWORD!
const project = process.env.E2E_SUPPORT_PROJECT ?? ''
const envFile = process.env.E2E_SUPPORT_ENV_FILE!
export const database = process.env.E2E_SUPPORT_DB!
if (!/^ntf42-e2e-[0-9a-f-]{36}$/.test(project) || !origin || !managerOrigin ||
    !employeeOrigin || !emptyManagerOrigin || !emptyEmployeeOrigin || !clientOrigin || !signInOrigin || !signInPassword ||
    !database || !envFile) {
  throw new Error('Run these tests with npm run test:e2e to provision an isolated stack')
}

/** Runs SQL in the stack's PostgreSQL (the Compose db service) and returns the trimmed output. */
export function sql(query: string) {
  return execFileSync('docker', ['compose', '--env-file', envFile, '-p', project,
    '-f', resolve(root, 'compose.yaml'), '-f', resolve(root, 'compose.support-test.yaml'),
    'exec', '-T', 'db', 'sh', '-c',
    'exec psql -X -A -t -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
  { input: query, encoding: 'utf8' }).trim()
}

export function quoted(value: string) { return `'${value.replaceAll("'", "''")}'` }

/** A stable, non-seed case number for a test-created UUID (within JavaScript's safe integer range). */
export function caseNumberFor(id: string) {
  return 1_000_000 + Number.parseInt(id.replaceAll('-', '').slice(0, 12), 16)
}
