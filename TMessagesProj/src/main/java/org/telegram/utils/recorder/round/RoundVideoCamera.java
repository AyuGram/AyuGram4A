package org.telegram.utils.recorder.round;

import androidx.annotation.NonNull;

abstract class RoundVideoCamera {

    abstract void startSegment(
            @NonNull RoundVideoMp4Writer writer,
            long timelineOffsetUs,
            @NonNull RoundVideoSession.CameraFacing facing
    );

    abstract boolean setCameraFacing(@NonNull RoundVideoSession.CameraFacing facing);

    abstract boolean isDualActive();

    abstract void setDualPip(boolean on, float cx, float cy, float radius, float alpha, float swap);

    abstract boolean isPipCutShown();

    abstract void setDualSwapTimeline(float from, float to, long startUptimeMs);

    abstract void setDisplay(@NonNull RoundVideoDisplayState state, @NonNull RoundVideoDisplayLog log);

    abstract boolean isDualRuledOut();

    abstract boolean isDualRecordable();

    abstract void armFlip();

    abstract void setShapeRadii(float[] radii);

    abstract void setWindowFrameCost(long costNs);

    abstract boolean isShapeTurning();

    abstract void setPreviewShapeByView(boolean byView);

    abstract boolean setZoom(float progress);

    abstract boolean setZoomRatio(float ratio);

    abstract boolean setFocusPoint(float x, float y);

    abstract boolean setTorchEnabled(boolean enabled);

    abstract boolean setStandbyTorchEnabled(boolean enabled);

    abstract boolean stopSegment();

    abstract void release();
}
