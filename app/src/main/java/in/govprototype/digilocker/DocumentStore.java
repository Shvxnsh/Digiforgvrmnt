package in.govprototype.digilocker;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

final class DocumentStore {
    static final String AADHAAR = "Aadhaar Card";
    static final int MAX_IMAGES = 12;
    private static final long MAX_BYTES = 30L * 1024 * 1024;
    private final Context context;
    private final File root;

    record Page(String file, String mime) {}
    record Entry(String id, String name, String type, String aadhaarLastFour, long added, List<Page> pages) {}

    DocumentStore(Context context) {
        this.context = context.getApplicationContext();
        this.root = new File(context.getNoBackupFilesDir(), "issued");
    }

    synchronized List<Entry> list() throws Exception {
        List<Entry> result = new ArrayList<>();
        File[] dirs = root.listFiles();
        if (dirs == null) return result;
        for (File dir : dirs) {
            if (!dir.isDirectory() || !isId(dir.getName())) continue;
            File index = new File(dir, "entry.json");
            if (!index.exists() && !new File(dir, "entry.json.bak").exists()) continue;
            try {
                result.add(read(dir.getName()));
            } catch (Exception error) {
                android.util.Log.w("DigiLocker", "Could not read a saved document record");
            }
        }
        result.sort(Comparator.comparingLong(Entry::added).reversed());
        return result;
    }

    synchronized Entry read(String id) throws Exception {
        if (!isId(id)) throw new IOException("Invalid document.");
        AtomicFile index = new AtomicFile(new File(new File(root, id), "entry.json"));
        JSONObject json = new JSONObject(new String(index.readFully(), StandardCharsets.UTF_8));
        JSONArray values = json.getJSONArray("pages");
        List<Page> pages = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject page = values.getJSONObject(i);
            pages.add(new Page(page.getString("file"), page.getString("mime")));
        }
        String type = json.getString("type");
        String lastFour = json.optString("aadhaarLastFour");
        return new Entry(id, json.getString("name"), type,
                AADHAAR.equals(type) && lastFour.matches("[0-9]{4}") ? lastFour : "",
                json.getLong("added"), Collections.unmodifiableList(pages));
    }

    synchronized Entry save(String name, String type, String aadhaarLastFour, List<Uri> sources,
                            Entry replacing) throws Exception {
        if (sources.isEmpty() || sources.size() > MAX_IMAGES) {
            throw new IOException("Choose one PDF or up to " + MAX_IMAGES + " photos.");
        }
        checkLastFour(aadhaarLastFour);
        String id = replacing == null ? UUID.randomUUID().toString() : replacing.id();
        File dir = new File(root, id);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Storage is unavailable.");
        List<Page> pages = new ArrayList<>();
        List<File> created = new ArrayList<>();
        long size = 0;
        try {
            for (Uri source : sources) {
                File file = new File(dir, UUID.randomUUID().toString());
                created.add(file);
                try (InputStream input = context.getContentResolver().openInputStream(source);
                     FileOutputStream output = new FileOutputStream(file)) {
                    if (input == null) throw new IOException("Couldn’t open the selected file.");
                    byte[] buffer = new byte[32768];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        size += count;
                        if (size > MAX_BYTES) throw new IOException("Choose files totaling 30 MB or less.");
                        output.write(buffer, 0, count);
                    }
                    output.getFD().sync();
                }
                String mime = validate(file);
                if (mime.equals("application/pdf") && sources.size() > 1) {
                    throw new IOException("Choose one PDF, or select images for front and back.");
                }
                pages.add(new Page(file.getName(), mime));
            }
            long added = replacing == null ? System.currentTimeMillis() : replacing.added();
            Entry entry = new Entry(id, name, type, AADHAAR.equals(type) ? aadhaarLastFour : "",
                    added, Collections.unmodifiableList(new ArrayList<>(pages)));
            write(entry);
            if (replacing != null) {
                for (Page page : replacing.pages()) Files.deleteIfExists(file(replacing, page).toPath());
            }
            return entry;
        } catch (Exception error) {
            boolean committed = false;
            try {
                committed = read(id).pages().equals(pages) && !pages.isEmpty();
            } catch (Exception ignored) {
                // The new record has not been published.
            }
            if (committed) return read(id);
            for (File file : created) file.delete();
            if (replacing == null) dir.delete();
            throw error;
        }
    }

    synchronized void updateAadhaarLastFour(String id, String lastFour) throws Exception {
        checkLastFour(lastFour);
        Entry current = read(id);
        if (!AADHAAR.equals(current.type())) throw new IOException("Choose an Aadhaar card.");
        write(new Entry(current.id(), current.name(), current.type(), lastFour, current.added(), current.pages()));
    }

    private static void checkLastFour(String value) throws IOException {
        if (!value.isEmpty() && !value.matches("[0-9]{4}")) {
            throw new IOException("Enter four digits or leave the field blank.");
        }
    }

    synchronized void delete(Entry entry) throws IOException {
        File dir = new File(root, entry.id());
        File deleted = new File(root, "deleted-" + entry.id());
        if (!dir.renameTo(deleted)) throw new IOException("Couldn’t remove this document.");
        File[] files = deleted.listFiles();
        if (files != null) {
            for (File file : files) file.delete();
        }
        deleted.delete();
    }

    File file(Entry entry, Page page) throws IOException {
        if (!isId(entry.id()) || !isId(page.file())) throw new IOException("Invalid file.");
        return new File(new File(root, entry.id()), page.file());
    }

    private void write(Entry entry) throws Exception {
        JSONArray values = new JSONArray();
        for (Page page : entry.pages()) {
            values.put(new JSONObject().put("file", page.file()).put("mime", page.mime()));
        }
        JSONObject json = new JSONObject().put("name", entry.name()).put("type", entry.type())
                .put("added", entry.added()).put("pages", values);
        if (!entry.aadhaarLastFour().isEmpty()) json.put("aadhaarLastFour", entry.aadhaarLastFour());
        AtomicFile index = new AtomicFile(new File(new File(root, entry.id()), "entry.json"));
        FileOutputStream stream = index.startWrite();
        try {
            stream.write(json.toString().getBytes(StandardCharsets.UTF_8));
            index.finishWrite(stream);
        } catch (Exception error) {
            index.failWrite(stream);
            throw error;
        }
    }

    private static String validate(File file) throws IOException {
        byte[] prefix = new byte[5];
        try (InputStream input = Files.newInputStream(file.toPath())) {
            int offset = 0;
            while (offset < prefix.length) {
                int count = input.read(prefix, offset, prefix.length - offset);
                if (count < 0) break;
                offset += count;
            }
        }
        if (new String(prefix, StandardCharsets.US_ASCII).equals("%PDF-")) {
            try (PdfRenderer pdf = openPdf(file)) {
                if (pdf.getPageCount() > 0) return "application/pdf";
            } catch (SecurityException | IllegalArgumentException error) {
                throw new IOException("Choose a readable PDF without a password.");
            }
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        if (bounds.outWidth > 0 && bounds.outHeight > 0 &&
                ("image/jpeg".equals(bounds.outMimeType) || "image/png".equals(bounds.outMimeType))) {
            return bounds.outMimeType;
        }
        throw new IOException("This file couldn’t be read. Choose PDF, JPEG or PNG.");
    }

    static PdfRenderer openPdf(File file) throws IOException {
        ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        try {
            return new PdfRenderer(descriptor);
        } catch (IOException | RuntimeException error) {
            descriptor.close();
            throw error;
        }
    }

    private static boolean isId(String value) {
        return value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }
}
