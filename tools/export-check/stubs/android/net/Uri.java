package android.net;
public class Uri {
    private final String text;
    private Uri(String text) { this.text = text; }
    public static Uri parse(String value) { return new Uri(value); }
    @Override public String toString() { return text; }
}
