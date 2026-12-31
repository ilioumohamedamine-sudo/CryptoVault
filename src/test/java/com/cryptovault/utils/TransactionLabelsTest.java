package com.cryptovault.utils;

import com.cryptovault.model.Transaction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for transaction display labels — no database required. */
class TransactionLabelsTest {

    private static Transaction tx(String type, String metadataJson) {
        Transaction t = new Transaction();
        t.setType(type);
        t.setMetadataJson(metadataJson);
        return t;
    }

    @Test
    void startingFundsDepositGetsVirtualLabel() {
        Transaction dep = tx("DEPOSIT", "{\"kind\":\"starting_funds\"}");
        assertTrue(TransactionLabels.isStartingFunds(dep));
        assertEquals("Virtual starting funds", TransactionLabels.typeLabel(dep));
    }

    @Test
    void plainDepositKeepsRawLabel() {
        assertFalse(TransactionLabels.isStartingFunds(tx("DEPOSIT", null)));
        assertEquals("DEPOSIT", TransactionLabels.typeLabel(tx("DEPOSIT", null)));
        // Metadata that does not mark starting funds must not relabel.
        assertFalse(TransactionLabels.isStartingFunds(tx("DEPOSIT", "{\"kind\":\"other\"}")));
        assertEquals("DEPOSIT", TransactionLabels.typeLabel(tx("DEPOSIT", "{\"kind\":\"other\"}")));
    }

    @Test
    void tradeTypesAreUnderscoreSpaced() {
        assertEquals("BUY", TransactionLabels.typeLabel(tx("BUY", null)));
        assertEquals("SWAP BUY", TransactionLabels.typeLabel(tx("SWAP_BUY", null)));
        assertEquals("SWAP SELL", TransactionLabels.typeLabel(tx("SWAP_SELL", null)));
    }

    @Test
    void nullSafety() {
        assertFalse(TransactionLabels.isStartingFunds(null));
        assertEquals("", TransactionLabels.typeLabel(null));
        assertEquals("", TransactionLabels.typeLabel(tx(null, null)));
    }
}
