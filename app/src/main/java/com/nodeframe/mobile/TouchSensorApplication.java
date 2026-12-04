package com.nodeframe.mobile;

import android.app.Application;

public final class TouchSensorApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        AppLanguage.initialize(this);
    }
}
