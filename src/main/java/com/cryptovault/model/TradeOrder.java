package com.cryptovault.model;

import java.math.BigDecimal;

/**
 * A requested trade. For BUY: {@code toSymbol} is the coin bought and cash
 * (USD) is the source. For SELL: {@code fromSymbol} is the coin sold and USD
 * is the destination. For SWAP: both symbols are crypto.
 */
public class TradeOrder {

    public enum Type { BUY, SELL, SWAP }

    /** Whether the amount is denominated in USD or in the source crypto. */
    public enum AmountMode { USD, CRYPTO }

    private Type type;
    private long walletId;
    private String fromSymbol;   // null/"USD" for BUY
    private String toSymbol;     // null/"USD" for SELL
    private BigDecimal amount;
    private AmountMode amountMode = AmountMode.USD;

    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }

    public long getWalletId() { return walletId; }
    public void setWalletId(long walletId) { this.walletId = walletId; }

    public String getFromSymbol() { return fromSymbol; }
    public void setFromSymbol(String fromSymbol) { this.fromSymbol = fromSymbol; }

    public String getToSymbol() { return toSymbol; }
    public void setToSymbol(String toSymbol) { this.toSymbol = toSymbol; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public AmountMode getAmountMode() { return amountMode; }
    public void setAmountMode(AmountMode amountMode) { this.amountMode = amountMode; }
}
