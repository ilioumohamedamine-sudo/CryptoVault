package com.cryptovault.service.impl;

import com.cryptovault.config.AppConfig;
import com.cryptovault.model.TradingFee;
import com.cryptovault.service.TradingFeeService;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class TradingFeeServiceImpl implements TradingFeeService {

    private final BigDecimal rate;

    public TradingFeeServiceImpl() {
        this(AppConfig.tradeFeeRate());
    }

    public TradingFeeServiceImpl(BigDecimal rate) {
        if (rate == null || rate.signum() < 0) {
            throw new IllegalArgumentException("Fee rate must be >= 0");
        }
        this.rate = rate;
    }

    @Override
    public TradingFee feeFor(BigDecimal notionalUsd) {
        if (notionalUsd == null || notionalUsd.signum() <= 0) {
            return new TradingFee(rate, BigDecimal.ZERO.setScale(TradingFee.FEE_SCALE));
        }
        BigDecimal fee = notionalUsd.multiply(rate)
                .setScale(TradingFee.FEE_SCALE, RoundingMode.HALF_UP);
        return new TradingFee(rate, fee);
    }

    @Override
    public BigDecimal rate() {
        return rate;
    }
}
