package com.notify.support;

/** The ticket is not in a state that allows this action (HTTP 409). The message is shown to the manager. */
class SupportTicketStateException extends RuntimeException {
    SupportTicketStateException(String message) {
        super(message);
    }
}
