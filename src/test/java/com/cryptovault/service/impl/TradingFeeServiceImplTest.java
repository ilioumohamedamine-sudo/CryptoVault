package com.cryptovault.service.impl;

import com.cryptovault.model.TradingFee;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class TradingFeeServiceImplTest {

    @Test
    void feeIsRateTimesNotional() {
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl(new BigDecimal("0.001"));
        TradingFee f = svc.feeFor(new BigDecimal("1000"));
        assertEquals(0, new BigDecimal("1.00000000").compareTo(f.amountUsd()));
        assertEquals(0, new BigDecimal("0.001").compareTo(f.rate()));
    }

    @Test
    void feeRoundsHalfUpAtEightDecimals() {
        // 333.33333333 × 0.001 = 0.3333333333 → 0.33333333
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl(new BigDecimal("0.001"));
        TradingFee f = svc.feeFor(new BigDecimal("333.33333333"));
        assertEquals(0, new BigDecimal("0.33333333").compareTo(f.amountUsd()));
    }

    @Test
    void zeroAndNullNotionalYieldZeroFee() {
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl(new BigDecimal("0.01"));
        assertEquals(0, BigDecimal.ZERO.compareTo(svc.feeFor(BigDecimal.ZERO).amountUsd()));
        assertEquals(0, BigDecimal.ZERO.compareTo(svc.feeFor(null).amountUsd()));
        assertEquals(0, BigDecimal.ZERO.compareTo(svc.feeFor(new BigDecimal("-5")).amountUsd()));
    }

    @Test
    void customRateIsHonored() {
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl(new BigDecimal("0.0025"));
        assertEquals(0, new BigDecimal("2.50000000").compareTo(svc.feeFor(new BigDecimal("1000")).amountUsd()));
    }

    @Test
    void negativeRateRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new TradingFeeServiceImpl(new BigDecimal("-0.1")));
    }
}
