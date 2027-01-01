package com.cryptovault.model;

import java.math.BigDecimal;

/**
 * One stress scenario: crypto holdings drop by {@code dropPct} percent,
 * USD cash is unchanged.
 *
 * @param dropPct          decline applied to crypto, e.g. 10 = -10%
 * @param scenarioValueUsd portfolio value after the shock
 * @param estimatedLossUsd current value − scenario value
 */
public record StressScenario(BigDecimal dropPct, BigDecimal scenarioValueUsd,
                             BigDecimal estimatedLossUsd) {
}
