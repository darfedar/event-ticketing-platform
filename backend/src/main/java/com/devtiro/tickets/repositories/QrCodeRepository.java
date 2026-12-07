package com.devtiro.tickets.repositories;

import com.devtiro.tickets.domain.entities.QrCode;
import com.devtiro.tickets.domain.entities.QrCodeStatusEnum;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface QrCodeRepository extends JpaRepository<QrCode, UUID> {
  Optional<QrCode> findByTicketIdAndTicketPurchaserIdAndStatus(
      UUID ticketId, UUID ticketPurchaseId, QrCodeStatusEnum status);

  Optional<QrCode> findByIdAndStatus(UUID id, QrCodeStatusEnum status);

  @Query("SELECT q.ticket.id FROM QrCode q WHERE q.id = :id AND q.status = :status")
  Optional<UUID> findTicketIdByIdAndStatus(
      @Param("id") UUID id, @Param("status") QrCodeStatusEnum status);

  List<QrCode> findByTicketIdAndStatus(UUID ticketId, QrCodeStatusEnum status);
}
