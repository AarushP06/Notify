package com.notify.account;

import java.util.Locale;
import java.util.Set;

import com.notify.account.UserAccount.Language;
import com.notify.account.UserAccount.Permission;
import com.notify.security.Role;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The Create account and Edit account forms (UC-05, Figma figures 41 and 43).
 * Each message is shown under the matching form field.
 */
public record AccountRequest(
        @NotBlank(message = "Enter the full name.")
        @Size(max = 150, message = "Full name must be 150 characters or fewer.")
        String fullName,

        @NotBlank(message = "Enter the work email.")
        // name@domain.tld with no spaces inside; spaces around it are removed before saving.
        // (@Email alone would accept "name@host" without a dot.) Blank is left to @NotBlank.
        @Pattern(regexp = "^\\s*$|^\\s*[^@\\s]+@[^@\\s]+\\.[^@\\s]+\\s*$",
                message = "Enter a valid email, like name@sunlife.com.")
        @Size(max = 254, message = "Email must be 254 characters or fewer.")
        String email,

        @NotNull(message = "Choose a role.")
        Role role,

        @NotNull(message = "Choose a language.")
        Language language,

        Set<Permission> permissions) {

    /** Clients register themselves (NTF-4); managers only create staff accounts. */
    @AssertTrue(message = "Choose Employee or Manager.")
    boolean isStaffRole() {
        return role == null || role == Role.EMPLOYEE || role == Role.MANAGER;
    }

    String normalizedFullName() {
        return fullName.strip().replaceAll("\\s+", " ");
    }

    /** Lowercase, the way Auth0 stores emails, so Notify and Auth0 always hold the same address. */
    String normalizedEmail() {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    Set<Permission> permissionsOrEmpty() {
        return permissions == null ? Set.of() : permissions;
    }
}
