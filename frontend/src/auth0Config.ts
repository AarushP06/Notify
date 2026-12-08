export type Auth0Config = { domain: string; clientId: string; audience: string }

/** Auth0 settings from Vite env (VITE_AUTH0_*). Returns null when Auth0 is not configured. */
export function readAuth0Config(env: Record<string, string | undefined> = {
  VITE_AUTH0_DOMAIN: import.meta.env.VITE_AUTH0_DOMAIN,
  VITE_AUTH0_CLIENT_ID: import.meta.env.VITE_AUTH0_CLIENT_ID,
  VITE_AUTH0_AUDIENCE: import.meta.env.VITE_AUTH0_AUDIENCE,
}): Auth0Config | null {
  const domain = env.VITE_AUTH0_DOMAIN?.trim()
  const clientId = env.VITE_AUTH0_CLIENT_ID?.trim()
  const audience = env.VITE_AUTH0_AUDIENCE?.trim()
  if (!domain || !clientId || !audience) return null
  return { domain, clientId, audience }
}
