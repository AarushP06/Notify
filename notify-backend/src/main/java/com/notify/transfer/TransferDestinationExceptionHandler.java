package com.notify.transfer;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Refused destinations become HTTP 400 with {@code fieldErrors}, shown under each field. Nothing is saved. */
@RestControllerAdvice(assignableTypes = TransferDestinationController.class)
class TransferDestinationExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidDetails(MethodArgumentNotValidException exception) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return invalid(fieldErrors);
    }

    @ExceptionHandler(InvalidTransferDestinationException.class)
    ProblemDetail invalidAddress(InvalidTransferDestinationException exception) {
        return invalid(Map.of(exception.field(), exception.getMessage()));
    }

    // Unknown team or method values, or a body that is not JSON.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Choose a destination team and a delivery method from the list.");
        problem.setTitle("Invalid transfer destination");
        return problem;
    }

    private static ProblemDetail invalid(Map<String, String> fieldErrors) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The destination was not saved.");
        problem.setTitle("Invalid transfer destination");
        problem.setProperty("fieldErrors", fieldErrors);
        return problem;
    }
}
