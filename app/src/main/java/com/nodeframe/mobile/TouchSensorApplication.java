package com.nodeframe.mobile;

import android.app.Application;

public final class TouchSensorApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        if (ScriptService.isolated()) return;
        Python.runner = new ScriptClient(this);
        EngineOptions.load(this);
        AppLanguage.initialize(this);
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (ScriptService.isolated()) return;
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            EngineOptions.Frames.clearAll();
            GpuChain.trim();
        }
    }
}
