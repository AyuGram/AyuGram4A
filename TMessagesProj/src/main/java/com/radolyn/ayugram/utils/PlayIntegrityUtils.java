/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2026
 *
 * Licensed under the GNU GPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package com.radolyn.ayugram.utils;

import com.exteragram.messenger.utils.network.RemoteUtils;

import org.telegram.messenger.Utilities;
import org.telegram.ui.LoginActivity;

import java.util.Set;

public class PlayIntegrityUtils {
    public static String getTokenString() {
        var strategy = RemoteUtils.getStringConfigValue(RemoteUtils.Ayu.INTEGRITY_PASS_METHOD, "exception_gp_not_installed");

        if (strategy.equals("random")) {
            var choices = RemoteUtils.getStringSetConfigValue(RemoteUtils.Ayu.INTEGRITY_PASS_RANDOM, Set.of("exception_gp_not_installed", "exception_token_null", "ignore"));
            var choice = choices.toArray()[Utilities.random.nextInt(choices.size())];
            return map((String) choice);
        }

        return map(strategy);
    }

    private static String map(String strategy) {
        return switch (strategy) {
            case "exception_gp_not_installed" -> {
                var error1 = new com.radolyn.ayugram.utils.fcm.IntegrityServiceException(-2, null);
                yield "PLAYINTEGRITY_FAILED_EXCEPTION_" + LoginActivity.errorString(error1);
            }
            case "exception_wrong_nonce" -> {
                var error2 = new com.radolyn.ayugram.utils.fcm.IntegrityServiceException(-13, new IllegalArgumentException("bad base-64"));
                yield "PLAYINTEGRITY_FAILED_EXCEPTION_" + LoginActivity.errorString(error2);
            }
            case "exception_by_id" -> {
                var id = RemoteUtils.getIntConfigValue(RemoteUtils.Ayu.INTEGRITY_PASS_EXCEPTION_ID, -3);
                var error3 = new com.radolyn.ayugram.utils.fcm.IntegrityServiceException(id, null);
                yield "PLAYINTEGRITY_FAILED_EXCEPTION_" + LoginActivity.errorString(error3);
            }
            case "exception_no_project" -> "PLAYINTEGRITY_FAILED_EXCEPTION_NOPROJECT";
            case "exception_token_null" -> "PLAYINTEGRITY_FAILED_EXCEPTION_NULL";
            case "ignore" -> null;
            default -> "PLAYINTEGRITY_FAILED_EXCEPTION_NULL";
        };
    }
}
