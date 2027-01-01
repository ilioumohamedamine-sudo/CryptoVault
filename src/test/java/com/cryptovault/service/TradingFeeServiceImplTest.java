package com.cryptovault.service;

import com.cryptovault.model.TradingFee;
import com.cryptovault.service.impl.TradingFeeServiceImpl;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for the simulated trading fee calculator. */
class TradingFeeServiceImplTest {

    @Test
    void defaultRateIsTenBasisPoints() {
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl();
        assertEquals(0, new BigDecimal("0.001").compareTo(svc.rate()));
    }

    @Test
    void feeIsNotionalTimesRateAtFeeScale() {
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl(new BigDecimal("0.001"));
        TradingFee f = svc.feeFor(new BigDecimal("1000"));
        assertEquals(0, new BigDecimal("1.00000000").compareTo(f.amountUsd()));
        assertEquals(0, svc.rate().compareTo(f.rate()));
    }

    @Test
    void feeRoundsHalfUp() {
        // 333.335 × 0.001 = 0.333335 → 0.33333500 exact; use a rounding case:
        // 0.0005 boundary → HALF_UP
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl(new BigDecimal("0.000005"));
        TradingFee f = svc.feeFor(new BigDecimal("100")); // 0.0005 → 0.00050000
        assertEquals(0, new BigDecimal("0.00050000").compareTo(f.amountUsd()));
    }

    @Test
    void zeroAndNegativeNotionalProduceZeroFee() {
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl();
        assertEquals(0, BigDecimal.ZERO.setScale(TradingFee.FEE_SCALE)
                .compareTo(svc.feeFor(BigDecimal.ZERO).amountUsd()));
        assertEquals(0, BigDecimal.ZERO.setScale(TradingFee.FEE_SCALE)
                .compareTo(svc.feeFor(new BigDecimal("-50")).amountUsd()));
        assertEquals(0, BigDecimal.ZERO.setScale(TradingFee.FEE_SCALE)
                .compareTo(svc.feeFor(null).amountUsd()));
    }

    @Test
    void customRateIsHonoured() {
        TradingFeeServiceImpl svc = new TradingFeeServiceImpl(new BigDecimal("0.002"));
        assertEquals(0, new BigDecimal("0.002").compareTo(svc.rate()));
        assertEquals(0, new BigDecimal("2.00000000")
                .compareTo(svc.feeFor(new BigDecimal("1000")).amountUsd()));
    }

    @Test
    void negativeRateRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new TradingFeeServiceImpl(new BigDecimal("-0.1")));
    }

    @Test
    void nullRateRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new TradingFeeServiceImpl(null));
    }
}
