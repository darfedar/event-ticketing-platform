package com.devtiro.tickets.exceptions;

public class SalesWindowClosedException extends EventTicketException {

    public SalesWindowClosedException() {
    }

    public SalesWindowClosedException(String message) {
        super(message);
    }

    public SalesWindowClosedException(String message, Throwable cause) {
        super(message, cause);
    }

    public SalesWindowClosedException(Throwable cause) {
        super(cause);
    }

    public SalesWindowClosedException(String message, Throwable cause, boolean enableSuppression,
                                      boolean writableStackTrace) {
        super(message, cause, enableSuppression, writableStackTrace);
    }
}