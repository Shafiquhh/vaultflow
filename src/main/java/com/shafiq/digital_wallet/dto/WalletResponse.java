package com.shafiq.digital_wallet.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record WalletResponse(
    Long walletId,
    Long userId,
    String userName,
    String userEmail,
    BigDecimal balance,
    LocalDateTime updatedAt
) {
}
