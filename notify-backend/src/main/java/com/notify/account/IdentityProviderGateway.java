package com.notify.account;

import com.notify.security.Role;

/**
 * Keeps the staff login in Auth0 in step with the Notify account (UC-05). Implemented by
 * {@link Auth0ManagementGateway}; replaced by a mock in tests so the domain does not depend on Auth0.
 *
 * <p>The role is stored on the Auth0 user ({@code app_metadata.roles}). The Auth0 post-login Action
 * copies it into the access token's roles claim, so a changed role applies at the user's next sign-in.
 */
public interface IdentityProviderGateway {

    /**
     * Creates the staff login and emails the user a link to choose their password.
     *
     * @return the Auth0 user ID (the access token's {@code sub} claim)
     * @throws EmailAlreadyUsedException when Auth0 already has a user with this email
     * @throws IdentityProviderUnavailableException when Auth0 is not configured or cannot be reached
     */
    String createUser(String email, String fullName, Role role);

    /** Updates the name, email and role of an existing login. */
    void updateUser(String authSubject, String email, String fullName, Role role);

    class EmailAlreadyUsedException extends RuntimeException {
        public EmailAlreadyUsedException() {
            super("This email is already used by another account.");
        }
    }

    class IdentityProviderUnavailableException extends RuntimeException {
        public IdentityProviderUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
