package com.cryptovault.model;

import java.util.List;

/** Result of pre-trade validation: ok flag plus human-readable problems. */
public record TradeValidationResult(boolean valid, List<String> errors) {

    public static TradeValidationResult ok() {
        return new TradeValidationResult(true, List.of());
    }

    public static TradeValidationResult of(String... errors) {
        return new TradeValidationResult(false, List.of(errors));
    }
}
