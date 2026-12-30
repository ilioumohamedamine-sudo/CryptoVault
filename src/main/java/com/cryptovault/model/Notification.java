package com.cryptovault.model;

import java.time.LocalDateTime;

public class Notification {

    public enum Type { TRANSACTION, PRICE_ALERT, PRICE_MOVEMENT, SYSTEM, SECURITY }

    private long id;
    private long userId;
    private Type type;
    private String title;
    private String message;
    private Long referenceId;
    private boolean read;
    private LocalDateTime createdAt;

    /**
     * UI-facing category resolved by the service layer (TRADING, WALLET,
     * SYSTEM, SECURITY). Transient — derived from {@code type} plus the
     * referenced transaction's type; never persisted.
     */
    private String category;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getUserId() { return userId; }
    public void setUserId(long userId) { this.userId = userId; }

    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    public Long getReferenceId() { return referenceId; }
    public void setReferenceId(Long referenceId) { this.referenceId = referenceId; }

    public boolean isRead() { return read; }
    public void setRead(boolean read) { this.read = read; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
}
