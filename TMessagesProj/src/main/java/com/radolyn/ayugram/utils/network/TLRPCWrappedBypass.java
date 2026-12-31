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

package com.radolyn.ayugram.utils.network;

import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLObject;

public class TLRPCWrappedBypass extends TLMethod<TLObject> {
    private final TLMethod<?> wrappedObject;

    private TLRPCWrappedBypass(TLMethod<?> wrappedObject) {
        this.wrappedObject = wrappedObject;
    }

    public TLMethod<?> getWrappedObject() {
        return wrappedObject;
    }

    @Override
    public String getName() {
        return wrappedObject.getName();
    }

    @Override
    public TLObject deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
        return wrappedObject.deserializeResponseT(stream, constructor, exception);
    }

    public static TLRPCWrappedBypass wrap(TLMethod<?> object) {
        return new TLRPCWrappedBypass(object);
    }
}
