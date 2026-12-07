package com.devtiro.tickets.exceptions;

public class EventNotPublishedException extends EventTicketException {

    public EventNotPublishedException() {
    }

    public EventNotPublishedException(String message) {
        super(message);
    }

    public EventNotPublishedException(String message, Throwable cause) {
        super(message, cause);
    }

    public EventNotPublishedException(Throwable cause) {
        super(cause);
    }

    public EventNotPublishedException(String message, Throwable cause, boolean enableSuppression,
                                      boolean writableStackTrace) {
        super(message, cause, enableSuppression, writableStackTrace);
    }
}