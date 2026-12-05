package com.notify.client;

import java.util.LinkedHashMap;
import java.util.Map;

import com.notify.client.IdentityProvider.IdentityProviderUnavailableException;
import com.notify.client.IdentityProvider.SignupRejectedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns registration failures into RFC 9457 problem responses. Problems with the visitor's
 * details list every field to correct in {@code fieldErrors} so the form shows them under each input.
 */
@RestControllerAdvice(assignableTypes = ClientAccountController.class)
class ClientApiExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidDetails(MethodArgumentNotValidException exception) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return invalid(fieldErrors);
    }

    @ExceptionHandler(SignupRejectedException.class)
    ProblemDetail rejected(SignupRejectedException exception) {
        return invalid(Map.of(exception.field(), exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail alreadyRegistered() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "This login already has a client account.");
        problem.setTitle("Client account already exists");
        return problem;
    }

    @ExceptionHandler(IdentityProviderUnavailableException.class)
    ProblemDetail unavailable() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Registration is unavailable right now. Please try again later.");
        problem.setTitle("Registration unavailable");
        return problem;
    }

    private static ProblemDetail invalid(Map<String, String> fieldErrors) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Some details are missing or invalid.");
        problem.setTitle("Invalid registration details");
        problem.setProperty("fieldErrors", fieldErrors);
        return problem;
    }
}
