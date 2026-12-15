package com.notify.collection;

/** A source could not be collected. The message is safe to store and show to staff. */
public class NoticeFeedException extends RuntimeException {

    public NoticeFeedException(String message, Throwable cause) {
        super(message, cause);
    }
}
