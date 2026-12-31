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

package com.radolyn.ayugram.utils.fcm;

import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Status;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class IntegrityServiceException extends ApiException {
    private final Throwable a;

    public int getErrorCode() {
        return super.getStatusCode();
    }

    public final synchronized Throwable getCause() {
        return this.a;
    }

    public IntegrityServiceException(int var1, Throwable var2) {
        super(new Status(var1, String.format(Locale.ROOT, "Integrity API error (%d): %s.", var1, Errors.a(var1))));
        if (var1 == 0) {
            throw new IllegalArgumentException("ErrorCode should not be 0.");
        } else {
            this.a = var2;
        }
    }

    private static final class Errors {
        private static final Map a = new HashMap();
        private static final Map b = new HashMap();

        public static String a(int var0) {
            Map var10000 = a;
            Integer var2 = var0;
            if (var10000.containsKey(var2) && b.containsKey(var2)) {
                String var1 = (String) a.get(var2);
                String var3 = (String) b.get(var2);
                String var10001 = var1 +
                        " (https://developer.android.com/google/play/integrity/reference/com/google/android/play/core/integrity/model/IntegrityErrorCode.html#" +
                        var3 +
                        ")";
                return var10001;
            } else {
                return "";
            }
        }

        static {
            Map var10000 = a;
            Integer var0 = -1;
            var10000.put(var0, "Integrity API is not available.\nIntegrity API is not enabled, or the Play Store version might be old.\nRecommended actions:\n1) Make sure that Integrity API is enabled in Google Play Console.\n2) Ask the user to update Play Store.\n");
            var10000 = a;
            Integer var1 = -2;
            var10000.put(var1, "The Play Store app is either not installed or not the official version.\nAsk the user to install an official and recent version of Play Store.\n");
            var10000 = a;
            Integer var2 = -3;
            var10000.put(var2, "Network error: unable to obtain integrity details.\nAsk the user to check for a connection.\n");
            var10000 = a;
            Integer var3 = -4;
            var10000.put(var3, "No active account found in the Play Store app. Note that the Play Integrity API now supports unauthenticated requests. This error code is used only for older Play Store versions that lack support.\nAsk the user to authenticate in Play Store.\n");
            var10000 = a;
            Integer var4 = -5;
            var10000.put(var4, "PackageManager could not find this app.\nSomething is wrong (possibly an attack). Non-actionable.\n");
            var10000 = a;
            Integer var5 = -6;
            var10000.put(var5, "Google Play Services is not available or version is too old.\nAsk the user to Install or Update Play Services.\n");
            var10000 = a;
            Integer var6 = -7;
            var10000.put(var6, "The calling app UID (user id) does not match the one from Package Manager.\nSomething is wrong (possibly an attack). Non-actionable.\n");
            var10000 = a;
            Integer var7 = -8;
            var10000.put(var7, "The calling app is making too many requests to the API and hence is throttled.\nRetry with an exponential backoff.\n");
            var10000 = a;
            Integer var8 = -9;
            var10000.put(var8, "Binding to the service in the Play Store has failed. This can be due to having an old Play Store version installed on the device.\nAsk the user to update Play Store.\n");
            var10000 = a;
            Integer var9 = -10;
            var10000.put(var9, "Nonce length is too short. The nonce must be a minimum of 16 bytes (before base64 encoding) to allow for a better security.\nRetry with a longer nonce.\n");
            var10000 = a;
            Integer var10 = -11;
            var10000.put(var10, "Nonce length is too long. The nonce must be less than 500 bytes before base64 encoding.\nRetry with a shorter nonce.\n");
            var10000 = a;
            Integer var11 = -12;
            var10000.put(var11, "Unknown internal Google server error.\nRetry with an exponential backoff. Consider filing a bug if fails consistently.\n");
            var10000 = a;
            Integer var12 = -13;
            var10000.put(var12, "Nonce is not encoded as a base64 web-safe no-wrap string.\nRetry with correct nonce format.\n");
            var10000 = a;
            Integer var13 = -14;
            var10000.put(var13, "The Play Store needs to be updated.\nAsk the user to update the Google Play Store.\n");
            var10000 = a;
            Integer var14 = -15;
            var10000.put(var14, "Play Services needs to be updated.\nAsk the user to update Google Play Services.\n");
            var10000 = a;
            Integer var15 = -16;
            var10000.put(var15, "The provided cloud project number is invalid.\nUse the cloud project number which can be found in Project info in your Google Cloud Console for the cloud project where Play Integrity API is enabled.\n");
            var10000 = a;
            Integer var16 = -100;
            var10000.put(var16, "Unknown error processing integrity request.\nRetry with an exponential backoff. Consider filing a bug if fails consistently.\n");
            var10000 = a;
            Integer var17 = -17;
            var10000.put(var17, "There is a transient error on the calling device.\nRetry with an exponential backoff.\n");
            String var18 = "API_NOT_AVAILABLE";
            b.put(var0, var18);
            String var19 = "NETWORK_ERROR";
            b.put(var2, var19);
            var19 = "PLAY_STORE_NOT_FOUND";
            b.put(var1, var19);
            var19 = "PLAY_STORE_ACCOUNT_NOT_FOUND";
            b.put(var3, var19);
            var19 = "PLAY_STORE_VERSION_OUTDATED";
            b.put(var13, var19);
            var19 = "APP_NOT_INSTALLED";
            b.put(var4, var19);
            var19 = "PLAY_SERVICES_NOT_FOUND";
            b.put(var5, var19);
            var19 = "PLAY_SERVICES_VERSION_OUTDATED";
            b.put(var14, var19);
            var19 = "APP_UID_MISMATCH";
            b.put(var6, var19);
            var19 = "TOO_MANY_REQUESTS";
            b.put(var7, var19);
            var19 = "CANNOT_BIND_TO_SERVICE";
            b.put(var8, var19);
            var19 = "NONCE_TOO_SHORT";
            b.put(var9, var19);
            var19 = "NONCE_TOO_LONG";
            b.put(var10, var19);
            var19 = "NONCE_IS_NOT_BASE64";
            b.put(var12, var19);
            var19 = "CLOUD_PROJECT_NUMBER_IS_INVALID";
            b.put(var15, var19);
            var19 = "GOOGLE_SERVER_UNAVAILABLE";
            b.put(var11, var19);
            var19 = "INTERNAL_ERROR";
            b.put(var16, var19);
            var19 = "CLIENT_TRANSIENT_ERROR";
            b.put(var17, var19);
        }
    }
}