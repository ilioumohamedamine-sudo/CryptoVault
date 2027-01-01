package com.cryptovault.search;

import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.navigation.NavigationService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for the pure global-search matching logic (Ctrl+K). */
class GlobalSearchTest {

    @Test
    void blankQueryMatchesNothing() {
        assertTrue(GlobalSearch.matchPages("", Role.USER).isEmpty());
        assertTrue(GlobalSearch.matchPages(null, Role.USER).isEmpty());
        assertTrue(GlobalSearch.matchPages("   ", Role.USER).isEmpty());
    }

    @Test
    void matchPagesFindsPortfolioForUser() {
        List<GlobalSearch.Result> r = GlobalSearch.matchPages("portfolio", Role.USER);
        assertFalse(r.isEmpty());
        assertTrue(r.stream().anyMatch(x -> x.kind() == GlobalSearch.Kind.PAGE
                && x.page() == NavigationService.Page.DASHBOARD));
    }

    @Test
    void matchPagesHidesAdminPagesFromUser() {
        List<GlobalSearch.Result> r = GlobalSearch.matchPages("admin", Role.USER);
        assertTrue(r.stream().noneMatch(x -> x.page() != null
                && x.page().requiredRole == Role.ADMIN));
    }

    @Test
    void matchPagesFindsAdminPagesForAdmin() {
        List<GlobalSearch.Result> r = GlobalSearch.matchPages("audit", Role.ADMIN);
        assertTrue(r.stream().anyMatch(x -> x.page() == NavigationService.Page.ADMIN_AUDIT));
    }

    @Test
    void matchCoinsBySymbolAndName() {
        CoinMarketData btc = new CoinMarketData();
        btc.setSymbol("BTC");
        btc.setName("Bitcoin");
        CoinMarketData eth = new CoinMarketData();
        eth.setSymbol("ETH");
        eth.setName("Ethereum");
        CoinMarketData sol = new CoinMarketData();
        sol.setSymbol("SOL");
        sol.setName("Solana");
        List<CoinMarketData> coins = List.of(btc, eth, sol);

        assertEquals(1, GlobalSearch.matchCoins("btc", coins).size());
        assertEquals("Bitcoin", GlobalSearch.matchCoins("bitcoin", coins).get(0).title());
        assertEquals(1, GlobalSearch.matchCoins("sol", coins).size());
        assertTrue(GlobalSearch.matchCoins("doge", coins).isEmpty());
    }

    @Test
    void matchUsersByEmailAndName() {
        User u = new User();
        u.setUsername("demo");
        u.setEmail("demo@cryptovault.local");
        u.setFullName("Demo User");
        User a = new User();
        a.setUsername("shotadmin");
        a.setEmail("shotadmin@cryptovault.local");
        a.setFullName("Shot Admin");
        List<User> users = List.of(u, a);

        assertEquals(1, GlobalSearch.matchUsers("demo@", users).size());
        assertEquals(1, GlobalSearch.matchUsers("Shot", users).size());
        assertEquals(GlobalSearch.Kind.USER,
                GlobalSearch.matchUsers("demo", users).get(0).kind());
    }

    @Test
    void resultFactoriesPopulateFields() {
        CoinMarketData c = new CoinMarketData();
        c.setSymbol("eth");
        c.setName("Ethereum");
        GlobalSearch.Result coin = GlobalSearch.Result.ofCoin(c);
        assertEquals(GlobalSearch.Kind.COIN, coin.kind());
        assertEquals("eth", coin.symbolOrGeckoId());

        GlobalSearch.Result page = GlobalSearch.Result.ofPage(NavigationService.Page.HOME);
        assertEquals(GlobalSearch.Kind.PAGE, page.kind());
        assertEquals(NavigationService.Page.HOME, page.page());
    }
}
