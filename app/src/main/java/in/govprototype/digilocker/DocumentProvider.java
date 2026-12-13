package in.govprototype.digilocker;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.FileNotFoundException;

public final class DocumentProvider extends ContentProvider {
    private DocumentStore store;

    @Override public boolean onCreate() {
        store = new DocumentStore(getContext());
        return true;
    }

    private DocumentStore.Entry entry(Uri uri) throws Exception {
        if (uri.getPathSegments().size() != 2) throw new FileNotFoundException();
        return store.read(uri.getPathSegments().get(0));
    }

    private DocumentStore.Page page(Uri uri, DocumentStore.Entry entry) {
        return entry.pages().get(Integer.parseInt(uri.getPathSegments().get(1)));
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!mode.equals("r")) throw new FileNotFoundException();
        try {
            DocumentStore.Entry entry = entry(uri);
            return ParcelFileDescriptor.open(store.file(entry, page(uri, entry)), ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (Exception error) {
            throw new FileNotFoundException("Document unavailable.");
        }
    }

    @Override public String getType(Uri uri) {
        try { return page(uri, entry(uri)).mime(); }
        catch (Exception error) { return null; }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        try {
            DocumentStore.Entry entry = entry(uri);
            DocumentStore.Page page = page(uri, entry);
            String extension = switch (page.mime()) {
                case "application/pdf" -> ".pdf";
                case "image/png" -> ".png";
                default -> ".jpg";
            };
            String suffix = entry.pages().size() > 1 ? " - " + (Integer.parseInt(uri.getLastPathSegment()) + 1) : "";
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String column : columns) {
                row.add(switch (column) {
                    case OpenableColumns.DISPLAY_NAME -> entry.name() + suffix + extension;
                    case OpenableColumns.SIZE -> store.file(entry, page).length();
                    default -> null;
                });
            }
        } catch (Exception ignored) {
            // The file may have been removed since sharing.
        }
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
