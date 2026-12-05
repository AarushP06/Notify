import { describe, expect, it } from 'vitest'
import { readAuth0Config } from './auth0Config'

describe('Auth0 configuration', () => {
  it('reads Auth0 settings only when all are present', () => {
    expect(readAuth0Config({})).toBeNull()
    expect(readAuth0Config({ VITE_AUTH0_DOMAIN: 'notify.ca.auth0.com', VITE_AUTH0_CLIENT_ID: 'abc' })).toBeNull()
    expect(readAuth0Config({
      VITE_AUTH0_DOMAIN: 'notify.ca.auth0.com', VITE_AUTH0_CLIENT_ID: 'abc', VITE_AUTH0_AUDIENCE: 'https://api.notify.local',
    })).toEqual({ domain: 'notify.ca.auth0.com', clientId: 'abc', audience: 'https://api.notify.local' })
  })
})
