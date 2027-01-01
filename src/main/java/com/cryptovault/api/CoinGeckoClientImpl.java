package com.cryptovault.api;

import com.cryptovault.config.AppConfig;
import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.GlobalStats;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CoinGecko REST client (public endpoints, no API key required for
 * low-volume academic use). Uses java.net.http with explicit timeouts.
 */
public class CoinGeckoClientImpl implements CoinGeckoClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(12);

    private final HttpClient http;
    private final String baseUrl;

    public CoinGeckoClientImpl() {
        this(AppConfig.coingeckoBaseUrl());
    }

    public CoinGeckoClientImpl(String baseUrl) {
        this.baseUrl = baseUrl;
        this.http = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public Map<String, CoinPrice> fetchPrices(List<Cryptocurrency> coins) {
        List<Cryptocurrency> priced = coins.stream()
                .filter(c -> c.getGeckoId() != null && !c.getGeckoId().isBlank())
                .toList();
        if (priced.isEmpty()) return Map.of();

        String ids = priced.stream().map(Cryptocurrency::getGeckoId)
                .reduce((a, b) -> a + "," + b).orElse("");
        String url = baseUrl + "/simple/price?ids=" + ids
                + "&vs_currencies=usd&include_24hr_change=true&include_market_cap=true";

        JsonObject root = getJson(url);
        Map<String, Cryptocurrency> byGecko = new HashMap<>();
        for (Cryptocurrency c : priced) byGecko.put(c.getGeckoId(), c);

        Map<String, CoinPrice> result = new HashMap<>();
        Instant now = Instant.now();
        for (Map.Entry<String, JsonElement> e : root.entrySet()) {
            Cryptocurrency c = byGecko.get(e.getKey());
            if (c == null) continue;
            JsonObject o = e.getValue().getAsJsonObject();
            CoinPrice price = new CoinPrice(
                    c.getSymbol(),
                    c.getGeckoId(),
                    decimal(o, "usd"),
                    decimal(o, "usd_24h_change"),
                    decimal(o, "usd_market_cap"),
                    now);
            result.put(c.getSymbol().toUpperCase(), price);
        }
        return result;
    }

    @Override
    public List<double[]> fetchMarketChart(String geckoId, int days) {
        String url = baseUrl + "/coins/" + geckoId
                + "/market_chart?vs_currency=usd&days=" + days;
        JsonObject root = getJson(url);
        JsonArray prices = root.getAsJsonArray("prices");
        if (prices == null) throw new MarketDataException("market_chart missing 'prices'");

        List<double[]> points = new java.util.ArrayList<>();
        for (JsonElement el : prices) {
            JsonArray pair = el.getAsJsonArray();
            if (pair.size() >= 2) {
                points.add(new double[]{pair.get(0).getAsDouble(), pair.get(1).getAsDouble()});
            }
        }
        return points;
    }

    @Override
    public List<CoinMarketData> fetchMarkets(List<Cryptocurrency> coins) {
        List<Cryptocurrency> priced = coins.stream()
                .filter(c -> c.getGeckoId() != null && !c.getGeckoId().isBlank())
                .toList();
        if (priced.isEmpty()) return List.of();

        String ids = priced.stream().map(Cryptocurrency::getGeckoId)
                .reduce((a, b) -> a + "," + b).orElse("");
        String url = baseUrl + "/coins/markets?vs_currency=usd&ids=" + ids
                + "&price_change_percentage=1h,24h,7d&per_page=250";

        JsonArray arr = getJson(url).getAsJsonArray();
        if (arr == null) throw new MarketDataException("coins/markets returned no array");

        Map<String, Cryptocurrency> byGecko = new HashMap<>();
        for (Cryptocurrency c : priced) byGecko.put(c.getGeckoId(), c);

        List<CoinMarketData> out = new java.util.ArrayList<>();
        for (JsonElement el : arr) {
            JsonObject o = el.getAsJsonObject();
            String geckoId = o.has("id") ? o.get("id").getAsString() : null;
            Cryptocurrency cat = geckoId != null ? byGecko.get(geckoId) : null;

            CoinMarketData m = new CoinMarketData();
            m.setGeckoId(geckoId);
            m.setSymbol(o.has("symbol") ? o.get("symbol").getAsString().toUpperCase()
                    : (cat != null ? cat.getSymbol() : null));
            m.setName(o.has("name") ? o.get("name").getAsString()
                    : (cat != null ? cat.getName() : null));
            m.setImageUrl(o.has("image") && !o.get("image").isJsonNull()
                    ? o.get("image").getAsString() : null);
            m.setPriceUsd(decimal(o, "current_price"));
            m.setChange1hPct(decimal(o, "price_change_percentage_1h_in_currency"));
            m.setChange24hPct(decimal(o, "price_change_percentage_24h"));
            m.setChange7dPct(decimal(o, "price_change_percentage_7d_in_currency"));
            m.setVolume24hUsd(decimal(o, "total_volume"));
            m.setMarketCapUsd(decimal(o, "market_cap"));
            m.setCirculatingSupply(decimal(o, "circulating_supply"));
            JsonElement rank = o.get("market_cap_rank");
            m.setMarketCapRank(rank != null && !rank.isJsonNull() ? rank.getAsInt() : null);
            out.add(m);
        }
        return out;
    }

    @Override
    public GlobalStats fetchGlobal() {
        JsonObject root = getJson(baseUrl + "/global");
        JsonObject data = root.has("data") ? root.getAsJsonObject("data") : root;

        GlobalStats g = new GlobalStats();
        g.setTotalMarketCapUsd(nestedDecimal(data, "total_market_cap", "usd"));
        g.setTotalVolume24hUsd(nestedDecimal(data, "total_volume", "usd"));
        g.setBtcDominancePct(nestedDecimal(data, "market_cap_percentage", "btc"));
        g.setMarketChange24hPct(nestedDecimal(data, "market_cap_change_percentage_24h_usd", "usd"));
        return g;
    }

    @Override
    public CoinDetail fetchCoinDetail(String geckoId) {
        String url = baseUrl + "/coins/" + geckoId
                + "?localization=false&tickers=false&community_data=false"
                + "&developer_data=false&sparkline=false";
        JsonObject root = getJson(url);

        CoinDetail d = new CoinDetail();
        d.setGeckoId(root.has("id") ? root.get("id").getAsString() : geckoId);
        d.setSymbol(root.has("symbol") ? root.get("symbol").getAsString().toUpperCase() : null);
        d.setName(root.has("name") ? root.get("name").getAsString() : null);
        d.setImageUrl(root.has("image") && root.get("image").isJsonObject()
                && root.getAsJsonObject("image").has("large")
                ? root.getAsJsonObject("image").get("large").getAsString() : null);

        JsonObject links = root.has("links") ? root.getAsJsonObject("links") : null;
        if (links != null && links.has("homepage") && links.get("homepage").isJsonArray()) {
            JsonArray home = links.getAsJsonArray("homepage");
            for (JsonElement h : home) {
                if (h.isJsonPrimitive() && !h.getAsString().isBlank()) {
                    d.setWebsiteUrl(h.getAsString());
                    break;
                }
            }
        }

        d.setDescription(stripHtml(root.has("description")
                ? root.getAsJsonObject("description").get("en").getAsString() : ""));

        JsonObject md = root.has("market_data") ? root.getAsJsonObject("market_data") : null;
        if (md != null) {
            JsonObject cur = md.has("current_price") ? md.getAsJsonObject("current_price") : null;
            if (cur != null) d.setPriceUsd(decimal(cur, "usd"));
            // price_change_percentage_* are plain numbers, not objects
            if (md.has("price_change_percentage_1h_in_currency")
                    && md.get("price_change_percentage_1h_in_currency").isJsonPrimitive()) {
                d.setChange1hPct(new BigDecimal(md.get("price_change_percentage_1h_in_currency").getAsString()));
            }
            if (md.has("price_change_percentage_24h")
                    && md.get("price_change_percentage_24h").isJsonPrimitive()) {
                d.setChange24hPct(new BigDecimal(md.get("price_change_percentage_24h").getAsString()));
            }
            if (md.has("price_change_percentage_7d_in_currency")
                    && md.get("price_change_percentage_7d_in_currency").isJsonPrimitive()) {
                d.setChange7dPct(new BigDecimal(md.get("price_change_percentage_7d_in_currency").getAsString()));
            }
            JsonObject mc = md.has("market_cap") ? md.getAsJsonObject("market_cap") : null;
            if (mc != null) d.setMarketCapUsd(decimal(mc, "usd"));
            JsonObject vol = md.has("total_volume") ? md.getAsJsonObject("total_volume") : null;
            if (vol != null) d.setVolume24hUsd(decimal(vol, "usd"));
            d.setCirculatingSupply(decimal(md, "circulating_supply"));
            d.setTotalSupply(decimal(md, "total_supply"));
            JsonObject ath = md.has("ath") ? md.getAsJsonObject("ath") : null;
            if (ath != null) d.setAthUsd(decimal(ath, "usd"));
            if (md.has("ath_change_percentage")
                    && md.get("ath_change_percentage").isJsonPrimitive()) {
                d.setAthChangePct(new BigDecimal(md.get("ath_change_percentage").getAsString()));
            }
        }
        d.setGenesisDate(root.has("genesis_date") && !root.get("genesis_date").isJsonNull()
                ? root.get("genesis_date").getAsString() : null);
        return d;
    }

    /** CoinGecko descriptions contain HTML — strip tags, keep text. */
    private static String stripHtml(String html) {
        if (html == null) return "";
        return html.replaceAll("<[^>]+>", " ")
                .replaceAll("&amp;", "&").replaceAll("&lt;", "<")
                .replaceAll("&gt;", ">").replaceAll("&#39;", "'")
                .replaceAll("&quot;", "\"")
                .replaceAll("\\s+", " ").trim();
    }

    private static BigDecimal nestedDecimal(JsonObject o, String objKey, String fieldKey) {
        if (o == null || !o.has(objKey) || o.get(objKey).isJsonNull()) return null;
        JsonElement el = o.get(objKey);
        if (el.isJsonObject()) {
            JsonObject inner = el.getAsJsonObject();
            if (fieldKey != null && inner.has(fieldKey) && !inner.get(fieldKey).isJsonNull()) {
                return new BigDecimal(inner.get(fieldKey).getAsString());
            }
            if (inner.size() == 1) {
                JsonElement only = inner.entrySet().iterator().next().getValue();
                if (only.isJsonPrimitive()) return new BigDecimal(only.getAsString());
            }
        }
        if (el.isJsonPrimitive()) return new BigDecimal(el.getAsString());
        return null;
    }

    private JsonObject getJson(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .header("User-Agent", "CryptoVault-Academic/1.0")
                .GET()
                .build();
        try {
            HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 429) {
                throw new MarketDataException("CoinGecko rate limit exceeded (429)");
            }
            if (resp.statusCode() != 200) {
                throw new MarketDataException("CoinGecko HTTP " + resp.statusCode());
            }
            return JsonParser.parseString(resp.body()).getAsJsonObject();
        } catch (MarketDataException e) {
            throw e;
        } catch (Exception e) {
            throw new MarketDataException("CoinGecko request failed: " + e.getMessage(), e);
        }
    }

    private static BigDecimal decimal(JsonObject o, String key) {
        JsonElement el = o.get(key);
        if (el == null || el.isJsonNull()) return null;
        return new BigDecimal(el.getAsString());
    }
}
