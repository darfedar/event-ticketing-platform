package com.devtiro.tickets.services.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.devtiro.tickets.domain.entities.*;
import com.devtiro.tickets.exceptions.*;
import com.devtiro.tickets.repositories.*;
import com.devtiro.tickets.services.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:h2:mem:concurrency_test;MODE=PostgreSQL;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
    "spring.jpa.show-sql=false"
})
class TicketConcurrencyIntegrationTest {

  @MockitoBean private JwtDecoder jwtDecoder;
  @Autowired private TicketService ticketService;
  @Autowired private TicketValidationService validationService;
  @Autowired private UserRepository userRepository;
  @Autowired private EventRepository eventRepository;
  @Autowired private TicketRepository ticketRepository;
  @Autowired private QrCodeRepository qrCodeRepository;
  @Autowired private TicketValidationRepository validationRepository;

  @AfterEach
  void cleanUp() {
    validationRepository.deleteAll();
    qrCodeRepository.deleteAll();
    ticketRepository.deleteAll();
    eventRepository.deleteAll();
    userRepository.deleteAll();
  }

  private User createUser(String email) {
    return userRepository.saveAndFlush(new User(UUID.randomUUID(), email, email, List.of(), List.of(), List.of(), null, null));
  }

  private Ticket seedTicket(User sender) {
    Event event = Event.builder()
        .name("Test Concert").venue("Arena").status(EventStatusEnum.PUBLISHED)
        .salesStart(LocalDateTime.now().minusDays(1)).salesEnd(LocalDateTime.now().plusDays(5))
        .start(LocalDateTime.now().plusDays(10)).end(LocalDateTime.now().plusDays(11))
        .organizer(sender).build();
    TicketType type = TicketType.builder().name("VIP").price(99.0).totalAvailable(50).event(event).build();
    event.setTicketTypes(List.of(type));
    Event saved = eventRepository.saveAndFlush(event);
    return ticketService.purchaseTicket(sender.getId(), saved.getId(), saved.getTicketTypes().get(0).getId(), 1).get(0);
  }

  private boolean[] race(Callable<Boolean> taskA, Callable<Boolean> taskB) throws Exception {
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    Future<Boolean> f1 = pool.submit(() -> { ready.countDown(); start.await(5, TimeUnit.SECONDS); return taskA.call(); });
    Future<Boolean> f2 = pool.submit(() -> { ready.countDown(); start.await(5, TimeUnit.SECONDS); return taskB.call(); });
    assertTrue(ready.await(5, TimeUnit.SECONDS));
    start.countDown();
    boolean[] results = { f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS) };
    pool.shutdown();
    return results;
  }

  @Test
  void concurrentDoubleTransfer_OnlyOneTransferSucceeds() throws Exception {
    User sender = createUser("sender@example.com");
    User b = createUser("userb@example.com");
    User c = createUser("userc@example.com");
    Ticket ticket = seedTicket(sender);

    boolean[] won = race(
        () -> { try { ticketService.transferTicket(sender.getId(), ticket.getId(), b.getEmail()); return true; } catch (TicketNotFoundException e) { return false; } },
        () -> { try { ticketService.transferTicket(sender.getId(), ticket.getId(), c.getEmail()); return true; } catch (TicketNotFoundException e) { return false; } }
    );

    assertTrue(won[0] ^ won[1], "Exactly one concurrent transfer should succeed");
    assertEquals(won[0] ? b.getId() : c.getId(), ticketRepository.findById(ticket.getId()).orElseThrow().getPurchaser().getId());
    assertEquals(1, qrCodeRepository.findByTicketIdAndStatus(ticket.getId(), QrCodeStatusEnum.EXPIRED).size());
    assertEquals(1, qrCodeRepository.findByTicketIdAndStatus(ticket.getId(), QrCodeStatusEnum.ACTIVE).size());
  }

  @Test
  void concurrentTransferAndCheckIn_EnforcesMutualExclusion() throws Exception {
    User sender = createUser("sender@example.com");
    User recipient = createUser("userb@example.com");
    Ticket ticket = seedTicket(sender);
    QrCode initialQr = qrCodeRepository.findByTicketIdAndStatus(ticket.getId(), QrCodeStatusEnum.ACTIVE).get(0);

    boolean[] won = race(
        () -> { try { ticketService.transferTicket(sender.getId(), ticket.getId(), recipient.getEmail()); return true; } catch (TicketTransferException e) { return false; } },
        () -> { try { return TicketValidationStatusEnum.VALID.equals(validationService.validateTicketByQrCode(initialQr.getId()).getStatus()); } catch (QrCodeNotFoundException e) { return false; } }
    );

    assertTrue(won[0] ^ won[1], "Transfer and check-in must be mutually exclusive");
    UUID expectedOwner = won[0] ? recipient.getId() : sender.getId();
    assertEquals(expectedOwner, ticketRepository.findById(ticket.getId()).orElseThrow().getPurchaser().getId());
    assertEquals(won[0] ? 1 : 0, qrCodeRepository.findByTicketIdAndStatus(ticket.getId(), QrCodeStatusEnum.EXPIRED).size());
  }
}
