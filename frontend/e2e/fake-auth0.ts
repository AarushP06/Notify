// NTF-57 E2E only: a stand-in for Auth0's token endpoint inside the isolated test stack.
// Notify's backend sends sign-ins here (AUTH0_SIGNIN_BASE_URL) and checks the tokens against /.well-known/jwks.json,
// exactly as it does with the real Auth0. Never run this outside compose.support-test.yaml.
import { createHash, generateKeyPairSync, randomUUID, sign } from 'node:crypto'
import { createServer, type IncomingMessage, type ServerResponse } from 'node:http'

const issuer = required('FAKE_AUTH0_ISSUER')
const audience = required('FAKE_AUTH0_AUDIENCE')
const clientId = required('FAKE_AUTH0_CLIENT_ID')
const acceptedPassword = required('FAKE_AUTH0_PASSWORD')
const rolesClaim = 'https://notify.local/roles'
const kid = randomUUID()
const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
const jwks = { keys: [{ ...publicKey.export({ format: 'jwk' }), kid, alg: 'RS256', use: 'sig' }] }

function required(name: string) {
  const value = process.env[name]
  if (!value) throw new Error(`${name} is required`)
  return value
}

const base64url = (value: string) => Buffer.from(value).toString('base64url')

/** Test accounts: any address @e2e.test; the part before the first dot or @ picks the role. */
function rolesFor(email: string) {
  if (email.startsWith('manager')) return ['MANAGER']
  if (email.startsWith('employee')) return ['EMPLOYEE']
  return []
}

function accessToken(email: string) {
  const now = Math.floor(Date.now() / 1000)
  const header = base64url(JSON.stringify({ alg: 'RS256', typ: 'JWT', kid }))
  const payload = base64url(JSON.stringify({
    iss: issuer, aud: [audience], iat: now, exp: now + 600, scope: 'openid',
    sub: `auth0|e2e-${createHash('sha256').update(email).digest('hex').slice(0, 24)}`,
    [rolesClaim]: rolesFor(email),
  }))
  const signature = sign('sha256', Buffer.from(`${header}.${payload}`), privateKey).toString('base64url')
  return `${header}.${payload}.${signature}`
}

function send(response: ServerResponse, status: number, body: unknown) {
  response.writeHead(status, { 'content-type': 'application/json', 'cache-control': 'no-store' })
  response.end(JSON.stringify(body))
}

async function readJson(request: IncomingMessage): Promise<Record<string, unknown>> {
  let text = ''
  for await (const chunk of request) text += chunk
  try { return JSON.parse(text) } catch { return {} }
}

createServer(async (request, response) => {
  if (request.method === 'GET' && request.url === '/health') return send(response, 200, { status: 'UP' })
  if (request.method === 'GET' && request.url === '/.well-known/jwks.json') return send(response, 200, jwks)
  if (request.method !== 'POST' || request.url !== '/oauth/token') return send(response, 404, { error: 'not_found' })

  const body = await readJson(request)
  if (body.grant_type !== 'http://auth0.com/oauth/grant-type/password-realm' || body.client_id !== clientId
      || body.audience !== audience || body.realm !== 'Username-Password-Authentication') {
    return send(response, 403, { error: 'unauthorized_client', error_description: 'Unexpected sign-in request.' })
  }
  const email = String(body.username ?? '').trim().toLowerCase()
  if (!/^[a-z0-9.+-]+@e2e\.test$/.test(email) || body.password !== acceptedPassword) {
    return send(response, 403, { error: 'invalid_grant', error_description: 'Wrong email or password.' })
  }
  send(response, 200, { access_token: accessToken(email), token_type: 'Bearer', expires_in: 600 })
}).listen(8080, '0.0.0.0', () => console.log('Fake Auth0 listening on 8080'))
