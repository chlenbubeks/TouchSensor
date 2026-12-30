package android.net;
public class Uri {
    private final String text;
    private Uri(String text) { this.text = text; }
    public static Uri parse(String value) { return new Uri(value); }
    public static Uri fromFile(java.io.File file){ return new Uri(file.toURI().toString()); }
    public String getScheme() { return java.net.URI.create(text).getScheme(); }
    public String getAuthority() { return java.net.URI.create(text).getAuthority(); }
    @Override public boolean equals(Object other) { return other instanceof Uri uri && text.equals(uri.text); }
    @Override public int hashCode() { return text.hashCode(); }
    @Override public String toString() { return text; }
}
