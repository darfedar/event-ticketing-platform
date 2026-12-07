package com.devtiro.tickets.exceptions;

public class TicketCancellationException extends EventTicketException {

  public TicketCancellationException() {
  }

  public TicketCancellationException(String message) {
    super(message);
  }

  public TicketCancellationException(String message, Throwable cause) {
    super(message, cause);
  }

  public TicketCancellationException(Throwable cause) {
    super(cause);
  }

  public TicketCancellationException(String message, Throwable cause, boolean enableSuppression,
      boolean writableStackTrace) {
    super(message, cause, enableSuppression, writableStackTrace);
  }
}

