/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.network;

import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.pillstack.core.PillStackConfig;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.telegram.messenger.BillingController;
import org.telegram.messenger.CacheFetcher;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class ExchangeRates {

    public static final String USD = "USD";
    public static final String EUR = "EUR";
    public static final String RUB = "RUB";
    public static final String GBP = "GBP";
    public static final String KZT = "KZT";
    public static final String TRY = "TRY";
    public static final String UAH = "UAH";
    public static final String PLN = "PLN";
    public static final String AED = "AED";
    public static final String CNY = "CNY";
    public static final String JPY = "JPY";
    public static final String BYN = "BYN";
    public static final String ILS = "ILS";
    public static final String CZK = "CZK";
    public static final String INR = "INR";
    public static final String GRAM = "TON";
    public static final String BTC = "BTC";
    public static final String ETH = "ETH";
    public static final String SOL = "SOL";
    public static final String USDT = "USDT";

    public static final List<String> FIAT_CURRENCIES = Collections.unmodifiableList(Arrays.asList(
            AED, "AFN", "ALL", "AMD", "AOA", "ARS", "AUD", "AWG", "AZN", "BAM", "BBD", "BDT", "BHD", "BIF",
            "BMD", "BND", "BOB", "BRL", "BSD", "BTN", "BWP", BYN, "BZD", "CAD", "CDF", "CHF", "CLP", CNY,
            "COP", "CRC", "CUP", "CVE", CZK, "DJF", "DKK", "DOP", "DZD", "EGP", "ETB", EUR, "FJD", "FKP", GBP,
            "GEL", "GHS", "GIP", "GMD", "GNF", "GTQ", "GYD", "HKD", "HNL", "HTG", "HUF", "IDR", ILS, INR,
            "IQD", "IRR", "ISK", "JMD", "JOD", JPY, "KES", "KGS", "KHR", "KMF", "KRW", "KWD", "KYD", KZT,
            "LAK", "LBP", "LKR", "LRD", "LSL", "LYD", "MAD", "MDL", "MGA", "MKD", "MMK", "MNT", "MOP", "MRU",
            "MUR", "MVR", "MWK", "MXN", "MYR", "MZN", "NAD", "NGN", "NIO", "NOK", "NPR", "NZD", "OMR", "PAB",
            "PEN", "PGK", "PHP", "PKR", PLN, "PYG", "QAR", "RON", "RSD", RUB, "RWF", "SAR", "SBD", "SCR",
            "SDG", "SEK", "SGD", "SHP", "SOS", "SRD", "SSP", "SYP", "SZL", "THB", "TJS", "TMT", "TND", "TOP",
            TRY, "TTD", "TWD", "TZS", UAH, "UGX", USD, "UYU", "UZS", "VES", "VND", "VUV", "WST", "XAF", "XCD",
            "XOF", "XPF", "YER", "ZAR", "ZMW"
    ));

    private static final List<String> CRYPTO_CURRENCIES = Collections.unmodifiableList(Arrays.asList(
            GRAM, BTC, ETH, SOL, USDT
    ));

    private static final Set<String> CURRENCIES = new HashSet<>(FIAT_CURRENCIES);

    static {
        CURRENCIES.addAll(CRYPTO_CURRENCIES);
    }

    private static final int CACHE_TTL = 5 * 60 * 1000;
    private static final long PRIMARY_COOLDOWN_MS = 30 * 60 * 1000L;
    private static final String CACHE_KEY = "exchangeRatesCache";
    private static final String TIMESTAMP_KEY = "exchangeRatesTimestamp";

    private static final String COINBASE_URL = "https://api.coinbase.com/v2/exchange-rates?currency=" + USD;
    private static final String JSDELIVR_URL = "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.min.json";
    private static final String PAGES_DEV_URL = "https://latest.currency-api.pages.dev/v1/currencies/usd.min.json";
    private static final String OPEN_ER_API_URL = "https://open.er-api.com/v6/latest/USD";
    private static final String COINGECKO_CRYPTO_URL = "https://api.coingecko.com/api/v3/simple/price?ids=bitcoin,ethereum,solana,the-open-network,tether&vs_currencies=usd";
    private static final String TONAPI_TON_URL = "https://tonapi.io/v2/rates?tokens=ton&currencies=usd";

    private static final String[][] COINGECKO_IDS = {
            {"bitcoin", BTC},
            {"ethereum", ETH},
            {"solana", SOL},
            {"the-open-network", GRAM},
            {"tether", USDT}
    };

    private static volatile State cacheValue;
    private static volatile long primaryBlockedUntil;
    private static volatile OkHttpClient httpClient;

    private static final ArrayList<Utilities.Callback4<Boolean, State, Long, Boolean>> pendingRemote = new ArrayList<>();
    private static boolean remoteInFlight;

    private enum Provider {
        COINBASE(COINBASE_URL),
        JSDELIVR(JSDELIVR_URL),
        PAGES_DEV(PAGES_DEV_URL),
        OPEN_ER_API(OPEN_ER_API_URL);

        final String url;

        Provider(String url) {
            this.url = url;
        }
    }

    private static OkHttpClient getHttpClient() {
        OkHttpClient client = httpClient;
        if (client == null) {
            client = ExteraHttpClient.INSTANCE.getClient().newBuilder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(5, TimeUnit.SECONDS)
                    .build();
            httpClient = client;
        }
        return client;
    }

    public record State(Map<String, BigDecimal> usdRates, long time) {
        public static final DecimalFormat formatter = new DecimalFormat("#.##");

        static {
            formatter.setDecimalFormatSymbols(DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        }

        public BigDecimal getUsdRate(String currency) {
            if (currency == null) return null;
            Object raw = usdRates.get(normalize(currency));
            if (raw instanceof BigDecimal bd) {
                return bd;
            } else if (raw instanceof Number num) {
                return BigDecimal.valueOf(num.doubleValue());
            }
            return null;
        }

        public BigDecimal getRate(String from, String to) {
            BigDecimal fromUsd = getUsdRate(from);
            BigDecimal toUsd = getUsdRate(to);
            if (fromUsd == null || toUsd == null || toUsd.signum() == 0) {
                return null;
            }
            return fromUsd.divide(toUsd, 12, RoundingMode.HALF_UP);
        }

        public double formatDonate(String currency, double fallbackRate, float usdAmount) {
            BigDecimal rateBD = getRate(ExchangeRates.USD, currency);
            double rate = rateBD != null ? rateBD.doubleValue() : fallbackRate;

            double finalAmount = rate * usdAmount;

            if ("ton".equalsIgnoreCase(currency)) {
                int markupPercent = RemoteUtils.getIntConfigValue(RemoteUtils.DONATES_TON_MARKUP_PERCENT, 10);
                finalAmount += finalAmount * (markupPercent / 100.0);
            }

            return Double.parseDouble(formatter.format(finalAmount));
        }
    }

    private static final CacheFetcher<Integer, State> fetcher = new CacheFetcher<>(CACHE_TTL) {
        @Override
        protected void getLocal(int currentAccount, Integer arguments, Utilities.Callback2<Long, State> onResult) {
            onResult.run(0L, getCached());
        }

        @Override
        protected void setLocal(int currentAccount, Integer arguments, State data, long hash) {
            if (data == null) {
                return;
            }
            cacheValue = data;
            try {
                PillStackConfig.getEditor().putString(CACHE_KEY, ExteraConfig.getGSON().toJson(data)).apply();
            } catch (Exception e) {
                FileLog.e(e);
            }
        }

        @Override
        protected void getRemote(int currentAccount, Integer arguments, long hash, Utilities.Callback4<Boolean, State, Long, Boolean> onResult) {
            synchronized (pendingRemote) {
                pendingRemote.add(onResult);
                if (remoteInFlight) {
                    return;
                }
                remoteInFlight = true;
            }

            boolean preferFallback = SystemClock.elapsedRealtime() < primaryBlockedUntil;
            Provider[] order = preferFallback
                    ? new Provider[]{Provider.JSDELIVR, Provider.PAGES_DEV, Provider.OPEN_ER_API, Provider.COINBASE}
                    : new Provider[]{Provider.COINBASE, Provider.JSDELIVR, Provider.PAGES_DEV, Provider.OPEN_ER_API};
            fetchProvider(order, 0, false);
        }

        @Override
        protected boolean saveLastTimeRequested() {
            return true;
        }

        @Override
        protected long getSavedLastTimeRequested(int hashCode) {
            return PillStackConfig.getPreferences().getLong(TIMESTAMP_KEY, 0);
        }

        @Override
        protected void setSavedLastTimeRequested(int hashCode, long time) {
            PillStackConfig.getEditor().putLong(TIMESTAMP_KEY, time).apply();
        }
    };

    private static void completeRemote(State state) {
        ArrayList<Utilities.Callback4<Boolean, State, Long, Boolean>> callbacks;
        synchronized (pendingRemote) {
            remoteInFlight = false;
            callbacks = new ArrayList<>(pendingRemote);
            pendingRemote.clear();
        }
        for (Utilities.Callback4<Boolean, State, Long, Boolean> callback : callbacks) {
            if (state == null) {
                callback.run(true, null, 0L, false);
            } else {
                callback.run(false, state, 0L, true);
            }
        }
    }

    public static State getCached() {
        if (cacheValue == null) {
            try {
                String json = PillStackConfig.getPreferences().getString(CACHE_KEY, null);
                if (json != null) {
                    cacheValue = ExteraConfig.getGSON().fromJson(json, State.class);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
        return cacheValue;
    }

    public static State peekCached() {
        return cacheValue;
    }

    public static void clearCache() {
        PillStackConfig.getEditor().putLong(TIMESTAMP_KEY, 0).apply();
        fetcher.forceRequest(0, 0);
    }

    public static List<String> getSupportedCurrencies() {
        return new ArrayList<>(CURRENCIES);
    }

    public static boolean isSupportedCurrency(String currency) {
        return CURRENCIES.contains(normalize(currency));
    }

    public static String getLocalCurrency(int account) {
        String currency = normalize(BillingController.getInstance().getTargetCurrency(account, false));
        return CURRENCIES.contains(currency) ? currency : null;
    }

    public static void fetch(Utilities.Callback<State> callback) {
        if (callback == null) {
            return;
        }
        fetcher.fetch(0, 0, callback);
    }

    private static void fetchProvider(Provider[] order, int index, boolean primaryFailed) {
        if (index >= order.length) {
            completeRemote(null);
            return;
        }
        Provider provider = order[index];
        Request request = new Request.Builder()
                .url(provider.url)
                .build();

        getHttpClient().newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                FileLog.e(e);
                fetchProvider(order, index + 1, primaryFailed || provider == Provider.COINBASE);
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                Map<String, BigDecimal> usdRates = null;
                try (Response res = response) {
                    ResponseBody body = res.body();
                    if (res.isSuccessful() && body != null) {
                        usdRates = parseProviderRates(provider, body.charStream());
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
                if (usdRates == null) {
                    fetchProvider(order, index + 1, primaryFailed || provider == Provider.COINBASE);
                    return;
                }
                if (provider == Provider.COINBASE) {
                    primaryBlockedUntil = 0;
                    completeRemote(new State(usdRates, System.currentTimeMillis()));
                    return;
                }
                if (primaryFailed) {
                    primaryBlockedUntil = SystemClock.elapsedRealtime() + PRIMARY_COOLDOWN_MS;
                }
                if (hasMissingCrypto(usdRates)) {
                    supplementCrypto(usdRates);
                } else {
                    completeRemote(new State(usdRates, System.currentTimeMillis()));
                }
            }
        });
    }

    private static boolean hasMissingCrypto(Map<String, BigDecimal> usdRates) {
        for (String code : CRYPTO_CURRENCIES) {
            if (!usdRates.containsKey(code)) {
                return true;
            }
        }
        return false;
    }

    private static void supplementCrypto(Map<String, BigDecimal> usdRates) {
        Request request = new Request.Builder()
                .url(COINGECKO_CRYPTO_URL)
                .build();

        getHttpClient().newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                FileLog.e(e);
                finishCryptoSupplement(usdRates);
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (Response res = response) {
                    ResponseBody body = res.body();
                    if (res.isSuccessful() && body != null) {
                        parseCoinGecko(body.charStream(), usdRates);
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
                finishCryptoSupplement(usdRates);
            }
        });
    }

    private static void finishCryptoSupplement(Map<String, BigDecimal> usdRates) {
        if (usdRates.containsKey(GRAM)) {
            completeRemote(new State(usdRates, System.currentTimeMillis()));
            return;
        }
        Request request = new Request.Builder()
                .url(TONAPI_TON_URL)
                .build();

        getHttpClient().newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                FileLog.e(e);
                completeRemote(new State(usdRates, System.currentTimeMillis()));
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (Response res = response) {
                    ResponseBody body = res.body();
                    if (res.isSuccessful() && body != null) {
                        parseTonApi(body.charStream(), usdRates);
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
                completeRemote(new State(usdRates, System.currentTimeMillis()));
            }
        });
    }

    private static Map<String, BigDecimal> parseProviderRates(Provider provider, Reader reader) {
        JsonElement rootElement = JsonParser.parseReader(reader);
        if (rootElement == null || !rootElement.isJsonObject()) {
            return null;
        }
        JsonObject root = rootElement.getAsJsonObject();
        JsonObject ratesObj;
        boolean lowercaseKeys = false;
        switch (provider) {
            case COINBASE: {
                JsonObject data = getAsObject(root, "data");
                ratesObj = getAsObject(data, "rates");
                break;
            }
            case JSDELIVR:
            case PAGES_DEV: {
                ratesObj = getAsObject(root, "usd");
                lowercaseKeys = true;
                break;
            }
            case OPEN_ER_API: {
                ratesObj = getAsObject(root, "rates");
                break;
            }
            default:
                return null;
        }
        if (ratesObj == null) {
            return null;
        }
        Map<String, BigDecimal> usdRates = new HashMap<>();
        for (String code : CURRENCIES) {
            BigDecimal usdRate = parseInvertedRate(code, ratesObj, lowercaseKeys);
            if (usdRate != null) {
                usdRates.put(code, usdRate);
            }
        }
        if (usdRates.size() <= 1) {
            return null;
        }
        return usdRates;
    }

    private static void parseCoinGecko(Reader reader, Map<String, BigDecimal> usdRates) {
        JsonElement rootElement = JsonParser.parseReader(reader);
        if (rootElement == null || !rootElement.isJsonObject()) {
            return;
        }
        JsonObject root = rootElement.getAsJsonObject();
        for (String[] pair : COINGECKO_IDS) {
            JsonObject entry = getAsObject(root, pair[0]);
            if (entry != null) {
                BigDecimal usdPrice = readPositiveDecimal(entry.get("usd"));
                if (usdPrice != null) {
                    usdRates.put(pair[1], usdPrice);
                }
            }
        }
    }

    private static void parseTonApi(Reader reader, Map<String, BigDecimal> usdRates) {
        JsonElement rootElement = JsonParser.parseReader(reader);
        if (rootElement == null || !rootElement.isJsonObject()) {
            return;
        }
        JsonObject rates = getAsObject(rootElement.getAsJsonObject(), "rates");
        JsonObject ton = getAsObject(rates, GRAM);
        JsonObject prices = getAsObject(ton, "prices");
        if (prices != null) {
            BigDecimal usdPrice = readPositiveDecimal(prices.get(USD));
            if (usdPrice != null) {
                usdRates.put(GRAM, usdPrice);
            }
        }
    }

    private static JsonObject getAsObject(JsonObject parent, String key) {
        if (parent == null) {
            return null;
        }
        JsonElement element = parent.get(key);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static BigDecimal parseInvertedRate(String currency, JsonObject rates, boolean lowercaseKeys) {
        if (USD.equals(currency)) {
            return BigDecimal.ONE;
        }
        String key = lowercaseKeys ? currency.toLowerCase(Locale.ROOT) : currency;
        BigDecimal rate = readPositiveDecimal(rates.get(key));
        if (rate == null) {
            return null;
        }
        return BigDecimal.ONE.divide(rate, 16, RoundingMode.HALF_UP);
    }

    private static BigDecimal readPositiveDecimal(JsonElement element) {
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(element.getAsString());
            return value.signum() > 0 ? value : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String normalize(String currency) {
        if (currency == null) return "";
        return currency.trim().toUpperCase(Locale.ROOT);
    }
}
