package com.jimmy.spider.filament;

/**
 * 3D 渲染視口介面：解耦 HudOverlayView 與底層渲染引擎（Google Filament）。
 */
public interface CityViewport {
    interface FrameCallback {
        void onFrameUpdated(int speedKmh, int altM, int ringsGot, int goal, int score, int combo,
                            boolean hasZip, float zipScreenX, float zipScreenY);
    }

    float[] pickBuildingPoint(float normX, float normY);

    void requestRebuildCity();
}
