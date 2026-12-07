package com.devtiro.tickets.services;

import com.devtiro.tickets.domain.entities.Ticket;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface TicketService {
  Page<Ticket> listTicketsForUser(UUID userId, Pageable pageable);

  Optional<Ticket> getTicketForUser(UUID userId, UUID ticketId);

  List<Ticket> purchaseTicket(UUID userId, UUID eventId, UUID ticketTypeId, int quantity);

  Ticket cancelTicket(UUID userId, UUID ticketId);

  Ticket transferTicket(UUID userId, UUID ticketId, String recipientEmail);
}
