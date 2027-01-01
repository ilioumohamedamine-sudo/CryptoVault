package com.cryptovault.service;

import com.cryptovault.model.AllocationSlice;
import com.cryptovault.model.AnalyticsHoldingRow;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.PortfolioSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Pure-math tests for PortfolioAnalyticsCalculator — no DB required. */
class PortfolioAnalyticsCalculatorTest {

    private static final String CASH = PortfolioAnalyticsCalculator.CASH;

    private static AnalyticsHoldingRow row(long walletId, String walletName,
                                           String symbol, String name,
                                           String qty, String invested) {
        AnalyticsHoldingRow r = new AnalyticsHoldingRow();
        r.setWalletId(walletId);
        r.setWalletName(walletName);
        r.setCryptoId(walletId * 100 + symbol.hashCode());
        r.setSymbol(symbol);
        r.setName(name);
        r.setQuantity(new BigDecimal(qty));
        r.setAvgBuyPrice(new BigDecimal(invested).divide(new BigDecimal(qty), 8,
                java.math.RoundingMode.HALF_UP));
        r.setTotalInvested(new BigDecimal(invested));
        return r;
    }

    private static CoinPrice price(String symbol, String usd) {
        return new CoinPrice(symbol, null, new BigDecimal(usd), null, null, Instant.now());
    }

    // ============================ P/L =====================================

