package android.graphics;

public final class Typeface {
    final java.awt.Font font;

    private Typeface(String name, int flags) {
        font = new java.awt.Font(name, flags, 16);
    }

    public static Typeface create(String name, int flags) {
        String family =
                "serif".equals(name)
                        ? "Serif"
                        : "monospace".equals(name) ? "Monospaced" : "SansSerif";
        return new Typeface(family, flags | ("sans-serif-black".equals(name) ? 1 : 0));
    }
}
