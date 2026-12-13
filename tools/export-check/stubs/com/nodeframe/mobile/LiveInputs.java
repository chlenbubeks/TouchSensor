package com.nodeframe.mobile;
import android.content.Context;
final class LiveInputs {
    static LiveInputs shared(Context context) { return new LiveInputs(); }
}
