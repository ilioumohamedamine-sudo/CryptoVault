package com.cryptovault.model;

public class Cryptocurrency {

    private long id;
    private String symbol;
    private String name;
    private String geckoId;
    private String logoUrl;
    private boolean active;
    private boolean featured;
    private int sortOrder;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getGeckoId() { return geckoId; }
    public void setGeckoId(String geckoId) { this.geckoId = geckoId; }

    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public boolean isFeatured() { return featured; }
    public void setFeatured(boolean featured) { this.featured = featured; }

    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
}
