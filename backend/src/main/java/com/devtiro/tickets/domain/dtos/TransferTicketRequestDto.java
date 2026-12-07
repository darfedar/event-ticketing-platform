package com.devtiro.tickets.domain.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class TransferTicketRequestDto {

  @NotBlank(message = "Recipient email is required")
  @Email(message = "Recipient email must be valid")
  private String recipientEmail;
}
