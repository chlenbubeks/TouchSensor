package android.provider;
import android.content.ContentResolver;
import android.net.Uri;

public final class DocumentsContract {
    public static class Document {
        public static final int FLAG_DIR_SUPPORTS_CREATE = 8;
    }
    public static int files;
    public static boolean offline;
    public static boolean isTreeUri(Uri uri) { return uri.toString().contains("/tree/"); }
    public static String getTreeDocumentId(Uri tree) { return tree.toString().split("/tree/")[1].split("/")[0]; }
    public static Uri buildDocumentUriUsingTree(Uri tree, String id) { return Uri.parse(tree + "/document/" + id); }
    public static Uri createDocument(ContentResolver resolver, Uri parent, String mime, String name) {
        if (!"video/mp4".equals(mime) || !name.endsWith(".mp4")) throw new AssertionError("Invalid MP4 request");
        if (!parent.toString().endsWith("/document/" + getTreeDocumentId(parent))) throw new AssertionError("Bad parent");
        if (offline) return null;
        return Uri.parse(parent + "/file" + (++files));
    }
}
