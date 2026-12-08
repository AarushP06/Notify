package com.notify.transfer;

/** A destination detail that is well-formed JSON but not acceptable, e.g. an email without a domain. */
public class InvalidTransferDestinationException extends RuntimeException {

    private final String field;

    public InvalidTransferDestinationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
