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

package com.radolyn.ayugram.utils.remote;

import android.text.TextUtils;

import com.google.gson.Gson;

import org.jetbrains.annotations.NotNull;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.OkHttpClient;

public class RemoteHttpImpl {
    private static final OkHttpClient client;
    private static final Gson gson;

    static {
        client = new OkHttpClient.Builder()
                .readTimeout(10, TimeUnit.SECONDS)
                .connectTimeout(10, TimeUnit.SECONDS)
                .build();

        gson = new Gson();
    }

    public static void getConfig(RequestDelegate completionBlock) {
        try {
            var request = new okhttp3.Request.Builder()
                    .url("https://update.ayugram.one/rc/current/android")
                    .build();

            client.newCall(request).enqueue(new okhttp3.Callback() {
                @Override
                public void onFailure(@NotNull Call call, @NotNull IOException e) {
                    try {
                        completionBlock.run(null, null);
                    } catch (Exception ignored) {

                    }
                }

                @Override
                public void onResponse(@NotNull okhttp3.Call call, @NotNull okhttp3.Response response) {
                    try (response) {
                        if (response.isSuccessful()) {
                            try {
                                if (processResponse(response)) {
                                    return;
                                }
                            } catch (Exception e) {
                                completionBlock.run(null, null);
                                return;
                            }
                        }
                        completionBlock.run(null, null);
                    } catch (Exception ignored) {

                    }
                }

                private boolean processResponse(@NotNull okhttp3.Response response) {
                    try {
                        var body = response.body();
                        if (body == null) {
                            return false;
                        }
                        var string = body.string();
                        if (!TextUtils.isEmpty(string)) {
                            var rc = gson.fromJson(string, RC.class);
                            if (rc != null && rc.messages != null && rc.messages.length > 0) {
                                var convMessages = new TLGen_messages_Messages_messages();
                                for (var message : rc.messages) {
                                    var convMessage = new TLRPC.TL_message();
                                    convMessage.message = message;
                                    convMessages.messages.add(convMessage);
                                }

                                completionBlock.run(convMessages, null);
                                return true;
                            }
                        }
                    } catch (Exception ignored) {

                    }
                    return false;
                }
            });
        } catch (Exception ignored) {

        }
    }

    private static class RC {
        public String[] messages;
    }
}
