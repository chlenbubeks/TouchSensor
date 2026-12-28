package com.nodeframe.mobile;

/** Shared semantic colors for the workspace, home, inspectors and dialogs. */
final class TouchSensorTheme {
    record Palette(int background, int surface, int surfaceContainer, int input, int outline,
                   int onSurface, int onSurfaceVariant, int primary, int onPrimary,
                   int primaryContainer, int onPrimaryContainer, int errorContainer,
                   int onErrorContainer, int ripple, int preview) { }

    private static final Palette LIGHT = new Palette(
            0xfff0f3f8, 0xffffffff, 0xffe9eef6, 0xfff5f7fb, 0xffd6dfe9,
            0xff131d2b, 0xff53637a, 0xff00664f, 0xffffffff, 0xffd0f5e8,
            0xff004d3a, 0xffffe9e8, 0xffa22731, 0x23006c55, 0xff101418);
    private static final Palette DARK = new Palette(
            0xff0b0e14, 0xff151a23, 0xff202734, 0xff0d1119, 0xff303948,
            0xfff4f6fb, 0xffaab7cc, 0xff7ceac5, 0xff082c25, 0xff143b35,
            0xff99f1d5, 0xff3b222f, 0xffffa1ae, 0x287decca, 0xff07090e);

    static Palette palette(boolean light) { return light ? LIGHT : DARK; }

    static int family(GraphDocument.Category group, boolean light) {
        return switch (group) {
            case TOP -> light ? 0xff255da4 : 0xffa7c6ff;
            case MATH -> light ? 0xff00664f : 0xff7ceac5;
            case AUDIO -> light ? 0xff6640a4 : 0xffcdb3ff;
            case GEO -> light ? 0xff8c4809 : 0xffffb681;
        };
    }

    private TouchSensorTheme() { }
}
