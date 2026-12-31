package com.cryptovault.utils;

import com.cryptovault.model.Transaction;

/** Human-facing labels for transaction types. */
public final class TransactionLabels {

    private TransactionLabels() { }

    /** True for the virtual $10,000 DEPOSIT credited at registration. */
    public static boolean isStartingFunds(Transaction t) {
        return t != null && "DEPOSIT".equals(t.getType())
                && t.getMetadataJson() != null
                && t.getMetadataJson().contains("starting_funds");
    }

    /** Display label for a transaction's type column. */
    public static String typeLabel(Transaction t) {
        if (isStartingFunds(t)) return "Virtual starting funds";
        return t != null && t.getType() != null ? t.getType().replace('_', ' ') : "";
    }
}
