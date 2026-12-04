package com.notify.client;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Details a visitor submits on the "Create your client account" page (NTF-4).
 * Each message is shown under the matching form field.
 */
public record ClientRegistrationRequest(
        @NotBlank(message = "Enter your first name.")
        @Size(max = 100, message = "First name must be 100 characters or fewer.")
        String firstName,

        @NotBlank(message = "Enter your last name.")
        @Size(max = 100, message = "Last name must be 100 characters or fewer.")
        String lastName,

        @NotBlank(message = "Enter your email.")
        @Email(message = "Enter a valid email, like name@example.com.")
        @Size(max = 254, message = "Email must be 254 characters or fewer.")
        String email,

        // Meets Auth0's default "Good" password policy (8+ characters, 3 character types).
        @NotBlank(message = "Enter a password.")
        // Empty is left to @NotBlank, so a blank field only says "Enter a password."
        @Pattern(regexp = "^$|^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,128}$",
                message = "Use at least 8 characters, with uppercase, lowercase and a number.")
        String password,

        // Optional. Digits with an optional leading +, spaces, dashes, dots or parentheses.
        @Pattern(regexp = "^$|^\\+?[0-9][0-9 ().-]{6,19}$", message = "Enter a valid phone number.")
        String phoneNumber) {

    @Override
    public String toString() {
        // Never log the password.
        return "ClientRegistrationRequest[firstName=%s, lastName=%s, email=%s]".formatted(firstName, lastName, email);
    }
}
