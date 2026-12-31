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

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Base64;

import com.radolyn.ayugram.utils.AyuLog;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class AyuMapsTokenService extends Binder {
    private static final ComponentName COMPONENT = new ComponentName("com.google.android.gms", "com.google.android.gms.maps.auth.ApiTokenService");
    private static final String DESCRIPTOR = "com.google.android.gms.maps.auth.IApiTokenService";
    private static final String TOKEN_URL = "https://mapsmobilesdks-pa.googleapis.com/$rpc/google.internal.maps.mapsmobilesdks.v1.MapsMobileSDKsService/CreateAndroidApiToken";
    private static final String GMS_API_KEY = "AIzaSyDgmW4ZMvNblSXqMOgsbY8uRrTnfR3E7pY";
    private static final long VALIDITY_DURATION = TimeUnit.DAYS.toMillis(5);

    private static final short ERROR_PACKAGE_MISMATCH = 1;
    private static final short ERROR_NO_CERTIFICATE = 2;
    private static final short ERROR_NO_API_KEY = 3;
    private static final short ERROR_SERVER = 4;
    private static final short ERROR_TIMEOUT = 5;

    private static final Set<ServiceConnection> connections = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final AyuMapsTokenService instance = new AyuMapsTokenService();

    public static boolean bindService(Intent service, ServiceConnection conn) {
        if (!COMPONENT.equals(service.getComponent()) || !CloudMessagingUtils.spoofingNeeded()) {
            return false;
        }
        connections.add(conn);
        AndroidUtilities.runOnUIThread(() -> {
            if (connections.contains(conn)) {
                conn.onServiceConnected(COMPONENT, instance);
            }
        });
        return true;
    }

    public static boolean unbindService(ServiceConnection conn) {
        return connections.remove(conn);
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (code != FIRST_CALL_TRANSACTION) {
            return super.onTransact(code, data, reply, flags);
        }
        data.enforceInterface(DESCRIPTOR);
        Bundle request = data.readInt() != 0 ? Bundle.CREATOR.createFromParcel(data) : new Bundle();
        Bundle response = requestToken(request);
        if (reply != null) {
            reply.writeNoException();
            reply.writeInt(1);
            response.writeToParcel(reply, 0);
        }
        return true;
    }

    private static Bundle requestToken(Bundle request) {
        String packageName = request.getString("PACKAGE_NAME");
        if (!ApplicationLoader.applicationContext.getPackageName().equals(packageName)) {
            return error(ERROR_PACKAGE_MISMATCH);
        }
        String certificate = getCertificateFingerprint(packageName);
        if (certificate == null) {
            return error(ERROR_NO_CERTIFICATE);
        }
        String apiKey = request.getString("API_KEY");
        if (apiKey == null) {
            return error(ERROR_NO_API_KEY);
        }

        ByteArrayOutputStream tokenRequest = new ByteArrayOutputStream();
        writeString(tokenRequest, 1, apiKey);
        writeString(tokenRequest, 2, certificate);
        writeString(tokenRequest, 3, packageName);
        writeVarint(tokenRequest, 4 << 3);
        writeVarint(tokenRequest, System.currentTimeMillis() + VALIDITY_DURATION);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeBytes(body, 1, tokenRequest.toByteArray());

        ByteArrayOutputStream clientInfo = new ByteArrayOutputStream();
        writeVarint(clientInfo, 34 << 3);
        writeVarint(clientInfo, request.getInt("CLIENT_TYPE"));
        writeBytes(clientInfo, 46, new byte[]{(1 << 3) | 2, 0});

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(TOKEN_URL).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setDoOutput(true);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/x-protobuf");
            connection.setRequestProperty("X-Goog-Api-Key", GMS_API_KEY);
            connection.setRequestProperty("X-Gmm-Client-bin", Base64.encodeToString(clientInfo.toByteArray(), Base64.NO_WRAP));
            try (OutputStream out = connection.getOutputStream()) {
                body.writeTo(out);
            }
            int responseCode = connection.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                AyuLog.e("Maps token request failed: HTTP " + responseCode);
                return error(ERROR_SERVER);
            }
            byte[] responseBody;
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int read;
                while ((read = in.read(chunk)) != -1) {
                    buffer.write(chunk, 0, read);
                }
                responseBody = buffer.toByteArray();
            }
            String token = readToken(responseBody);
            if (token == null || token.isEmpty()) {
                AyuLog.e("Maps token response has no token");
                return error(ERROR_SERVER);
            }
            Bundle response = new Bundle(3);
            response.putString("API_TOKEN", token);
            response.putLong("EXPIRY_TIME", System.currentTimeMillis() + VALIDITY_DURATION);
            response.putLong("VALIDITY_DURATION", VALIDITY_DURATION);
            return response;
        } catch (IOException e) {
            AyuLog.e("Maps token request failed", e);
            return error(ERROR_TIMEOUT);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String getCertificateFingerprint(String packageName) {
        try {
            var info = ApplicationLoader.applicationContext.getPackageManager().getPackageInfo(packageName, PackageManager.GET_SIGNATURES);
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(info.signatures[0].toByteArray());
            return Utilities.bytesToHex(digest).toUpperCase(Locale.ROOT);
        } catch (Exception e) {
            AyuLog.e("Maps token certificate lookup failed", e);
            return null;
        }
    }

    private static String readToken(byte[] data) {
        int[] position = {0};
        while (position[0] < data.length) {
            long tag = readVarint(data, position);
            int wireType = (int) (tag & 7);
            if (wireType == 2) {
                int length = (int) readVarint(data, position);
                if (length < 0 || position[0] + length > data.length) {
                    return null;
                }
                if (tag >>> 3 == 1) {
                    return new String(data, position[0], length, StandardCharsets.UTF_8);
                }
                position[0] += length;
            } else if (wireType == 0) {
                readVarint(data, position);
            } else if (wireType == 1) {
                position[0] += 8;
            } else if (wireType == 5) {
                position[0] += 4;
            } else {
                return null;
            }
        }
        return null;
    }

    private static long readVarint(byte[] data, int[] position) {
        long result = 0;
        for (int shift = 0; shift < 64 && position[0] < data.length; shift += 7) {
            byte b = data[position[0]++];
            result |= (long) (b & 0x7f) << shift;
            if ((b & 0x80) == 0) {
                break;
            }
        }
        return result;
    }

    private static void writeVarint(ByteArrayOutputStream out, long value) {
        while ((value & ~0x7fL) != 0) {
            out.write((int) ((value & 0x7f) | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
    }

    private static void writeBytes(ByteArrayOutputStream out, int field, byte[] bytes) {
        writeVarint(out, (field << 3) | 2);
        writeVarint(out, bytes.length);
        out.write(bytes, 0, bytes.length);
    }

    private static void writeString(ByteArrayOutputStream out, int field, String value) {
        writeBytes(out, field, value.getBytes(StandardCharsets.UTF_8));
    }

    private static Bundle error(short code) {
        Bundle bundle = new Bundle(1);
        bundle.putShort("ERROR_CODE", code);
        return bundle;
    }
}
