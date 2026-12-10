package com.notify.notice;

/** A name search that cannot run (too short or too long). The message is shown to the user. */
class InvalidNoticeSearchException extends RuntimeException {

    InvalidNoticeSearchException(String message) {
        super(message);
    }
}
