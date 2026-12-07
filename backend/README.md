# Peer-to-Peer Ticket Transfer & QR Rotation API

This document describes the **Peer-to-Peer Ticket Transfer & QR Rotation** implementation in the `event-ticketing-platform` Spring Boot backend.

---

## Overview

Authenticated ticket holders can transfer a purchased ticket to another registered user by email via `POST /api/v1/tickets/{ticketId}/transfer`.

To prevent screenshot reuse and concurrent mutation races:
- Transfers and check-in validations acquire a **pessimistic write lock** (`SELECT ... FOR UPDATE`) on the `Ticket` row before validating state.
- All existing `ACTIVE` QR codes on the ticket are marked **`EXPIRED`**, ownership (`purchaser`) is reassigned to the recipient, and a **new `ACTIVE` QR code** is generated.
- Existing QR retrieval (`GET /api/v1/tickets/{ticketId}/qr-codes`) is filtered by `QrCodeStatusEnum.ACTIVE` so tickets with historical `EXPIRED` QR codes never fail single-result lookups.

---

## API Contract

### Transfer Ticket

```http
POST /api/v1/tickets/{ticketId}/transfer
Authorization: Bearer <Sender JWT>
Content-Type: application/json

{
  "recipientEmail": "userb@example.com"
}
```

#### Success Response (`200 OK`)

```json
{
  "ticketId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "status": "PURCHASED",
  "eventName": "Summer Music Festival",
  "ticketTypeName": "General Admission",
  "newOwnerEmail": "userb@example.com",
  "transferredAt": "2026-12-07T22:10:00"
}
```

#### Error Responses (`400 Bad Request` / `401 Unauthorized`)

| Condition | Exception | HTTP Status |
|---|---|---|
| Ticket not found or not owned by caller | `TicketNotFoundException` | `400 Bad Request` |
| Recipient email not provisioned in `users` | `UserNotFoundException` | `400 Bad Request` |
| Ticket is `CANCELLED` | `TicketTransferException` | `400 Bad Request` |
| Event is not `PUBLISHED` or has already ended | `TicketTransferException` | `400 Bad Request` |
| Ticket already checked in (`VALID` validation) | `TicketTransferException` | `400 Bad Request` |
| Self-transfer (`recipient == caller`) | `TicketTransferException` | `400 Bad Request` |
| Invalid or blank `recipientEmail` | `MethodArgumentNotValidException` | `400 Bad Request` |
| Missing or invalid JWT | Spring Security | `401 Unauthorized` |

---

## Business & Concurrency Rules

1. **Pessimistic Row Locking (Transfers & Check-In):** Both `TicketServiceImpl.transferTicket` and `TicketValidationServiceImpl` (`validateTicketByQrCode` / `validateTicketManually`) acquire `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`SELECT ... FOR UPDATE`) on the `Ticket` row inside `@Transactional`. During QR check-in, `QrCodeRepository.findTicketIdByIdAndStatus` resolves the ticket ID first without caching a stale `QrCode`, acquires the ticket lock, and re-verifies the QR code is still `ACTIVE` so concurrent transfer and scan attempts are strictly serialized.
2. **Ownership Privacy:** Non-owners receive `TicketNotFoundException` rather than an ownership mismatch error so callers cannot probe arbitrary ticket UUIDs.
3. **Anti-Fraud QR Rotation:** All `ACTIVE` rows in `qr_codes` for `ticketId` transition to `EXPIRED` before generating a fresh `ACTIVE` QR code. Scanning the sender's old QR UUID against `POST /api/v1/ticket-validations` fails because validation queries `findByIdAndStatus(id, ACTIVE)`.
4. **Multi-QR Retrieval Fix:** `QrCodeServiceImpl.getQrCodeImageForUserAndTicket` calls `QrCodeRepository.findByTicketIdAndTicketPurchaserIdAndStatus(..., QrCodeStatusEnum.ACTIVE)` to prevent `IncorrectResultSizeDataAccessException` when a ticket has both `EXPIRED` and `ACTIVE` QR rows.

---

## Summary of Changes

### New Files
- `TransferTicketRequestDto.java` — Request body validation (`@NotBlank`, `@Email`).
- `TransferTicketResponseDto.java` — Transfer confirmation payload.
- `TicketTransferException.java` — Domain exception for transfer rule violations.
- `TicketConcurrencyIntegrationTest.java` — Multithreaded `@SpringBootTest` integration suite validating pessimistic locking under concurrent double-transfer and simultaneous transfer vs. check-in contention.

### Modified Files
- `UserRepository.java` — Added `findByEmailIgnoreCase(String email)`.
- `TicketRepository.java` — Added `findByIdWithLock(UUID id)` with `PESSIMISTIC_WRITE`.
- `QrCodeRepository.java` — Added `findByTicketIdAndTicketPurchaserIdAndStatus`, `findTicketIdByIdAndStatus`, and `findByTicketIdAndStatus`.
- `QrCodeServiceImpl.java` — Filtered active QR lookup by `QrCodeStatusEnum.ACTIVE`.
- `TicketValidationServiceImpl.java` — Acquired `findByIdWithLock` on `Ticket` during QR-scan and manual check-ins, re-verified `ACTIVE` QR state after lock acquisition, and marked cancelled tickets `INVALID`.
- `TicketMapper.java` — Added `toTransferTicketResponseDto(Ticket)`.
- `TicketService.java` / `TicketServiceImpl.java` — Implemented `transferTicket` and extracted shared `hasValidValidation(Ticket)` helper.
- `TicketController.java` — Added `POST /api/v1/tickets/{ticketId}/transfer`.
- `GlobalExceptionHandler.java` — Mapped `TicketTransferException` to `400 Bad Request`.
- `TicketServiceImplTest.java` — Added 5 unit tests covering transfer success + QR rotation, non-owner rejection, already-validated rejection, cancelled-ticket rejection, and self-transfer rejection.

---

## Verification

### Automated Unit & Concurrency Integration Tests

```bash
cd backend
./mvnw clean test -Dtest="TicketServiceImplTest,TicketConcurrencyIntegrationTest"
```

---

## Remaining Limitations

1. **Recipient Must Be Pre-Provisioned:** Transfers to emails that exist only in Keycloak (and have not yet triggered `UserProvisioningFilter` via an authenticated request) are rejected until the user logs in once.
2. **No Transfer Audit Table or Async Notification:** Ownership changes are persisted directly on `tickets.purchaser_id` without a dedicated `ticket_transfers` history table or email notification to the recipient.
3. **In-Memory H2 for Automated Concurrency Integration Tests:** `TicketConcurrencyIntegrationTest` validates pessimistic locking (`SELECT ... FOR UPDATE`) against H2 in PostgreSQL compatibility mode; testing high-throughput PostgreSQL lock contention in Testcontainers is a natural next step.
