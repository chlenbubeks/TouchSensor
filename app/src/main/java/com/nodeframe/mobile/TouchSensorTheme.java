package com.nodeframe.mobile;

/** Shared semantic colors for the workspace, home, inspectors and dialogs. */
final class TouchSensorTheme {
    record Palette(int background, int surface, int surfaceContainer, int input, int outline,
                   int onSurface, int onSurfaceVariant, int primary, int onPrimary,
                   int primaryContainer, int onPrimaryContainer, int errorContainer,
                   int onErrorContainer, int ripple, int preview) { }

    private static final Palette LIGHT = new Palette(
            0xffeff3f4, 0xffffffff, 0xffedf1f3, 0xfff5f7f8, 0xffd3dcdf,
            0xff161f24, 0xff506169, 0xff006951, 0xffffffff, 0xffceefe4,
            0xff064c3b, 0xffffe9e8, 0xffa22731, 0x23006c55, 0xff101418);
    private static final Palette DARK = new Palette(
            0xff0e1115, 0xff191d23, 0xff242a32, 0xff11151a, 0xff333c46,
            0xffeff4f7, 0xffadb9c5, 0xff8de5c4, 0xff0d3128, 0xff203f39,
            0xffa5f0d6, 0xff40252d, 0xffffa7ac, 0x2f9de5d0, 0xff0b0e12);

    static Palette palette(boolean light) { return light ? LIGHT : DARK; }

    static int family(GraphDocument.Category group, boolean light) {
        return switch (group) {
            case TOP -> light ? 0xff255da4 : 0xff9dc4ff;
            case MATH -> light ? 0xff006951 : 0xff8de5c4;
            case AUDIO -> light ? 0xff6640a4 : 0xffc9afff;
            case GEO -> light ? 0xff8c4809 : 0xffffbf82;
        };
    }

    private TouchSensorTheme() { }
}
