package com.shafiq.digital_wallet.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransactionResponse(
    Long id,
    String type,
    BigDecimal amount,
    Long senderWalletId,
    String senderName,
    Long receiverWalletId,
    String receiverName,
    String description,
    LocalDateTime createdAt
) {
}
