/**
 * NTF-21: Auth0 post-login Action "Add Notify roles".
 *
 * Copies the user's Notify roles (EMPLOYEE, MANAGER) into the access token claim the Notify API
 * reads (notify.auth0.roles-claim, default https://notify.local/roles):
 * - first from app_metadata.roles, which Manage User Accounts (NTF-3) sets when a manager creates
 *   an account or changes its role, so the new role applies at the user's next sign-in;
 * - otherwise from Auth0 RBAC (User Management > Roles), for staff set up in the dashboard.
 *
 * The claim is only added when the user has at least one role. The API treats a token WITHOUT the
 * claim as a CLIENT, but a token whose claim lists no known role (including an empty list) gets no
 * role at all (403), so clients must not receive an empty claim.
 *
 * Deploy: Auth0 Dashboard > Actions > Library > Create Action > "Login / Post Login", paste this
 * file, Deploy, then add it to the Login flow (Actions > Triggers > post-login).
 * This file is the reviewed source; Auth0 does not read it from the repository.
 */
const ROLES_CLAIM = 'https://notify.local/roles'

exports.onExecutePostLogin = async (event, api) => {
  const fromMetadata = event.user.app_metadata && event.user.app_metadata.roles
  const roles = (Array.isArray(fromMetadata) && fromMetadata.length > 0)
    ? fromMetadata
    : (event.authorization && event.authorization.roles) || []
  // No claim for clients: the API treats a token without the claim as CLIENT.
  if (roles.length > 0) {
    api.accessToken.setCustomClaim(ROLES_CLAIM, roles)
  }
}
