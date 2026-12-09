package com.notify.account;

import java.util.LinkedHashMap;
import java.util.Map;

import com.notify.account.AccountService.AccountNotFoundException;
import com.notify.account.IdentityProviderGateway.EmailAlreadyUsedException;
import com.notify.account.IdentityProviderGateway.IdentityProviderUnavailableException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Account form problems as RFC 9457 responses. Problems with the details list each field to
 * correct in {@code fieldErrors}, so the form shows the message under that field (E1).
 */
@RestControllerAdvice(assignableTypes = AccountController.class)
class AccountApiExceptionHandler {

    private static final String EMAIL_ALREADY_USED = "This email is already used by another account.";

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidDetails(MethodArgumentNotValidException exception) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                // isStaffRole() is a check on the role field.
                fieldErrors.putIfAbsent("staffRole".equals(error.getField()) ? "role" : error.getField(),
                        error.getDefaultMessage()));
        return invalid(HttpStatus.BAD_REQUEST, fieldErrors);
    }

    /** An unknown role, language or permission value, or JSON that cannot be read. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable() {
        return invalid(HttpStatus.BAD_REQUEST, Map.of());
    }

    @ExceptionHandler({EmailAlreadyUsedException.class, DataIntegrityViolationException.class})
    ProblemDetail emailAlreadyUsed() {
        var problem = invalid(HttpStatus.CONFLICT, Map.of("email", EMAIL_ALREADY_USED));
        problem.setTitle("Email already used");
        return problem;
    }

    @ExceptionHandler(AccountNotFoundException.class)
    ProblemDetail notFound() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This account does not exist.");
        problem.setTitle("Account not found");
        return problem;
    }

    @ExceptionHandler(IdentityProviderUnavailableException.class)
    ProblemDetail unavailable() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The account could not be saved. Nothing was changed. Please try again later.");
        problem.setTitle("Account service unavailable");
        return problem;
    }

    private static ProblemDetail invalid(HttpStatus status, Map<String, String> fieldErrors) {
        var problem = ProblemDetail.forStatusAndDetail(status, "Some details are missing or invalid.");
        problem.setTitle("Invalid account details");
        problem.setProperty("fieldErrors", fieldErrors);
        return problem;
    }
}
