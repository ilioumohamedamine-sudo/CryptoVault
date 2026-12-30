package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.Instant;

/** Outcome of a successfully executed trade. */
public class TradeResult {

    private String tradeGroupId;   // shared id across both legs of a swap
    private String quoteId;
    private TradeOrder.Type type;
    private long walletId;
    private String fromSymbol;
    private String toSymbol;
    private BigDecimal sourceQuantity;
    private BigDecimal destQuantity;
    private BigDecimal executionPriceUsd;
    private BigDecimal grossUsd;
    private BigDecimal feeUsd;
    private BigDecimal netUsd;
    private BigDecimal realizedPlUsd;
    private Instant executedAt;
    /** Id of the primary transaction leg (BUY/SELL leg; SWAP_SELL for swaps). */
    private Long primaryTransactionId;

    public String getTradeGroupId() { return tradeGroupId; }
    public void setTradeGroupId(String tradeGroupId) { this.tradeGroupId = tradeGroupId; }

    public String getQuoteId() { return quoteId; }
    public void setQuoteId(String quoteId) { this.quoteId = quoteId; }

    public TradeOrder.Type getType() { return type; }
    public void setType(TradeOrder.Type type) { this.type = type; }

    public long getWalletId() { return walletId; }
    public void setWalletId(long walletId) { this.walletId = walletId; }

    public String getFromSymbol() { return fromSymbol; }
    public void setFromSymbol(String fromSymbol) { this.fromSymbol = fromSymbol; }

    public String getToSymbol() { return toSymbol; }
    public void setToSymbol(String toSymbol) { this.toSymbol = toSymbol; }

    public BigDecimal getSourceQuantity() { return sourceQuantity; }
    public void setSourceQuantity(BigDecimal sourceQuantity) { this.sourceQuantity = sourceQuantity; }

    public BigDecimal getDestQuantity() { return destQuantity; }
    public void setDestQuantity(BigDecimal destQuantity) { this.destQuantity = destQuantity; }

    public BigDecimal getExecutionPriceUsd() { return executionPriceUsd; }
    public void setExecutionPriceUsd(BigDecimal executionPriceUsd) { this.executionPriceUsd = executionPriceUsd; }

    public BigDecimal getGrossUsd() { return grossUsd; }
    public void setGrossUsd(BigDecimal grossUsd) { this.grossUsd = grossUsd; }

    public BigDecimal getFeeUsd() { return feeUsd; }
    public void setFeeUsd(BigDecimal feeUsd) { this.feeUsd = feeUsd; }

    public BigDecimal getNetUsd() { return netUsd; }
    public void setNetUsd(BigDecimal netUsd) { this.netUsd = netUsd; }

    public BigDecimal getRealizedPlUsd() { return realizedPlUsd; }
    public void setRealizedPlUsd(BigDecimal realizedPlUsd) { this.realizedPlUsd = realizedPlUsd; }

    public Instant getExecutedAt() { return executedAt; }
    public void setExecutedAt(Instant executedAt) { this.executedAt = executedAt; }

    public Long getPrimaryTransactionId() { return primaryTransactionId; }
    public void setPrimaryTransactionId(Long primaryTransactionId) {
        this.primaryTransactionId = primaryTransactionId;
    }
}
