import { spawn } from 'node:child_process'
import { randomBytes, randomUUID } from 'node:crypto'
import { mkdtemp, rm, writeFile, access } from 'node:fs/promises'
import { createServer } from 'node:net'
import { tmpdir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const frontend = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const root = resolve(frontend, '..')
// A fresh project and tmpfs database belong exclusively to this invocation.
const project = `ntf42-e2e-${randomUUID()}`
const database = process.env.E2E_SUPPORT_DB ?? 'ntf42_e2e'
if (!/^[a-zA-Z_][a-zA-Z0-9_]{0,62}$/.test(database)) throw new Error('Invalid E2E_SUPPORT_DB')

async function availablePort(): Promise<string> {
  const server = createServer()
  await new Promise<void>((ready, reject) => {
    server.once('error', reject)
    server.listen(0, '127.0.0.1', ready)
  })
  const address = server.address()
  if (!address || typeof address === 'string') throw new Error('Cannot allocate test port')
  await new Promise<void>((done, reject) => server.close(error => error ? reject(error) : done()))
  return String(address.port)
}

const httpsPort = process.env.E2E_SUPPORT_HTTPS_PORT ?? await availablePort()
const origin = new URL(process.env.E2E_SUPPORT_ORIGIN ?? `https://localhost:${httpsPort}`)
if (origin.protocol !== 'https:' || origin.hostname !== 'localhost'
    || origin.pathname !== '/' || origin.search || origin.hash || origin.username || origin.password) {
  throw new Error('E2E_SUPPORT_ORIGIN must be an HTTPS localhost origin for the temporary stack')
}
if (process.env.E2E_SUPPORT_HTTPS_PORT && (origin.port || '443') !== httpsPort) {
  throw new Error('E2E_SUPPORT_ORIGIN and E2E_SUPPORT_HTTPS_PORT must use the same port')
}
let httpPort = process.env.E2E_SUPPORT_HTTP_PORT ?? await availablePort()
while (httpPort === (origin.port || '443') && !process.env.E2E_SUPPORT_HTTP_PORT) {
  httpPort = await availablePort()
}
if (httpPort === (origin.port || '443')) throw new Error('Support HTTP and HTTPS ports must differ')
// NTF-24: a second app container signed in as a manager, reachable only on loopback.
let managerPort = process.env.E2E_MANAGER_PORT ?? await availablePort()
while ([httpPort, origin.port || '443'].includes(managerPort) && !process.env.E2E_MANAGER_PORT) {
  managerPort = await availablePort()
}
if ([httpPort, origin.port || '443'].includes(managerPort)) throw new Error('Manager port must differ from the support ports')
const allocated = [httpPort, origin.port || '443', managerPort]
async function distinctPort(configured?: string) {
  if (configured) {
    if (allocated.includes(configured)) throw new Error('E2E app ports must differ')
    allocated.push(configured)
    return configured
  }
  let port = await availablePort()
  while (allocated.includes(port)) port = await availablePort()
  allocated.push(port)
  return port
}
const employeePort = await distinctPort(process.env.E2E_EMPLOYEE_PORT)
const emptyManagerPort = await distinctPort(process.env.E2E_EMPTY_MANAGER_PORT)
const emptyEmployeePort = await distinctPort(process.env.E2E_EMPTY_EMPLOYEE_PORT)
const clientPort = await distinctPort(process.env.E2E_CLIENT_PORT)
// NTF-57: Notify with real sign-in, against the fake Auth0 (e2e/fake-auth0.ts).
const signInPort = await distinctPort(process.env.E2E_SIGNIN_PORT)
const env = {
  ...process.env,
  POSTGRES_DB: database,
  POSTGRES_USER: 'support_e2e',
  POSTGRES_PASSWORD: randomBytes(32).toString('hex'),
  APP_BIND_ADDRESS: '127.0.0.1',
  APP_PORT: httpPort,
  HTTPS_PORT: origin.port || '443',
  PUBLIC_HOST: origin.hostname,
  HSTS_MAX_AGE: '0',
  AUTH0_DOMAIN: '', AUTH0_CLIENT_ID: '', AUTH0_AUDIENCE: '',
  TLS_CERT_FILE: resolve(root, process.env.TLS_CERT_FILE || '.certs/localhost.pem'),
  TLS_KEY_FILE: resolve(root, process.env.TLS_KEY_FILE || '.certs/localhost-key.pem'),
  E2E_SUPPORT_PROJECT: project,
  E2E_SUPPORT_DB: database,
  E2E_SUPPORT_ORIGIN: origin.origin,
  E2E_SUPPORT_ENV_FILE: '',
  E2E_EMPLOYEE_PORT: employeePort,
  E2E_EMPLOYEE_ORIGIN: `https://localhost:${employeePort}`,
  E2E_MANAGER_PORT: managerPort,
  E2E_MANAGER_ORIGIN: `http://localhost:${managerPort}`,
  E2E_EMPTY_MANAGER_PORT: emptyManagerPort,
  E2E_EMPTY_MANAGER_ORIGIN: `http://localhost:${emptyManagerPort}`,
  E2E_EMPTY_EMPLOYEE_PORT: emptyEmployeePort,
  E2E_EMPTY_EMPLOYEE_ORIGIN: `http://localhost:${emptyEmployeePort}`,
  E2E_CLIENT_PORT: clientPort,
  E2E_CLIENT_ORIGIN: `http://localhost:${clientPort}`,
  E2E_SIGNIN_PORT: signInPort,
  E2E_SIGNIN_ORIGIN: `http://localhost:${signInPort}`,
  // The only password the fake Auth0 accepts, new for every run.
  E2E_SIGNIN_PASSWORD: randomBytes(18).toString('base64url'),
}
await access(env.TLS_CERT_FILE)
await access(env.TLS_KEY_FILE)
const temporary = await mkdtemp(join(tmpdir(), 'notify-support-e2e-'))
env.E2E_SUPPORT_ENV_FILE = join(temporary, 'empty.env')
// Explicitly ignore the developer's .env, including database/Auth0 settings.
await writeFile(env.E2E_SUPPORT_ENV_FILE, '')
const compose = ['compose', '--env-file', env.E2E_SUPPORT_ENV_FILE, '-p', project,
  '-f', join(root, 'compose.yaml'), '-f', join(root, 'compose.support-test.yaml')]
let active: ReturnType<typeof spawn> | undefined
let interrupted = false
const interrupt = () => { interrupted = true; active?.kill('SIGTERM') }
process.once('SIGINT', interrupt)
process.once('SIGTERM', interrupt)

async function run(command: string, args: string[]) {
  const code = await new Promise<number>((done, reject) => {
    active = spawn(command, args, { cwd: root, env, stdio: 'inherit' })
    active.once('error', reject)
    active.once('exit', code => done(code ?? 1))
  })
  active = undefined
  if (code !== 0) throw new Error(`${command} failed (exit ${code})`)
}

try {
  console.log(`Starting isolated support stack ${project} at ${origin.origin}`)
  await run('docker', [...compose, 'config', '--quiet'])
  await run('docker', [...compose, 'up', '--build', '-d', '--wait', '--wait-timeout', '180'])
  if (interrupted) throw new Error('Test run interrupted')
  // Forward all Playwright filters/projects unchanged; unfiltered runs include every suite.
  await run(process.execPath, [join(frontend, 'node_modules/@playwright/test/cli.js'),
    'test', '--config', join(frontend, 'playwright.config.ts'), ...process.argv.slice(2)])
} catch (error) {
  console.error(error instanceof Error ? error.message : error)
  process.exitCode = 1
  await run('docker', [...compose, 'logs', '--no-color']).catch(() => {})
} finally {
  // No volume deletion: the override replaces the named data volume with tmpfs.
  await run('docker', [...compose, 'down', '--rmi', 'local']).catch(error => {
    console.error(error instanceof Error ? error.message : error)
    process.exitCode = 1
  })
  await rm(temporary, { recursive: true, force: true })
  process.removeListener('SIGINT', interrupt)
  process.removeListener('SIGTERM', interrupt)
  if (interrupted) process.exitCode = 1
}
