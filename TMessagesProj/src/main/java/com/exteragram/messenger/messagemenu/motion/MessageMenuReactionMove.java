/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.motion;

import android.graphics.Rect;
import android.os.SystemClock;

public final class MessageMenuReactionMove {
    private static final long TARGET_TIMEOUT_MS = 800;

    private int targetSize;
    private long waitStart = -1;
    private long lastFrame = -1;

    public boolean updateTarget(Rect bounds) {
        if (bounds.isEmpty()) {
            return false;
        }
        targetSize = bounds.height();
        return true;
    }

    public int getTargetSize() {
        return targetSize;
    }

    public boolean hasTimedOut() {
        final long now = SystemClock.uptimeMillis();
        if (waitStart < 0) {
            waitStart = now;
        }
        return now - waitStart >= TARGET_TIMEOUT_MS;
    }

    public float nextFrameTime() {
        final long now = SystemClock.uptimeMillis();
        final float elapsed = lastFrame < 0 ? 16f : Math.min(250f, now - lastFrame);
        lastFrame = now;
        return elapsed;
    }
}