    @Test
    void totalPlAddsRealizedAndUnrealized() {
        assertEquals(0, new BigDecimal("1500.00000000")
                .compareTo(PortfolioAnalyticsCalculator.totalPl(
                        new BigDecimal("500"), new BigDecimal("1000"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                PortfolioAnalyticsCalculator.totalPl(null, null)));
    }

    @Test
    void returnPctNullWhenNoInvestedCapital() {
        assertNull(PortfolioAnalyticsCalculator.returnPct(
                new BigDecimal("100"), BigDecimal.ZERO));
        assertNull(PortfolioAnalyticsCalculator.returnPct(
                new BigDecimal("100"), null));
        // 100 PL on 1000 invested → 10%
        assertEquals(0, new BigDecimal("10.00").compareTo(
                PortfolioAnalyticsCalculator.returnPct(
                        new BigDecimal("100"), new BigDecimal("1000"))));
    }

    // ============================ ALLOCATION ===============================

    @Test
    void allocationByCryptoComputesPercentages() {
        List<AnalyticsHoldingRow> rows = List.of(
                row(1, "Main", "BTC", "Bitcoin", "1", "40000"),
                row(1, "Main", CASH, "US Dollar", "1000", "1000"));
        Map<String, CoinPrice> prices = Map.of(
                "BTC", price("BTC", "50000"),
                CASH, price(CASH, "1"));

        List<AllocationSlice> slices = PortfolioAnalyticsCalculator.allocation(
                rows, prices, PortfolioAnalyticsCalculator.Dimension.CRYPTO);

        assertEquals(2, slices.size());
        // BTC value 50000 → 98.04%; USD 1000 → 1.96%
        assertEquals(0, new BigDecimal("98.04").compareTo(slices.get(0).getPct()));
        assertEquals("BTC", slices.get(0).getSubtitle());
        assertEquals(0, new BigDecimal("1.96").compareTo(slices.get(1).getPct()));
        // Percentages sum to 100.
        BigDecimal sum = slices.stream().map(AllocationSlice::getPct)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("100.00").compareTo(sum));
    }

    @Test
    void allocationExcludesUnpricedAssetsFromDenominator() {
        List<AnalyticsHoldingRow> rows = List.of(
                row(1, "Main", "BTC", "Bitcoin", "1", "40000"),
                row(1, "Main", "FAKE", "No Price Coin", "10", "5000"));
        Map<String, CoinPrice> prices = Map.of("BTC", price("BTC", "50000"));

        List<AllocationSlice> slices = PortfolioAnalyticsCalculator.allocation(
                rows, prices, PortfolioAnalyticsCalculator.Dimension.CRYPTO);

        // Only BTC priced → 100%.
        assertEquals(1, slices.size());
        assertEquals(0, new BigDecimal("100.00").compareTo(slices.get(0).getPct()));
        // Unpriced disclosed at cost basis.
        assertEquals(0, new BigDecimal("5000.00000000")
                .compareTo(PortfolioAnalyticsCalculator.unpricedValue(rows, prices)));
    }

    @Test
    void allocationByWalletGroupsAcrossCryptos() {
        List<AnalyticsHoldingRow> rows = List.of(
                row(1, "Main Wallet", "BTC", "Bitcoin", "1", "40000"),
                row(2, "Savings", "ETH", "Ethereum", "2", "6000"));
        Map<String, CoinPrice> prices = Map.of(
                "BTC", price("BTC", "50000"), "ETH", price("ETH", "3000"));

        List<AllocationSlice> slices = PortfolioAnalyticsCalculator.allocation(
                rows, prices, PortfolioAnalyticsCalculator.Dimension.WALLET);

        assertEquals(2, slices.size());
        assertEquals("Main Wallet", slices.get(0).getLabel());
        assertEquals(0, new BigDecimal("50000.00000000")
                .compareTo(slices.get(0).getValueUsd()));
        assertEquals(0, new BigDecimal("6000.00000000")
                .compareTo(slices.get(1).getValueUsd()));
    }

    @Test
    void categoryClassifiesCashStablecoinCrypto() {
        assertEquals("Cash", PortfolioAnalyticsCalculator.categoryOf("USD"));
        assertEquals("Cash", PortfolioAnalyticsCalculator.categoryOf("usd"));
        assertEquals("Stablecoin", PortfolioAnalyticsCalculator.categoryOf("USDT"));
        assertEquals("Stablecoin", PortfolioAnalyticsCalculator.categoryOf("usdc"));
        assertEquals("Crypto", PortfolioAnalyticsCalculator.categoryOf("BTC"));
        assertEquals("Crypto", PortfolioAnalyticsCalculator.categoryOf(null));
        assertTrue(PortfolioAnalyticsCalculator.isCash("USD"));
        assertTrue(PortfolioAnalyticsCalculator.isStablecoin("DAI"));
        assertFalse(PortfolioAnalyticsCalculator.isStablecoin("BTC"));
    }

    // ============================ RISK =====================================

    @Test
    void diversificationScoreEqualWeightsIs100() {
        BigDecimal w = new BigDecimal("0.5");
        BigDecimal score = PortfolioAnalyticsCalculator.diversificationScore(List.of(w, w));
        assertNotNull(score);
        assertEquals(0, new BigDecimal("100.00").compareTo(score));
    }

    @Test
    void diversificationScoreSingleAssetIsNullOrZero() {
        // fewer than 2 weights → null (UI shows N/A)
        assertNull(PortfolioAnalyticsCalculator.diversificationScore(List.of(BigDecimal.ONE)));
        assertNull(PortfolioAnalyticsCalculator.diversificationScore(List.of()));
        assertNull(PortfolioAnalyticsCalculator.diversificationScore(null));
    }

    @Test
    void diversificationScoreConcentratedIsLow() {
        // 90/10 split → HHI = .82 → score = (1-.82)/(1-.5)*100 = 36
        BigDecimal score = PortfolioAnalyticsCalculator.diversificationScore(
                List.of(new BigDecimal("0.9"), new BigDecimal("0.1")));
        assertNotNull(score);
        assertTrue(score.compareTo(new BigDecimal("40")) < 0);
        assertTrue(score.compareTo(BigDecimal.ZERO) >= 0);
    }

    @Test
    void concentrationPctReturnsLargestWeight() {
        assertEquals(0, new BigDecimal("70.00").compareTo(
                PortfolioAnalyticsCalculator.concentrationPct(
                        List.of(new BigDecimal("0.7"), new BigDecimal("0.3")))));
        assertNull(PortfolioAnalyticsCalculator.concentrationPct(List.of()));
    }

    @Test
    void periodReturnPctBasicAndGuards() {
        assertEquals(0, new BigDecimal("10.00").compareTo(
                PortfolioAnalyticsCalculator.periodReturnPct(
                        new BigDecimal("1000"), new BigDecimal("1100"))));
        assertNull(PortfolioAnalyticsCalculator.periodReturnPct(null, new BigDecimal("1")));
        assertNull(PortfolioAnalyticsCalculator.periodReturnPct(BigDecimal.ZERO, new BigDecimal("1")));
    }

    @Test
    void volatilityPctConstantPricesIsZero() {
        List<Double> flat = List.of(100.0, 100.0, 100.0, 100.0, 100.0);
        assertEquals(0, BigDecimal.ZERO.compareTo(
                PortfolioAnalyticsCalculator.volatilityPct(flat, 5)));
    }

    @Test
    void volatilityPctNullOnInsufficientData() {
        assertNull(PortfolioAnalyticsCalculator.volatilityPct(
                List.of(1.0, 2.0), 5));
        assertNull(PortfolioAnalyticsCalculator.volatilityPct(null, 5));
    }

    @Test
    void volatilityPctPositiveForVaryingPrices() {
        List<Double> px = List.of(100.0, 110.0, 105.0, 115.0, 108.0, 120.0);
        BigDecimal v = PortfolioAnalyticsCalculator.volatilityPct(px, 5);
        assertNotNull(v);
        assertTrue(v.signum() > 0);
    }

    // ============================ BENCHMARK ALIGNMENT ======================

    private static PortfolioSnapshot snap(LocalDateTime t, String value) {
        PortfolioSnapshot s = new PortfolioSnapshot();
        s.setUserId(1);
        s.setRecordedAt(t);
        s.setTotalValueUsd(new BigDecimal(value));
        s.setInvestedUsd(new BigDecimal(value));
        s.setAssetCount(2);
        return s;
    }

    private static double[] btcPoint(LocalDateTime t, double price) {
        long ms = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        return new double[]{ms, price};
    }

    @Test
    void alignBenchmarkMatchesSnapshotsToNearestBtc() {
        LocalDateTime t1 = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 1, 2, 0, 0);
        LocalDateTime t3 = LocalDateTime.of(2026, 1, 3, 0, 0);
        List<PortfolioSnapshot> snaps = List.of(
                snap(t1, "10000"), snap(t2, "11000"), snap(t3, "12000"));
        List<double[]> btc = List.of(
                btcPoint(t1, 50000), btcPoint(t2, 55000), btcPoint(t3, 60000));

        var result = PortfolioAnalyticsCalculator.alignBenchmark(snaps, btc);
        assertNotNull(result);
        assertEquals(3, result[0].length);
        assertEquals(3, result[1].length);
        assertEquals(0, new BigDecimal("10000").compareTo(result[0][0].portfolioValueUsd()));
        assertEquals(0, new BigDecimal("12000").compareTo(result[0][2].portfolioValueUsd()));
        assertEquals(0, new BigDecimal("50000").compareTo(result[1][0].portfolioValueUsd()));
        assertEquals(0, new BigDecimal("60000").compareTo(result[1][2].portfolioValueUsd()));
    }

