package com.devtiro.tickets.domain.dtos;

import com.devtiro.tickets.domain.entities.TicketStatusEnum;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class PurchaseTicketResponseDto {
    private UUID ticketId;
    private TicketStatusEnum status;
    private String ticketTypeName;
    private Double price;
    private String eventName;
    private LocalDateTime purchasedAt;
}