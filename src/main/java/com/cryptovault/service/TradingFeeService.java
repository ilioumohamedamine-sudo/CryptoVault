package com.cryptovault.service;

import com.cryptovault.model.TradingFee;

import java.math.BigDecimal;

/**
 * Centralized simulated trading-fee policy. Fee = notionalUsd × rate,
 * rounded HALF_UP to 8 decimals. The rate is configurable via
 * AppConfig.tradeFeeRate() (system property cryptovault.trade.fee.rate).
 * These are SIMULATION fees — never real exchange fees.
 */
public interface TradingFeeService {

    TradingFee feeFor(BigDecimal notionalUsd);

    /** The configured rate (e.g. 0.001 = 0.1%). */
    BigDecimal rate();
}
