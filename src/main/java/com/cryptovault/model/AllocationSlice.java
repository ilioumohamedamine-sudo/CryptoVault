package com.cryptovault.model;

import java.math.BigDecimal;

/** One slice of a portfolio allocation (crypto, wallet, or category). */
public class AllocationSlice {

    private String label;
    private String subtitle;      // e.g. symbol or wallet name
    private BigDecimal valueUsd;
    private BigDecimal quantity;
    private BigDecimal pct;       // percent of priced total (0-100 scale)
    private String colorHint;     // optional palette hint for charts

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getSubtitle() { return subtitle; }
    public void setSubtitle(String subtitle) { this.subtitle = subtitle; }

    public BigDecimal getValueUsd() { return valueUsd; }
    public void setValueUsd(BigDecimal valueUsd) { this.valueUsd = valueUsd; }

    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }

    public BigDecimal getPct() { return pct; }
    public void setPct(BigDecimal pct) { this.pct = pct; }

    public String getColorHint() { return colorHint; }
    public void setColorHint(String colorHint) { this.colorHint = colorHint; }
}
