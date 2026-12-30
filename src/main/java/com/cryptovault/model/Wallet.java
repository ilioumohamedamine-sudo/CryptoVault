package com.cryptovault.model;

import java.time.LocalDateTime;

public class Wallet {

    public enum WalletType { SPOT, STAKING, SAVINGS }
    public enum WalletStatus { ACTIVE, ARCHIVED }

    private long id;
    private long userId;
    private String name;
    private WalletType type;
    private boolean isDefault;
    private WalletStatus status;
    private LocalDateTime createdAt;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getUserId() { return userId; }
    public void setUserId(long userId) { this.userId = userId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public WalletType getType() { return type; }
    public void setType(WalletType type) { this.type = type; }

    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean isDefault) { this.isDefault = isDefault; }

    public WalletStatus getStatus() { return status; }
    public void setStatus(WalletStatus status) { this.status = status; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
