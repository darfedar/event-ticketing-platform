package com.devtiro.tickets.controllers;

import static com.devtiro.tickets.util.JwtUtil.parseUserId;

import com.devtiro.tickets.domain.dtos.PurchaseTicketRequestDto;
import com.devtiro.tickets.domain.dtos.PurchaseTicketResponseDto;
import com.devtiro.tickets.domain.entities.Ticket;
import com.devtiro.tickets.mappers.TicketMapper;
import com.devtiro.tickets.services.TicketService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/published-events")
@RequiredArgsConstructor
public class PurchaseController {

    private final TicketService ticketService;
    private final TicketMapper ticketMapper;

    @PostMapping(path = "/{eventId}/ticket-types/{ticketTypeId}/purchase")
    public ResponseEntity<List<PurchaseTicketResponseDto>> purchaseTicket(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID eventId,
            @PathVariable UUID ticketTypeId,
            @Valid @RequestBody PurchaseTicketRequestDto purchaseRequest
    ) {
        UUID userId = parseUserId(jwt);
        List<Ticket> tickets = ticketService.purchaseTicket(userId, eventId, ticketTypeId, purchaseRequest.getQuantity());
        List<PurchaseTicketResponseDto> responseDtos = tickets.stream()
                .map(ticketMapper::toPurchaseTicketResponseDto)
                .toList();
        return new ResponseEntity<>(responseDtos, HttpStatus.CREATED);
    }
}