/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils;

import android.text.TextUtils;

import com.exteragram.messenger.utils.ui.PopupUtils;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ItemOptions;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

public final class PhoneCountryInfo {

    private static final int MAX_COUNTRIES = 3;

    private static HashMap<String, ArrayList<String>> countriesByCode;
    private static int maxCodeLength;

    private PhoneCountryInfo() {
    }

    public static void addTo(ItemOptions options, String phone, TLGen_UserFull userFull, Theme.ResourcesProvider resourcesProvider) {
        final String exactIso = userFull != null && userFull.settings != null ? userFull.settings.phone_country : null;
        final String country = get(phone, exactIso);
        if (country == null) {
            return;
        }
        PopupUtils.addPopupNote(options, country, Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider));
    }

    private static String get(String phone, String exactIso) {
        final List<String> countries = isValid(exactIso) ? Collections.singletonList(exactIso.toUpperCase(Locale.ROOT)) : countriesForPhone(phone);
        if (countries.isEmpty()) {
            return null;
        }

        final StringBuilder sb = new StringBuilder();
        final int limit = Math.min(countries.size(), MAX_COUNTRIES);
        for (int i = 0; i < limit; i++) {
            if (i != 0) {
                sb.append(" / ");
            }
            final String iso = countries.get(i);
            final String flag = LocaleController.getLanguageFlag(iso);
            if (!TextUtils.isEmpty(flag)) {
                sb.append(flag).append(' ');
            }
            final String name = LocaleController.getCountryName(iso);
            sb.append(TextUtils.isEmpty(name) ? iso : name).append(" (").append(iso).append(')');
        }
        if (countries.size() > limit) {
            sb.append(" +").append(countries.size() - limit);
        }
        return sb.toString();
    }

    private static List<String> countriesForPhone(String phone) {
        if (TextUtils.isEmpty(phone)) {
            return Collections.emptyList();
        }
        final String digits = PhoneFormat.stripExceptNumbers(phone);
        if (digits.length() < 7) {
            return Collections.emptyList();
        }

        if (digits.charAt(0) == '7') {
            final char next = digits.charAt(1);
            return Collections.singletonList(next == '6' || next == '7' ? "KZ" : "RU");
        }
        if (digits.charAt(0) == '1') {
            switch (digits.substring(1, 4)) {
                case "787":
                case "939":
                    return Collections.singletonList("PR");
                case "809":
                case "829":
                case "849":
                    return Collections.singletonList("DO");
            }
        }

        final HashMap<String, ArrayList<String>> map = getCountriesByCode();
        for (int length = Math.min(maxCodeLength, digits.length()); length > 0; length--) {
            final ArrayList<String> countries = map.get(digits.substring(0, length));
            if (countries == null) {
                continue;
            }
            if (length == 1 && digits.charAt(0) == '1') {
                return Arrays.asList("US", "CA");
            }
            return countries;
        }
        return Collections.emptyList();
    }

    private static HashMap<String, ArrayList<String>> getCountriesByCode() {
        if (countriesByCode != null) {
            return countriesByCode;
        }
        final HashMap<String, ArrayList<String>> map = new HashMap<>();
        int maxLength = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(ApplicationLoader.applicationContext.getAssets().open("countries.txt")))) {
            String line;
            while ((line = reader.readLine()) != null) {
                final String[] args = line.split(";");
                if (args.length < 2 || !isValid(args[1])) {
                    continue;
                }
                ArrayList<String> countries = map.get(args[0]);
                if (countries == null) {
                    countries = new ArrayList<>(1);
                    map.put(args[0], countries);
                }
                countries.add(args[1].toUpperCase(Locale.ROOT));
                maxLength = Math.max(maxLength, args[0].length());
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        maxCodeLength = maxLength;
        return countriesByCode = map;
    }

    private static boolean isValid(String iso) {
        return !TextUtils.isEmpty(iso) && iso.length() == 2 && !"FT".equalsIgnoreCase(iso) && Character.isLetter(iso.charAt(0)) && Character.isLetter(iso.charAt(1));
    }
}
