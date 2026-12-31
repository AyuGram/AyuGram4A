package org.telegram.messenger;

import android.text.TextUtils;

import org.telegram.PhoneFormat.CallingCodeInfo;
import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.utils.BillingUtilities;

import java.text.NumberFormat;
import java.util.Currency;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class BillingController {
    private static BillingController instance;
    private final Map<String, Integer> currencyExpMap = new HashMap<>();

    public static synchronized BillingController getInstance() {
        if (instance == null) {
            instance = new BillingController();
        }
        return instance;
    }

    private BillingController() {
        BillingUtilities.extractCurrencyExp(currencyExpMap);
    }

    public String formatCurrency(long amount, String currency) {
        return formatCurrency(amount, currency, getCurrencyExp(currency));
    }

    public String formatCurrency(long amount, String currency, int exp) {
        return formatCurrency(amount, currency, exp, false);
    }

    private static NumberFormat currencyInstance;
    public String formatCurrency(long amount, String currency, int exp, boolean rounded) {
        if (currency == null || currency.isEmpty()) {
            return String.valueOf(amount);
        }
        if ("TON".equalsIgnoreCase(currency)) {
            return "TON " + (amount / 1_000_000_000.0);
        }
        if ("XTR".equalsIgnoreCase(currency)) {
            return "XTR " + LocaleController.formatNumber(amount, ',');
        }
        try {
            Currency cur = Currency.getInstance(currency);
            if (cur != null) {
                if (currencyInstance == null) {
                    currencyInstance = NumberFormat.getCurrencyInstance();
                }
                currencyInstance.setCurrency(cur);
                if (rounded) {
                    currencyInstance.setMaximumFractionDigits(0);
                    currencyInstance.setMinimumFractionDigits(0);
                    return currencyInstance.format(Math.round(amount / Math.pow(10, exp)));
                }
                final int defaultFractionDigits = cur.getDefaultFractionDigits();
                currencyInstance.setMinimumFractionDigits(defaultFractionDigits);
                currencyInstance.setMaximumFractionDigits(defaultFractionDigits);
                return currencyInstance.format(amount / Math.pow(10, exp));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return amount + " " + currency;
    }

    @SuppressWarnings("ConstantConditions")
    public int getCurrencyExp(String currency) {
        return currencyExpMap.getOrDefault(currency, 0);
    }

    public String getTargetCurrency(int account, boolean forceUsd) {
        if (forceUsd) {
            return "USD";
        }
        String phone = UserConfig.getInstance(account).getClientPhone();
        return getCurrencyByPhone(phone);
    }

    private String getCurrencyByPhone(String phone) {
        if (TextUtils.isEmpty(phone)) {
            return null;
        }
        String digits = PhoneFormat.stripExceptNumbers(phone);
        if (TextUtils.isEmpty(digits)) {
            return null;
        }
        CallingCodeInfo info = PhoneFormat.getInstance().findCallingCodeInfo(digits);
        if (info == null || info.countries == null || info.countries.isEmpty()) {
            return null;
        }
        String country = info.countries.get(0);
        String localeCountry = Locale.getDefault().getCountry();
        if (!TextUtils.isEmpty(localeCountry)) {
            for (String candidate : info.countries) {
                if (localeCountry.equalsIgnoreCase(candidate)) {
                    country = candidate;
                    break;
                }
            }
        }
        if (TextUtils.isEmpty(country) || country.charAt(0) == '_') {
            return null;
        }
        try {
            Currency currency = Currency.getInstance(new Locale("", country.toUpperCase(Locale.ROOT)));
            return currency != null ? currency.getCurrencyCode() : null;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

}
