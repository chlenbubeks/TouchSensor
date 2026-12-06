package com.nodeframe.mobile;

final class TouchSensorTheme {
    record Palette(int background, int surface, int surfaceContainer, int input, int outline,
                   int onSurface, int onSurfaceVariant, int primary, int onPrimary,
                   int primaryContainer, int onPrimaryContainer, int errorContainer,
                   int onErrorContainer, int ripple, int preview) { }

    private static final Palette LIGHT = new Palette(
            0xFFFFF8F3, 0xFFFFFCF8, 0xFFF1EBE6, 0xFFF3EDE8, 0xFFCFC5BF,
            0xFF221D1B, 0xFF554E4A, 0xFF36578D, 0xFFFFFFFF, 0xFFDBE7FF,
            0xFF16315D, 0xFFFFDAD6, 0xFF7F2523, 0x2436578D, 0xFF141922);
    private static final Palette DARK = new Palette(
            0xFF11151D, 0xFF1C2330, 0xFF263142, 0xFF282F3D, 0xFF4A5768,
            0xFFE9EDF7, 0xFFC1C9DA, 0xFFADC7FF, 0xFF112A4D, 0xFF30466B,
            0xFFDCE7FE, 0xFF5D2528, 0xFFFFDAD6, 0x32ADC7FF, 0xFF141922);

    static Palette palette(boolean light) {
        return light ? LIGHT : DARK;
    }

    private TouchSensorTheme() { }
}
