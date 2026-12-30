package com.cryptovault.model;

import java.math.BigDecimal;

/** Result of a completed internal wallet transfer. */
public record TransferResult(
        long fromWalletId,
        long toWalletId,
        long cryptoId,
        String symbol,
        BigDecimal quantity,
        String transferUuid) {
}
