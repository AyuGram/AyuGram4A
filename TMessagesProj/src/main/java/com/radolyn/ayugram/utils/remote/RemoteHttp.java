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

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

public class RemoteHttp implements RemoteFetcher {
    @Override
    public void fetch(Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback) {
        Runnable resolve = () -> RemoteHttpImpl.getConfig((resp, error) -> {
            if (error != null || resp == null) {
                callback.run(null, error);
                return;
            }
            TLGen_messages_Messages res = (TLGen_messages_Messages) resp;
            callback.run(res, null);
        });
        AndroidUtilities.runOnUIThread(resolve);
    }
}
