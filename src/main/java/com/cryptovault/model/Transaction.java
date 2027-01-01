package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class Transaction {

    private long id;
    private String transactionUuid;
    private long userId;
    private long walletId;
    private long cryptoId;
    private String type;
    private Long counterCryptoId;
    private BigDecimal quantity;
    private BigDecimal pricePerUnit;
    private BigDecimal totalAmount;
    private BigDecimal feeAmount;
    private String feeCurrency;
    private String status;
    private boolean demo;
    private String description;
    private String metadataJson;
    private LocalDateTime createdAt;

    // Joined display fields
    private String cryptoSymbol;
    private String cryptoName;
    private String walletName;
    private String username;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getTransactionUuid() { return transactionUuid; }
    public void setTransactionUuid(String v) { this.transactionUuid = v; }

    public long getUserId() { return userId; }
    public void setUserId(long userId) { this.userId = userId; }

    public long getWalletId() { return walletId; }
    public void setWalletId(long walletId) { this.walletId = walletId; }

    public long getCryptoId() { return cryptoId; }
    public void setCryptoId(long cryptoId) { this.cryptoId = cryptoId; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public Long getCounterCryptoId() { return counterCryptoId; }
    public void setCounterCryptoId(Long v) { this.counterCryptoId = v; }

    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }

    public BigDecimal getPricePerUnit() { return pricePerUnit; }
    public void setPricePerUnit(BigDecimal pricePerUnit) { this.pricePerUnit = pricePerUnit; }

    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }

    public BigDecimal getFeeAmount() { return feeAmount; }
    public void setFeeAmount(BigDecimal feeAmount) { this.feeAmount = feeAmount; }

    public String getFeeCurrency() { return feeCurrency; }
    public void setFeeCurrency(String feeCurrency) { this.feeCurrency = feeCurrency; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public boolean isDemo() { return demo; }
    public void setDemo(boolean demo) { this.demo = demo; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getMetadataJson() { return metadataJson; }
    public void setMetadataJson(String v) { this.metadataJson = v; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public String getCryptoSymbol() { return cryptoSymbol; }
    public void setCryptoSymbol(String v) { this.cryptoSymbol = v; }

    public String getCryptoName() { return cryptoName; }
    public void setCryptoName(String v) { this.cryptoName = v; }

    public String getWalletName() { return walletName; }
    public void setWalletName(String v) { this.walletName = v; }

    public String getUsername() { return username; }
    public void setUsername(String v) { this.username = v; }
}
