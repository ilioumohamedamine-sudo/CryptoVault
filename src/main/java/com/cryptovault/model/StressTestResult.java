package com.cryptovault.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Hypothetical portfolio stress test — read-only simulation.
 *
 * @param currentValueUsd total portfolio value before the shock
 * @param cashValueUsd    USD cash (unchanged by every scenario)
 * @param cryptoValueUsd  cryptocurrency holdings value (the shocked part)
 * @param scenarios       one entry per decline scenario (-10%, -30%, -50%)
 */
public record StressTestResult(BigDecimal currentValueUsd, BigDecimal cashValueUsd,
                               BigDecimal cryptoValueUsd, List<StressScenario> scenarios) {
}