    @Test
    void alignBenchmarkNullOnInsufficientData() {
        LocalDateTime t = LocalDateTime.of(2026, 1, 1, 0, 0);
        assertNull(PortfolioAnalyticsCalculator.alignBenchmark(
                List.of(snap(t, "1")), List.of(btcPoint(t, 1))));
        assertNull(PortfolioAnalyticsCalculator.alignBenchmark(
                List.of(snap(t, "1"), snap(t.plusDays(1), "2")), List.of()));
    }

    @Test
    void alignBenchmarkRejectsDistantPriceMatches() {
        LocalDateTime t1 = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime t2 = t1.plusDays(2);
        // BTC points are >24h away from both snapshots → all rejected → null.
        List<PortfolioSnapshot> snaps = List.of(snap(t1, "100"), snap(t2, "110"));
        List<double[]> btc = List.of(
                btcPoint(t1.minusDays(3), 50000), btcPoint(t2.plusDays(3), 60000));
        assertNull(PortfolioAnalyticsCalculator.alignBenchmark(snaps, btc));
    }

    @Test
    void alignBenchmarkAcceptsMatchesWithinTolerance() {
        LocalDateTime t1 = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime t2 = t1.plusHours(12);
        // BTC points 2h offset from each snapshot — inside 24h tolerance and
        // strictly increasing so monotonic matching holds.
        List<PortfolioSnapshot> snaps = List.of(snap(t1, "100"), snap(t2, "110"));
        List<double[]> btc = List.of(
                btcPoint(t1.plusHours(2), 50000), btcPoint(t2.plusHours(2), 55000));
        var aligned = PortfolioAnalyticsCalculator.alignBenchmark(snaps, btc);
        assertNotNull(aligned);
        assertEquals(2, aligned[0].length);
        assertEquals(0, new BigDecimal("50000").compareTo(aligned[1][0].portfolioValueUsd()));
        assertEquals(0, new BigDecimal("55000").compareTo(aligned[1][1].portfolioValueUsd()));
    }

