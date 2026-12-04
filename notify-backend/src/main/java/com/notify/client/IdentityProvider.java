package com.notify.client;

/** Creates login identities (email + password). Implemented with Auth0; replaced by a mock in tests. */
public interface IdentityProvider {

    /**
     * Creates a login and returns its stable user ID (the access token's {@code sub} claim).
     *
     * @throws SignupRejectedException when the email or password is refused, with the field to correct
     * @throws IdentityProviderUnavailableException when the provider is not configured or cannot be reached
     */
    String createUser(String email, String password, String firstName, String lastName);

    /** The provider refused the details; {@code field} is the form field to correct. */
    class SignupRejectedException extends RuntimeException {
        private final String field;

        public SignupRejectedException(String field, String message) {
            super(message);
            this.field = field;
        }

        public String field() {
            return field;
        }
    }

    class IdentityProviderUnavailableException extends RuntimeException {
        public IdentityProviderUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
