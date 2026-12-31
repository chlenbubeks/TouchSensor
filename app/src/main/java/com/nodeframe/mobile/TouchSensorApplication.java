package com.nodeframe.mobile;

import android.app.Application;

public final class TouchSensorApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        if (ScriptService.isolated()) return;
        Python.runner = new ScriptClient(this);
        EngineOptions.load(this);
        AppLanguage.initialize(this);
        DebugTools.install(this);
        // A killed benchmark worker cannot run its normal finally block.
        try { BenchMedia.clean(this); } catch (RuntimeException ignored) { }
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (ScriptService.isolated()) return;
        if(RenderTrace.recording())RenderTrace.event("memory.trim level="+level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            EngineOptions.Frames.clearAll();
            GpuChain.trim();
        }
    }
}
