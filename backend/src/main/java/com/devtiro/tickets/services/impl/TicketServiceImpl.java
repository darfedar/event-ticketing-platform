package com.devtiro.tickets.services.impl;

import com.devtiro.tickets.domain.entities.*;
import com.devtiro.tickets.exceptions.*;
import com.devtiro.tickets.repositories.QrCodeRepository;
import com.devtiro.tickets.repositories.TicketRepository;
import com.devtiro.tickets.repositories.TicketTypeRepository;
import com.devtiro.tickets.repositories.UserRepository;
import com.devtiro.tickets.services.QrCodeService;
import com.devtiro.tickets.services.TicketService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketServiceImpl implements TicketService {

  private final TicketRepository ticketRepository;
  private final TicketTypeRepository ticketTypeRepository;
  private final UserRepository userRepository;
  private final QrCodeRepository qrCodeRepository;
  private final QrCodeService qrCodeService;

  @Override
  public Page<Ticket> listTicketsForUser(UUID userId, Pageable pageable) {
    return ticketRepository.findByPurchaserId(userId, pageable);
  }

  @Override
  public Optional<Ticket> getTicketForUser(UUID userId, UUID ticketId) {
    return ticketRepository.findByIdAndPurchaserId(ticketId, userId);
  }

    @Override
    @Transactional
    public List<Ticket> purchaseTicket(UUID userId, UUID eventId, UUID ticketTypeId, int quantity) {
        // 1. Fetch the user
        User purchaser = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(
                        String.format("User with ID '%s' not found", userId)
                ));

        // 2. Fetch the ticket type with pessimistic lock to prevent overselling
        TicketType ticketType = ticketTypeRepository.findByIdWithLock(ticketTypeId)
                .orElseThrow(() -> new TicketTypeNotFoundException(
                        String.format("Ticket type with ID '%s' not found", ticketTypeId)
                ));

        // 3. Verify the ticket type belongs to the correct event
        Event event = ticketType.getEvent();
        if (event == null || !event.getId().equals(eventId)) {
            throw new TicketTypeNotFoundException(
                    String.format("Ticket type with ID '%s' not found for event '%s'", ticketTypeId, eventId)
            );
        }

        // 4. Verify the event is published
        if (!EventStatusEnum.PUBLISHED.equals(event.getStatus())) {
            throw new EventNotPublishedException(
                    String.format("Event '%s' is not available for ticket purchases", event.getName())
            );
        }

        // 5. Verify we are within the sales window
        LocalDateTime now = LocalDateTime.now();
        if (event.getSalesStart() != null && now.isBefore(event.getSalesStart())) {
            throw new SalesWindowClosedException(
                    String.format("Ticket sales for event '%s' have not started yet", event.getName())
            );
        }
        if (event.getSalesEnd() != null && now.isAfter(event.getSalesEnd())) {
            throw new SalesWindowClosedException(
                    String.format("Ticket sales for event '%s' have ended", event.getName())
            );
        }

        // 6. Check availability (count existing tickets vs totalAvailable)
        int soldCount = ticketRepository.countByTicketTypeId(ticketTypeId);
        if (ticketType.getTotalAvailable() != null && (soldCount + quantity) > ticketType.getTotalAvailable()) {
            throw new TicketsSoldOutException(
                    String.format("Not enough tickets available for type '%s'. Requested: %d, Available: %d",
                            ticketType.getName(), quantity, ticketType.getTotalAvailable() - soldCount)
            );
        }

        // 7. Create the tickets
        List<Ticket> purchasedTickets = new ArrayList<>();
        for (int i = 0; i < quantity; i++) {
            Ticket ticket = Ticket.builder()
                    .status(TicketStatusEnum.PURCHASED)
                    .ticketType(ticketType)
                    .purchaser(purchaser)
                    .build();

            Ticket savedTicket = ticketRepository.save(ticket);

            // 8. Generate QR code for each ticket
            qrCodeService.generateQrCode(savedTicket);

            purchasedTickets.add(savedTicket);
        }

        return purchasedTickets;
    }

    @Override
    @Transactional
    public Ticket cancelTicket(UUID userId, UUID ticketId) {
        Ticket ticket = ticketRepository.findByIdAndPurchaserId(ticketId, userId)
                .orElseThrow(() -> new TicketNotFoundException(
                        String.format("Ticket with ID '%s' not found for user", ticketId)
                ));

        if (TicketStatusEnum.CANCELLED.equals(ticket.getStatus())) {
            throw new TicketCancellationException("Ticket has already been cancelled");
        }

        Event event = ticket.getTicketType() != null ? ticket.getTicketType().getEvent() : null;
        if (event != null && event.getStart() != null && LocalDateTime.now().isAfter(event.getStart())) {
            throw new TicketCancellationException("Cannot cancel ticket for an event that has already started");
        }

        if (hasValidValidation(ticket)) {
            throw new TicketCancellationException("Cannot cancel a ticket that has already been used");
        }

        ticket.setStatus(TicketStatusEnum.CANCELLED);
        return ticketRepository.save(ticket);
    }

    @Override
    @Transactional
    public Ticket transferTicket(UUID userId, UUID ticketId, String recipientEmail) {
        Ticket ticket = ticketRepository.findByIdWithLock(ticketId)
                .orElseThrow(() -> new TicketNotFoundException(
                        String.format("Ticket with ID '%s' not found", ticketId)
                ));

        if (ticket.getPurchaser() == null || !ticket.getPurchaser().getId().equals(userId)) {
            throw new TicketNotFoundException(
                    String.format("Ticket with ID '%s' not found for user", ticketId)
            );
        }

        if (!TicketStatusEnum.PURCHASED.equals(ticket.getStatus())) {
            throw new TicketTransferException("Only purchased tickets can be transferred");
        }

        Event event = ticket.getTicketType() != null ? ticket.getTicketType().getEvent() : null;
        if (event != null) {
            if (!EventStatusEnum.PUBLISHED.equals(event.getStatus())) {
                throw new TicketTransferException("Cannot transfer ticket for an unpublished or cancelled event");
            }
            if (event.getEnd() != null && LocalDateTime.now().isAfter(event.getEnd())) {
                throw new TicketTransferException("Cannot transfer ticket for an event that has already ended");
            }
        }

        if (hasValidValidation(ticket)) {
            throw new TicketTransferException("Cannot transfer a ticket that has already been used");
        }

        User recipient = userRepository.findByEmailIgnoreCase(recipientEmail.trim())
                .orElseThrow(() -> new UserNotFoundException(
                        String.format("User with email '%s' not found", recipientEmail)
                ));

        if (recipient.getId().equals(userId)) {
            throw new TicketTransferException("Cannot transfer a ticket to yourself");
        }

        List<QrCode> activeQrCodes = qrCodeRepository.findByTicketIdAndStatus(ticketId, QrCodeStatusEnum.ACTIVE);
        activeQrCodes.forEach(qr -> qr.setStatus(QrCodeStatusEnum.EXPIRED));
        qrCodeRepository.saveAll(activeQrCodes);

        ticket.setPurchaser(recipient);
        Ticket savedTicket = ticketRepository.saveAndFlush(ticket);
        qrCodeService.generateQrCode(savedTicket);

        return savedTicket;
    }

    private boolean hasValidValidation(Ticket ticket) {
        return ticket.getValidations() != null && ticket.getValidations().stream()
                .anyMatch(v -> TicketValidationStatusEnum.VALID.equals(v.getStatus()));
    }
}
