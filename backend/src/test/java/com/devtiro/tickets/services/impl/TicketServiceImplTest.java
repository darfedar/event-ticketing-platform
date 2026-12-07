package com.devtiro.tickets.services.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.devtiro.tickets.domain.entities.Event;
import com.devtiro.tickets.domain.entities.EventStatusEnum;
import com.devtiro.tickets.domain.entities.QrCode;
import com.devtiro.tickets.domain.entities.QrCodeStatusEnum;
import com.devtiro.tickets.domain.entities.Ticket;
import com.devtiro.tickets.domain.entities.TicketStatusEnum;
import com.devtiro.tickets.domain.entities.TicketType;
import com.devtiro.tickets.domain.entities.TicketValidation;
import com.devtiro.tickets.domain.entities.TicketValidationStatusEnum;
import com.devtiro.tickets.domain.entities.User;
import com.devtiro.tickets.exceptions.EventNotPublishedException;
import com.devtiro.tickets.exceptions.SalesWindowClosedException;
import com.devtiro.tickets.exceptions.TicketCancellationException;
import com.devtiro.tickets.exceptions.TicketNotFoundException;
import com.devtiro.tickets.exceptions.TicketTransferException;
import com.devtiro.tickets.exceptions.TicketTypeNotFoundException;
import com.devtiro.tickets.exceptions.TicketsSoldOutException;
import com.devtiro.tickets.repositories.QrCodeRepository;
import com.devtiro.tickets.repositories.TicketRepository;
import com.devtiro.tickets.repositories.TicketTypeRepository;
import com.devtiro.tickets.repositories.UserRepository;
import com.devtiro.tickets.services.QrCodeService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TicketServiceImplTest {

  @Mock
  private TicketRepository ticketRepository;
  @Mock
  private TicketTypeRepository ticketTypeRepository;
  @Mock
  private UserRepository userRepository;
  @Mock
  private QrCodeRepository qrCodeRepository;
  @Mock
  private QrCodeService qrCodeService;

  @InjectMocks
  private TicketServiceImpl ticketService;

  private UUID userId = UUID.randomUUID();
  private UUID eventId = UUID.randomUUID();
  private UUID ticketTypeId = UUID.randomUUID();
  private User testUser;
  private Event testEvent;
  private TicketType testTicketType;

  @BeforeEach
  void setUp() {
    testUser = new User();
    testUser.setId(userId);

    testEvent = Event.builder()
        .id(eventId)
        .name("Test Concert")
        .status(EventStatusEnum.PUBLISHED)
        .salesStart(LocalDateTime.now().minusDays(1))
        .salesEnd(LocalDateTime.now().plusDays(7))
        .build();

    testTicketType = TicketType.builder()
        .id(ticketTypeId)
        .name("General Admission")
        .price(50.0)
        .totalAvailable(10)
        .event(testEvent)
        .build();
  }

  @Test
  void purchaseTicket_Success() {
    when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
    when(ticketTypeRepository.findByIdWithLock(ticketTypeId)).thenReturn(Optional.of(testTicketType));
    when(ticketRepository.countByTicketTypeId(ticketTypeId)).thenReturn(0);
    when(ticketRepository.save(any(Ticket.class))).thenAnswer(i -> i.getArgument(0));
    when(qrCodeService.generateQrCode(any(Ticket.class))).thenReturn(new QrCode());

    List<Ticket> tickets = ticketService.purchaseTicket(userId, eventId, ticketTypeId, 2);

    assertNotNull(tickets);
    assertEquals(2, tickets.size());
    assertEquals(TicketStatusEnum.PURCHASED, tickets.get(0).getStatus());
    verify(ticketRepository, times(2)).save(any(Ticket.class));
    verify(qrCodeService, times(2)).generateQrCode(any(Ticket.class));
  }

  @Test
  void purchaseTicket_ThrowsWhenNotEnoughTickets() {
    when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
    when(ticketTypeRepository.findByIdWithLock(ticketTypeId)).thenReturn(Optional.of(testTicketType));
    when(ticketRepository.countByTicketTypeId(ticketTypeId)).thenReturn(9); // 9 sold out of 10

    assertThrows(TicketsSoldOutException.class, () -> ticketService.purchaseTicket(userId, eventId, ticketTypeId, 2));
    verify(ticketRepository, never()).save(any());
  }

  @Test
  void purchaseTicket_ThrowsWhenEventNotPublished() {
    testEvent.setStatus(EventStatusEnum.DRAFT);
    when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
    when(ticketTypeRepository.findByIdWithLock(ticketTypeId)).thenReturn(Optional.of(testTicketType));

    assertThrows(EventNotPublishedException.class,
        () -> ticketService.purchaseTicket(userId, eventId, ticketTypeId, 1));
  }

  @Test
  void purchaseTicket_ThrowsWhenSalesClosed() {
    testEvent.setSalesEnd(LocalDateTime.now().minusDays(1));
    when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
    when(ticketTypeRepository.findByIdWithLock(ticketTypeId)).thenReturn(Optional.of(testTicketType));

    assertThrows(SalesWindowClosedException.class,
        () -> ticketService.purchaseTicket(userId, eventId, ticketTypeId, 1));
  }

  @Test
  void purchaseTicket_ThrowsWhenTicketTypeNotFound() {
    when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
    when(ticketTypeRepository.findByIdWithLock(ticketTypeId)).thenReturn(Optional.empty());

    assertThrows(TicketTypeNotFoundException.class,
        () -> ticketService.purchaseTicket(userId, eventId, ticketTypeId, 1));
  }

  @Test
  void cancelTicket_Success() {
    Ticket ticket = Ticket.builder()
        .id(UUID.randomUUID())
        .status(TicketStatusEnum.PURCHASED)
        .ticketType(testTicketType)
        .purchaser(testUser)
        .build();

    when(ticketRepository.findByIdAndPurchaserId(ticket.getId(), userId))
        .thenReturn(Optional.of(ticket));
    when(ticketRepository.save(any(Ticket.class))).thenAnswer(i -> i.getArgument(0));

    Ticket cancelled = ticketService.cancelTicket(userId, ticket.getId());

    assertNotNull(cancelled);
    assertEquals(TicketStatusEnum.CANCELLED, cancelled.getStatus());
    verify(ticketRepository).save(ticket);
  }

  @Test
  void cancelTicket_ThrowsWhenAlreadyCancelled() {
    Ticket ticket = Ticket.builder()
        .id(UUID.randomUUID())
        .status(TicketStatusEnum.CANCELLED)
        .ticketType(testTicketType)
        .purchaser(testUser)
        .build();

    when(ticketRepository.findByIdAndPurchaserId(ticket.getId(), userId))
        .thenReturn(Optional.of(ticket));

    assertThrows(TicketCancellationException.class, () -> ticketService.cancelTicket(userId, ticket.getId()));
    verify(ticketRepository, never()).save(any());
  }

  @Test
  void cancelTicket_ThrowsWhenEventAlreadyStarted() {
    testEvent.setStart(LocalDateTime.now().minusHours(1)); // Event started 1 hour ago
    Ticket ticket = Ticket.builder()
        .id(UUID.randomUUID())
        .status(TicketStatusEnum.PURCHASED)
        .ticketType(testTicketType)
        .purchaser(testUser)
        .build();

    when(ticketRepository.findByIdAndPurchaserId(ticket.getId(), userId))
        .thenReturn(Optional.of(ticket));

    assertThrows(TicketCancellationException.class, () -> ticketService.cancelTicket(userId, ticket.getId()));
    verify(ticketRepository, never()).save(any());
  }

  private Ticket buildTicket(TicketStatusEnum status) {
    return Ticket.builder()
        .id(UUID.randomUUID())
        .status(status)
        .ticketType(testTicketType)
        .purchaser(testUser)
        .build();
  }

  @Test
  void transferTicket_Success_RotatesQrCode() {
    User recipient = new User();
    recipient.setId(UUID.randomUUID());
    recipient.setEmail("recipient@example.com");
    testEvent.setEnd(LocalDateTime.now().plusDays(7));

    Ticket ticket = buildTicket(TicketStatusEnum.PURCHASED);
    QrCode activeQr = QrCode.builder().id(UUID.randomUUID()).status(QrCodeStatusEnum.ACTIVE).ticket(ticket).build();

    when(ticketRepository.findByIdWithLock(ticket.getId())).thenReturn(Optional.of(ticket));
    when(userRepository.findByEmailIgnoreCase("recipient@example.com")).thenReturn(Optional.of(recipient));
    when(qrCodeRepository.findByTicketIdAndStatus(ticket.getId(), QrCodeStatusEnum.ACTIVE)).thenReturn(List.of(activeQr));
    when(ticketRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    when(qrCodeService.generateQrCode(any())).thenReturn(new QrCode());

    Ticket transferred = ticketService.transferTicket(userId, ticket.getId(), "recipient@example.com");

    assertEquals(recipient, transferred.getPurchaser());
    assertEquals(QrCodeStatusEnum.EXPIRED, activeQr.getStatus());
    verify(qrCodeRepository).saveAll(List.of(activeQr));
    verify(qrCodeService).generateQrCode(ticket);
  }

  @Test
  void transferTicket_ThrowsWhenNotOwner() {
    Ticket ticket = buildTicket(TicketStatusEnum.PURCHASED);
    User other = new User();
    other.setId(UUID.randomUUID());
    ticket.setPurchaser(other);
    when(ticketRepository.findByIdWithLock(ticket.getId())).thenReturn(Optional.of(ticket));

    assertThrows(TicketNotFoundException.class,
        () -> ticketService.transferTicket(userId, ticket.getId(), "recipient@example.com"));
    verify(ticketRepository, never()).saveAndFlush(any());
  }

  @Test
  void transferTicket_ThrowsWhenAlreadyUsed() {
    Ticket ticket = buildTicket(TicketStatusEnum.PURCHASED);
    ticket.setValidations(List.of(TicketValidation.builder().status(TicketValidationStatusEnum.VALID).build()));
    when(ticketRepository.findByIdWithLock(ticket.getId())).thenReturn(Optional.of(ticket));

    assertThrows(TicketTransferException.class,
        () -> ticketService.transferTicket(userId, ticket.getId(), "recipient@example.com"));
    verify(ticketRepository, never()).saveAndFlush(any());
  }

  @Test
  void transferTicket_ThrowsWhenCancelled() {
    Ticket ticket = buildTicket(TicketStatusEnum.CANCELLED);
    when(ticketRepository.findByIdWithLock(ticket.getId())).thenReturn(Optional.of(ticket));

    assertThrows(TicketTransferException.class,
        () -> ticketService.transferTicket(userId, ticket.getId(), "recipient@example.com"));
    verify(ticketRepository, never()).saveAndFlush(any());
  }

  @Test
  void transferTicket_ThrowsWhenSelfTransfer() {
    Ticket ticket = buildTicket(TicketStatusEnum.PURCHASED);
    when(ticketRepository.findByIdWithLock(ticket.getId())).thenReturn(Optional.of(ticket));
    when(userRepository.findByEmailIgnoreCase("sender@example.com")).thenReturn(Optional.of(testUser));

    assertThrows(TicketTransferException.class,
        () -> ticketService.transferTicket(userId, ticket.getId(), "sender@example.com"));
    verify(ticketRepository, never()).saveAndFlush(any());
  }
}
