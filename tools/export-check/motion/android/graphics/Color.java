package android.graphics;

/** Packed 8-bit ARGB operations used by the Transform host fixture. */
public final class Color {
    public static int alpha(int color) { return color >>> 24; }
    public static int argb(int a,int r,int g,int b) { return a<<24 | r<<16 | g<<8 | b; }
}
