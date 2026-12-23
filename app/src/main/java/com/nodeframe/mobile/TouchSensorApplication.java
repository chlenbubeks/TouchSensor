package com.nodeframe.mobile;

import android.app.Application;

public final class TouchSensorApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        EngineOptions.load(this);
        AppLanguage.initialize(this);
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            EngineOptions.Frames.clearAll();
            GpuChain.trim();
        }
    }
}
