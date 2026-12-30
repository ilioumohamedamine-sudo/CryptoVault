package com.cryptovault.model;

import java.math.BigDecimal;

/** A computed simulation fee. Not a real exchange fee. */
public record TradingFee(BigDecimal rate, BigDecimal amountUsd) {

    public static final int FEE_SCALE = 8;
}