    @Test
    void alignBenchmarkRejectsNonMonotonicMatches() {
        LocalDateTime t1 = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime t2 = t1.plusHours(1);
        LocalDateTime t3 = t1.plusHours(2);
        // BTC series ordered ASC; snapshot 2 sits closest to BTC point 0 while
        // snapshot 1 is closest to point 2 — non-monotonic → snapshot 2 skipped,
        // leaving only snapshots 1 & 3 aligned? Both use distinct increasing idx.
        List<PortfolioSnapshot> snaps = List.of(
                snap(t1, "100"), snap(t2, "105"), snap(t3, "110"));
        // btc[0] near t3? craft: point A at t1+30m (idx0), point B at t3 (idx1)
        // snapshot t2 is 30m from A and 1h from B → nearest A (idx0) == lastIdx → skipped
        List<double[]> btc = List.of(
                btcPoint(t1.plusMinutes(30), 50000),
                btcPoint(t3, 60000));
        var aligned = PortfolioAnalyticsCalculator.alignBenchmark(snaps, btc);
        // t1→idx0(50000), t2→idx0 skipped (not > lastIdx), t3→idx1(60000)
        assertNotNull(aligned);
        assertEquals(2, aligned[0].length);
        assertEquals(0, new BigDecimal("100").compareTo(aligned[0][0].portfolioValueUsd()));
        assertEquals(0, new BigDecimal("110").compareTo(aligned[0][1].portfolioValueUsd()));
        assertEquals(0, new BigDecimal("50000").compareTo(aligned[1][0].portfolioValueUsd()));
        assertEquals(0, new BigDecimal("60000").compareTo(aligned[1][1].portfolioValueUsd()));
    }

    // ============================ STRESS TEST =============================

    @Test
    void stressTestMixedPortfolio() {
        // $4,000 cash + $6,000 crypto = $10,000 current.
        var r = PortfolioAnalyticsCalculator.stressTest(
                new BigDecimal("4000"), new BigDecimal("6000"));

        assertEquals(0, new BigDecimal("10000").compareTo(r.currentValueUsd()));
        assertEquals(0, new BigDecimal("4000").compareTo(r.cashValueUsd()));
        assertEquals(0, new BigDecimal("6000").compareTo(r.cryptoValueUsd()));
        assertEquals(3, r.scenarios().size());

        // -10%: crypto 6000 → 5400, value 9400, loss 600
        assertEquals(0, new BigDecimal("10").compareTo(r.scenarios().get(0).dropPct()));
        assertEquals(0, new BigDecimal("9400").compareTo(r.scenarios().get(0).scenarioValueUsd()));
        assertEquals(0, new BigDecimal("600").compareTo(r.scenarios().get(0).estimatedLossUsd()));

        // -30%: crypto 6000 → 4200, value 8200, loss 1800
        assertEquals(0, new BigDecimal("8200").compareTo(r.scenarios().get(1).scenarioValueUsd()));
        assertEquals(0, new BigDecimal("1800").compareTo(r.scenarios().get(1).estimatedLossUsd()));

        // -50%: crypto 6000 → 3000, value 7000, loss 3000
        assertEquals(0, new BigDecimal("7000").compareTo(r.scenarios().get(2).scenarioValueUsd()));
        assertEquals(0, new BigDecimal("3000").compareTo(r.scenarios().get(2).estimatedLossUsd()));
    }

    @Test
    void stressTestCashOnlyPortfolioIsUnchanged() {
        var r = PortfolioAnalyticsCalculator.stressTest(
                new BigDecimal("10000"), BigDecimal.ZERO);
        for (var s : r.scenarios()) {
            assertEquals(0, new BigDecimal("10000").compareTo(s.scenarioValueUsd()));
            assertEquals(0, BigDecimal.ZERO.compareTo(s.estimatedLossUsd()));
        }
    }

    @Test
    void stressTestEmptyPortfolio() {
        var r = PortfolioAnalyticsCalculator.stressTest(null, null);
        assertEquals(0, BigDecimal.ZERO.compareTo(r.currentValueUsd()));
        assertEquals(3, r.scenarios().size());
        for (var s : r.scenarios()) {
            assertEquals(0, BigDecimal.ZERO.compareTo(s.scenarioValueUsd()));
            assertEquals(0, BigDecimal.ZERO.compareTo(s.estimatedLossUsd()));
        }
    }

    @Test
    void stressTestCryptoOnlyAndPrecision() {
        // Odd amounts exercise HALF_UP rounding at scale 8.
        var r = PortfolioAnalyticsCalculator.stressTest(
                BigDecimal.ZERO, new BigDecimal("333.33333333"));
        var s10 = r.scenarios().get(0);
        // 333.33333333 × 0.9 = 299.999999997 → 300.00000000 (scale 8 HALF_UP)
        assertEquals(0, new BigDecimal("300.00000000")
                .compareTo(s10.scenarioValueUsd()));
        // loss = 333.33333333 − 300 = 33.33333333
        assertEquals(0, new BigDecimal("33.33333333")
                .compareTo(s10.estimatedLossUsd()));
    }
}
