package com.devtiro.tickets.exceptions;

public class TicketTransferException extends EventTicketException {

  public TicketTransferException() {
  }

  public TicketTransferException(String message) {
    super(message);
  }

  public TicketTransferException(String message, Throwable cause) {
    super(message, cause);
  }
}
