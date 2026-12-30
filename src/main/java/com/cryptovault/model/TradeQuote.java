package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * A priced, time-limited trade offer. Created by TradingService.createQuote,
 * consumed exactly once by executeQuote. All amounts are BigDecimal USD
 * (scale 8) unless noted; quantities are crypto units (scale 18).
 */
public class TradeQuote {

    private String quoteId;
    private TradeOrder order;

    // Resolved legs (never null after quoting)
    private String fromSymbol;          // "USD" for BUY
    private String toSymbol;            // "USD" for SELL
    private Cryptocurrency fromCoin;
    private Cryptocurrency toCoin;

    // Inputs echoed for the confirmation dialog
    private BigDecimal amount;          // as entered (USD or crypto qty)
    private TradeOrder.AmountMode amountMode;

    // Computed
    private BigDecimal fromPriceUsd;    // execution price of source leg
    private BigDecimal toPriceUsd;      // execution price of dest leg
    private BigDecimal sourceQuantity;  // crypto qty leaving the wallet (0 for USD-mode BUY)
    private BigDecimal destQuantity;    // crypto qty received (0 for SELL)
    private BigDecimal grossUsd;        // notional value before fee
    private BigDecimal feeUsd;
    private BigDecimal netUsd;          // USD credited/debited net of fee
    private BigDecimal usdDebit;        // total USD leaving wallet (BUY)
    private BigDecimal usdCredit;       // total USD entering wallet (SELL)
    private BigDecimal realizedPlUsd;   // SELL only, may be null
    private BigDecimal availableFrom;   // balance of source asset at quote time
    private BigDecimal availableTo;     // balance of dest asset at quote time (SWAP/SELL avg context)

    private Instant createdAt;
    private Instant expiresAt;
    private Map<String, BigDecimal> priceSnapshot; // symbol → price used

    public String getQuoteId() { return quoteId; }
    public void setQuoteId(String quoteId) { this.quoteId = quoteId; }

    public TradeOrder getOrder() { return order; }
    public void setOrder(TradeOrder order) { this.order = order; }

    public String getFromSymbol() { return fromSymbol; }
    public void setFromSymbol(String fromSymbol) { this.fromSymbol = fromSymbol; }

    public String getToSymbol() { return toSymbol; }
    public void setToSymbol(String toSymbol) { this.toSymbol = toSymbol; }

    public Cryptocurrency getFromCoin() { return fromCoin; }
    public void setFromCoin(Cryptocurrency fromCoin) { this.fromCoin = fromCoin; }

    public Cryptocurrency getToCoin() { return toCoin; }
    public void setToCoin(Cryptocurrency toCoin) { this.toCoin = toCoin; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public TradeOrder.AmountMode getAmountMode() { return amountMode; }
    public void setAmountMode(TradeOrder.AmountMode amountMode) { this.amountMode = amountMode; }

    public BigDecimal getFromPriceUsd() { return fromPriceUsd; }
    public void setFromPriceUsd(BigDecimal fromPriceUsd) { this.fromPriceUsd = fromPriceUsd; }

    public BigDecimal getToPriceUsd() { return toPriceUsd; }
    public void setToPriceUsd(BigDecimal toPriceUsd) { this.toPriceUsd = toPriceUsd; }

    public BigDecimal getSourceQuantity() { return sourceQuantity; }
    public void setSourceQuantity(BigDecimal sourceQuantity) { this.sourceQuantity = sourceQuantity; }

    public BigDecimal getDestQuantity() { return destQuantity; }
    public void setDestQuantity(BigDecimal destQuantity) { this.destQuantity = destQuantity; }

    public BigDecimal getGrossUsd() { return grossUsd; }
    public void setGrossUsd(BigDecimal grossUsd) { this.grossUsd = grossUsd; }

    public BigDecimal getFeeUsd() { return feeUsd; }
    public void setFeeUsd(BigDecimal feeUsd) { this.feeUsd = feeUsd; }

    public BigDecimal getNetUsd() { return netUsd; }
    public void setNetUsd(BigDecimal netUsd) { this.netUsd = netUsd; }

    public BigDecimal getUsdDebit() { return usdDebit; }
    public void setUsdDebit(BigDecimal usdDebit) { this.usdDebit = usdDebit; }

    public BigDecimal getUsdCredit() { return usdCredit; }
    public void setUsdCredit(BigDecimal usdCredit) { this.usdCredit = usdCredit; }

    public BigDecimal getRealizedPlUsd() { return realizedPlUsd; }
    public void setRealizedPlUsd(BigDecimal realizedPlUsd) { this.realizedPlUsd = realizedPlUsd; }

    public BigDecimal getAvailableFrom() { return availableFrom; }
    public void setAvailableFrom(BigDecimal availableFrom) { this.availableFrom = availableFrom; }

    public BigDecimal getAvailableTo() { return availableTo; }
    public void setAvailableTo(BigDecimal availableTo) { this.availableTo = availableTo; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }

    public Map<String, BigDecimal> getPriceSnapshot() { return priceSnapshot; }
    public void setPriceSnapshot(Map<String, BigDecimal> priceSnapshot) { this.priceSnapshot = priceSnapshot; }
}
