/**
 * NTF-21: turns an Auth0 sign-in error (from the redirect callback) into a short message for the
 * sign-in page. Auth0's own descriptions can be technical, so only known codes get a specific message.
 */
export function signInErrorMessage(error: unknown): string | null {
  if (!error) return null
  const code = typeof error === 'object' && 'error' in error && typeof error.error === 'string' ? error.error : null
  const description = error instanceof Error ? error.message : ''

  switch (code) {
    case 'access_denied':
      return 'Sign-in was cancelled or access was denied. Please try again, or contact your manager if this keeps happening.'
    case 'unauthorized':
      return 'This account is blocked. Contact your manager to restore access.'
    case 'login_required':
    case 'interaction_required':
    case 'consent_required':
      return 'Sign-in was not completed. Please try again.'
    case 'temporarily_unavailable':
    case 'server_error':
      return 'Sign-in is unavailable right now. Please try again in a few minutes.'
  }
  // The callback was opened twice, or the sign-in started in another tab or too long ago.
  if (/invalid state|missing transaction/i.test(description)) {
    return 'Your sign-in session expired. Please try again.'
  }
  return 'We could not sign you in. Please try again.'
}
