package in.govprototype.digilocker;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.pdf.PdfRenderer;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    static final int PURPLE = 0xff3520c6;
    static final int VIOLET = 0xff5534f2;
    static final int INK = 0xff1c1924;
    static final int MUTED = 0xff66636e;
    static final int SURFACE = 0xfff7f7f9;
    static final int LAVENDER = 0xffeee9ff;
    private static final int WHITE = Color.WHITE;
    private static final int PICK = 101;
    private static final String[] TYPES = {
            "Aadhaar Card", "Driving Licence", "PAN Card", "Passport", "Voter ID",
            "Vehicle Registration", "Marksheet", "Other"
    };

    private enum Screen { HOME, SEARCH, ISSUED, MENU, PROFILE, IMPORT, VIEWER }
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArrayList<Uri> selected = new ArrayList<>();
    private List<DocumentStore.Entry> documents = Collections.emptyList();
    private Screen screen = Screen.HOME;
    private Screen previous = Screen.HOME;
    private DocumentStore store;
    private LinearLayout root;
    private ScrollView scroll;
    private LinearLayout results;
    private EditText importName;
    private DocumentStore.Entry replacing;
    private String importType = TYPES[0];
    private DocumentStore.Entry viewing;
    private ZoomImageView viewerImage;
    private TextView pageNumber;
    private TextView previousPage;
    private TextView nextPage;
    private int page;
    private int pages;
    private int renderRequest;
    private int returnScroll;
    private ProgressBar viewerLoading;
    private boolean saving;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        store = new DocumentStore(this);
        try { documents = store.list(); }
        catch (Exception error) { toast("Couldn’t load saved documents."); }
        if (state != null) {
            screen = Screen.valueOf(state.getString("screen", "HOME"));
            if (screen == Screen.VIEWER) screen = Screen.ISSUED;
            ArrayList<Uri> restored = state.getParcelableArrayList("selection");
            if (restored != null) selected.addAll(restored);
            importType = state.getString("type", TYPES[0]);
            String id = state.getString("replacing");
            if (id != null) {
                try { replacing = store.read(id); } catch (Exception ignored) {}
            }
        }
        show(screen);
        if (state != null && importName != null) importName.setText(state.getString("name", ""));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("screen", screen.name());
        state.putString("type", importType);
        state.putParcelableArrayList("selection", selected);
        if (importName != null) state.putString("name", importName.getText().toString());
        if (replacing != null) state.putString("replacing", replacing.id());
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (saving) return;
        switch (screen) {
            case VIEWER, PROFILE -> returnToMain();
            case IMPORT -> show(Screen.ISSUED);
            case SEARCH, ISSUED, MENU -> show(Screen.HOME);
            case HOME -> super.onBackPressed();
        }
    }

    private void show(Screen next) {
        screen = next;
        renderRequest++;
        importName = null;
        results = null;
        root = column();
        root.setBackgroundColor(SURFACE);
        root.setFocusableInTouchMode(true);
        setContentView(root);
        getWindow().setStatusBarColor(next == Screen.VIEWER || next == Screen.IMPORT ? WHITE : PURPLE);
        getWindow().getDecorView().setSystemUiVisibility(next == Screen.VIEWER || next == Screen.IMPORT
                ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
        getWindow().setNavigationBarColor(WHITE);
        switch (next) {
            case HOME -> home();
            case ISSUED -> listScreen(false);
            case SEARCH -> listScreen(true);
            case MENU -> menu();
            case PROFILE -> profile();
            case IMPORT -> importScreen("");
            case VIEWER -> viewer();
        }
        if (next == Screen.HOME || next == Screen.ISSUED || next == Screen.SEARCH || next == Screen.MENU) {
            bottomNavigation();
        }
        root.requestFocus();
    }

    private void home() {
        FrameLayout frame = new FrameLayout(this);
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = scrollBody(frame);
        FrameLayout hero = new FrameLayout(this);
        body.addView(hero, new LinearLayout.LayoutParams(-1, -2));
        HeroBackground curve = new HeroBackground(this);
        hero.addView(curve, new FrameLayout.LayoutParams(-1, dp(294)));
        LinearLayout stack = column();
        hero.addView(stack, new FrameLayout.LayoutParams(-1, -2));
        stack.addView(brand(false), new LinearLayout.LayoutParams(-1, dp(49)));

        LinearLayout greeting = row();
        greeting.setPadding(dp(19), dp(8), dp(19), dp(10));
        TextView welcome = label("Welcome,\n" + profileName(), 25, WHITE, true);
        welcome.setLineSpacing(dp(1), 1f);
        greeting.addView(welcome, new LinearLayout.LayoutParams(0, -2, 1));
        greeting.addView(avatar(49), new LinearLayout.LayoutParams(dp(49), dp(49)));
        greeting.getChildAt(1).setOnClickListener(v -> openProfile());
        stack.addView(greeting);
        TextView intro = label("Access your ID documents and personal copies.", 14, WHITE, false);
        intro.setPadding(dp(19), dp(7), dp(24), dp(11));
        stack.addView(intro);

        LinearLayout heading = row();
        heading.setPadding(dp(15), dp(4), dp(15), dp(13));
        heading.addView(label("Issued Document", 18, WHITE, true), new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(button("See All", 12, 0xffd9d0ff, PURPLE, () -> show(Screen.ISSUED)),
                new LinearLayout.LayoutParams(dp(78), dp(38)));
        stack.addView(heading);

        HorizontalScrollView carousel = new HorizontalScrollView(this);
        carousel.setHorizontalScrollBarEnabled(false);
        carousel.setClipToPadding(false);
        carousel.setPadding(dp(18), dp(2), dp(18), dp(7));
        LinearLayout cards = row();
        carousel.addView(cards);
        int cardWidth = Math.min(272, Math.max(220, (int)(getResources().getDisplayMetrics().widthPixels /
                getResources().getDisplayMetrics().density * .69)));
        for (DocumentStore.Entry entry : documents) {
            String format = entry.pages().get(0).mime().equals("application/pdf") ? "PDF document" : "Photo document";
            addCard(cards, entry.name(), "Added manually", format, kind(entry.type()),
                    cardWidth, () -> open(entry));
        }
        addCard(cards, "Add document", "PDF or photos", "Add to Issued", "add", cardWidth, () -> beginImport(null));
        stack.addView(carousel);

        LinearLayout banner = row();
        banner.setBackground(shape(LAVENDER, 9));
        banner.setPadding(dp(14), dp(13), dp(14), dp(13));
        LinearLayout bannerCopy = column();
        bannerCopy.addView(label("Your Credentials Wallet", 16, PURPLE, true));
        bannerCopy.addView(label("All your identity cards in one place", 13, INK, false));
        TextView view = button("View All Credentials", 13, VIOLET, WHITE, () -> show(Screen.ISSUED));
        LinearLayout.LayoutParams viewParams = new LinearLayout.LayoutParams(-2, dp(37));
        viewParams.topMargin = dp(12);
        bannerCopy.addView(view, viewParams);
        banner.addView(bannerCopy, new LinearLayout.LayoutParams(0, -2, 1));
        banner.addView(new LockerIcon(this, "wallet", VIOLET), new LinearLayout.LayoutParams(dp(74), dp(74)));
        addInset(body, banner, 14, 15, 12);

        TextView utility = label("DigiLocker Utility", 18, INK, true);
        addInset(body, utility, 15, 15, 9);
        LinearLayout utilities = row();
        tile(utilities, "Authenticator", "lock", this::serviceUnavailable);
        tile(utilities, "Drive", "folder", this::driveInfo);
        tile(utilities, "Verifiable Credential", "issued", this::serviceUnavailable);
        addInset(body, utilities, 10, 0, 16);

        LinearLayout floating = brand(true);
        floating.setBackgroundColor(WHITE);
        floating.setElevation(dp(2));
        floating.setVisibility(View.GONE);
        frame.addView(floating, new FrameLayout.LayoutParams(-1, dp(49)));
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            boolean collapsed = y >= dp(49);
            floating.setVisibility(collapsed ? View.VISIBLE : View.GONE);
            getWindow().setStatusBarColor(collapsed ? WHITE : PURPLE);
            getWindow().getDecorView().setSystemUiVisibility(collapsed ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
        });
    }

    private void addCard(LinearLayout cards, String title, String subtitle, String footer,
                         String icon, int width, Runnable action) {
        LinearLayout card = column();
        card.setBackground(touch(WHITE, 13));
        card.setElevation(dp(2));
        card.setPadding(dp(12), dp(16), dp(12), dp(14));
        LinearLayout top = row();
        LockerIcon mark = new LockerIcon(this, icon, icon.equals("aadhaar") ? 0xffdf6c26 : VIOLET);
        top.addView(mark, new LinearLayout.LayoutParams(dp(56), dp(62)));
        LinearLayout copy = column();
        TextView name = label(title, 17, INK, true);
        name.setMaxLines(2);
        copy.addView(name);
        TextView detail = label(subtitle, 13, MUTED, false);
        detail.setPadding(0, dp(7), 0, 0);
        copy.addView(detail);
        top.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(top);
        card.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        TextView bottom = label(footer, 13, MUTED, false);
        bottom.setGravity(Gravity.CENTER);
        card.addView(bottom);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(width), dp(157));
        params.rightMargin = dp(15);
        cards.addView(card, params);
        card.setOnClickListener(v -> action.run());
    }

    private void listScreen(boolean searchOnly) {
        root.addView(toolbar(searchOnly ? "Search" : "Issued Documents", false, false, null));
        LinearLayout body = primaryScroll();
        EditText filter = field(searchOnly ? "Search your documents" : "Search Issued Documents");
        filter.setSingleLine(true);
        addInset(body, filter, 17, 15, 10);
        if (!searchOnly) {
            addInset(body, button("+ Add document", 15, VIOLET, WHITE, () -> beginImport(null)), 17, 0, 10, 45);
        }
        results = column();
        body.addView(results);
        showResults("");
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                showResults(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void showResults(String query) {
        if (results == null) return;
        results.removeAllViews();
        String match = query.trim().toLowerCase(Locale.ROOT);
        int hits = 0;
        for (DocumentStore.Entry entry : documents) {
            if (!(entry.name() + " " + entry.type()).toLowerCase(Locale.ROOT).contains(match)) continue;
            documentRow(entry);
            hits++;
        }
        if (hits == 0) {
            LinearLayout empty = column();
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(18), dp(26), dp(18), dp(26));
            empty.setBackground(shape(WHITE, 12));
            empty.addView(new LockerIcon(this, "issued", VIOLET), new LinearLayout.LayoutParams(dp(48), dp(48)));
            TextView message = label(match.isEmpty() ? "No documents yet" : "No matching documents", 17, INK, true);
            empty.addView(message);
            TextView hint = label(match.isEmpty() ? "Add a PDF or photos from Issued." : "Try a different name or document type.", 14, MUTED, false);
            hint.setPadding(0, dp(7), 0, 0);
            empty.addView(hint);
            addInset(results, empty, 17, 10, 12);
        }
    }

    private void documentRow(DocumentStore.Entry entry) {
        LinearLayout card = row();
        card.setBackground(touch(WHITE, 9));
        card.setPadding(dp(12), dp(7), dp(4), dp(7));
        card.addView(new LockerIcon(this, kind(entry.type()), VIOLET), new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout text = column();
        text.setPadding(dp(9), dp(4), 0, dp(4));
        text.addView(label(entry.name(), 16, INK, true));
        text.addView(label("Added manually", 13, MUTED, false));
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = button("⋮", 24, WHITE, INK, null);
        more.setContentDescription("Options for " + entry.name());
        more.setOnClickListener(v -> actions(v, entry));
        card.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.setOnClickListener(v -> open(entry));
        addInset(results, card, 17, 0, 6);
    }

    private void actions(View anchor, DocumentStore.Entry entry) {
        PopupMenu popup = new PopupMenu(this, anchor);
        for (String action : new String[]{"View", "Share", "Replace", "Remove"}) popup.getMenu().add(action);
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getTitle().toString()) {
                case "View" -> open(entry);
                case "Share" -> share(entry);
                case "Replace" -> beginImport(entry);
                case "Remove" -> confirmRemove(entry);
            }
            return true;
        });
        popup.show();
    }

    private void beginImport(DocumentStore.Entry entry) {
        selected.clear();
        replacing = entry;
        importType = entry == null ? TYPES[0] : entry.type();
        show(Screen.IMPORT);
        if (entry != null) importName.setText(entry.name());
    }

    private void importScreen(String name) {
        root.addView(toolbar(replacing == null ? "Add document" : "Replace document", true, true, () -> {
            if (!saving) show(Screen.ISSUED);
        }));
        LinearLayout body = primaryScroll();
        addInset(body, label("Document type", 15, INK, true), 18, 15, 6);
        TextView type = button(importType + "  ▾", 15, WHITE, PURPLE, null);
        type.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Document type").setItems(TYPES, (dialog, i) -> {
            importType = TYPES[i];
            type.setText(importType + "  ▾");
        }).show());
        type.setEnabled(!saving);
        addInset(body, type, 18, 0, 15, 47);
        addInset(body, label("Document name (optional)", 15, INK, true), 18, 0, 6);
        importName = field("Use the document type");
        importName.setSingleLine(true);
        importName.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        importName.setText(name);
        importName.setEnabled(!saving);
        addInset(body, importName, 18, 0, 13);
        addInset(body, button(selected.isEmpty() ? "Choose PDF or photos" : "Choose different files",
                15, LAVENDER, PURPLE, this::pick), 18, 0, 12, 47);
        if (!selected.isEmpty()) {
            addInset(body, label("Preview", 16, INK, true), 18, 0, 7);
            for (int i = 0; i < selected.size(); i++) {
                addPreview(body, i);
            }
        } else {
            addInset(body, label("Select one PDF or up to 12 JPEG or PNG images.", 14, MUTED, false), 18, 1, 17);
        }
        TextView save = button("Save to Issued", 16, VIOLET, WHITE, this::save);
        save.setEnabled(!selected.isEmpty() && !saving);
        save.setAlpha(save.isEnabled() ? 1f : .48f);
        addInset(root, save, 18, 10, 12, 48);
    }

    private void addPreview(LinearLayout body, int i) {
        Uri uri = selected.get(i);
        LinearLayout item = row();
        item.setBackground(shape(WHITE, 8));
        ImageView thumbnail = new ImageView(this);
        thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbnail.setImageResource(R.drawable.ic_locker);
        item.addView(thumbnail, new LinearLayout.LayoutParams(dp(56), dp(62)));
        TextView title = label((i + 1) + ". " + displayName(uri), 14, INK, false);
        title.setPadding(dp(9), dp(4), dp(6), dp(4));
        title.setMaxLines(2);
        item.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (i > 0 && !saving) {
            TextView up = button("↑", 21, WHITE, PURPLE, () -> {
                String name = importName.getText().toString();
                Collections.swap(selected, i, i - 1);
                show(Screen.IMPORT);
                importName.setText(name);
            });
            up.setContentDescription("Move file " + (i + 1) + " up");
            item.addView(up, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        addInset(body, item, 18, 0, 6);
        worker.execute(() -> {
            try {
                Bitmap bitmap = thumbnail(uri);
                if (bitmap != null) runOnUiThread(() -> {
                    if (thumbnail.isAttachedToWindow()) thumbnail.setImageBitmap(bitmap);
                });
            } catch (Exception ignored) {}
        });
    }

    private Bitmap thumbnail(Uri uri) throws Exception {
        String mime = getContentResolver().getType(uri);
        if ("application/pdf".equals(mime)) {
            android.os.ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(uri, "r");
            if (descriptor == null) return null;
            PdfRenderer pdf;
            try { pdf = new PdfRenderer(descriptor); }
            catch (Exception error) { descriptor.close(); throw error; }
            try (PdfRenderer renderer = pdf) {
                return renderer.getPageCount() > 0 ? renderPdf(renderer, 0, 220) : null;
            }
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, bounds);
        }
        BitmapFactory.Options opts = sampled(bounds, 220);
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(stream, null, opts);
        }
    }

    private String displayName(Uri uri) {
        String column = android.provider.OpenableColumns.DISPLAY_NAME;
        try (android.database.Cursor cursor = getContentResolver().query(uri, new String[]{column}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        } catch (Exception ignored) {}
        return "Selected file";
    }

    private void pick() {
        if (saving) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/jpeg", "image/png"})
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, PICK);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || screen != Screen.IMPORT) return;
        ArrayList<Uri> picked = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && !picked.contains(uri)) picked.add(uri);
            }
        } else if (data.getData() != null) {
            picked.add(data.getData());
        }
        if (picked.size() > DocumentStore.MAX_IMAGES) {
            toast("Choose up to " + DocumentStore.MAX_IMAGES + " photos.");
            return;
        }
        if (picked.isEmpty()) return;
        String name = importName.getText().toString();
        selected.clear();
        selected.addAll(picked);
        show(Screen.IMPORT);
        importName.setText(name);
    }

    private void save() {
        if (saving || selected.isEmpty()) return;
        saving = true;
        String name = importName.getText().toString().trim();
        String type = importType;
        String finalName = name.isEmpty() ? type : name;
        List<Uri> sources = new ArrayList<>(selected);
        DocumentStore.Entry old = replacing;
        show(Screen.IMPORT);
        importName.setText(name);
        toast("Saving document…");
        worker.execute(() -> {
            try {
                store.save(finalName, type, sources, old);
                List<DocumentStore.Entry> updated = store.list();
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    documents = updated;
                    saving = false;
                    selected.clear();
                    replacing = null;
                    show(Screen.ISSUED);
                    toast("Saved to Issued");
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    saving = false;
                    show(Screen.IMPORT);
                    importName.setText(name);
                    new AlertDialog.Builder(this).setTitle("Couldn’t save document")
                            .setMessage(error instanceof java.io.IOException ? error.getMessage() :
                                    "Check the selected files and try again.")
                            .setPositiveButton("OK", null).show();
                });
            }
        });
    }

    private void open(DocumentStore.Entry entry) {
        if (screen != Screen.VIEWER) {
            previous = screen;
            returnScroll = scroll == null ? 0 : scroll.getScrollY();
        }
        viewing = entry;
        page = 0;
        pages = 1;
        show(Screen.VIEWER);
    }

    private void viewer() {
        root.addView(toolbar(viewing.name(), true, true, this::returnToMain));
        FrameLayout area = new FrameLayout(this);
        area.setBackgroundColor(0xffeae9ef);
        area.setPadding(dp(8), dp(10), dp(8), dp(10));
        viewerImage = new ZoomImageView(this);
        viewerImage.setContentDescription("Document preview");
        area.addView(viewerImage, new FrameLayout.LayoutParams(-1, -1));
        viewerLoading = new ProgressBar(this);
        area.addView(viewerLoading, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER));
        root.addView(area, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout controls = row();
        controls.setBackgroundColor(WHITE);
        previousPage = button("‹", 24, WHITE, PURPLE, () -> setPage(page - 1));
        previousPage.setContentDescription("Previous page");
        nextPage = button("›", 24, WHITE, PURPLE, () -> setPage(page + 1));
        nextPage.setContentDescription("Next page");
        controls.addView(previousPage, new LinearLayout.LayoutParams(dp(48), dp(49)));
        pageNumber = label("Added manually", 13, MUTED, false);
        pageNumber.setGravity(Gravity.CENTER);
        controls.addView(pageNumber, new LinearLayout.LayoutParams(0, dp(49), 1));
        controls.addView(nextPage, new LinearLayout.LayoutParams(dp(48), dp(49)));
        controls.addView(button("Share", 14, WHITE, PURPLE, () -> share(viewing)), new LinearLayout.LayoutParams(dp(68), dp(49)));
        root.addView(controls);
        setPage(0);
    }

    private void setPage(int index) {
        if (index < 0 || index >= pages) return;
        page = index;
        int request = ++renderRequest;
        DocumentStore.Entry entry = viewing;
        viewerLoading.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            try {
                DocumentStore.Page item = entry.pages().get(0);
                Bitmap bitmap;
                int count;
                if (item.mime().equals("application/pdf")) {
                    try (PdfRenderer pdf = DocumentStore.openPdf(store.file(entry, item))) {
                        count = pdf.getPageCount();
                        bitmap = renderPdf(pdf, index, 1500);
                    }
                } else {
                    count = entry.pages().size();
                    File file = store.file(entry, entry.pages().get(index));
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(file.getPath(), bounds);
                    bitmap = BitmapFactory.decodeFile(file.getPath(), sampled(bounds, 2100));
                }
                if (bitmap == null) throw new java.io.IOException("Image unavailable.");
                runOnUiThread(() -> {
                    if (request != renderRequest || isDestroyed()) return;
                    pages = count;
                    viewerLoading.setVisibility(View.GONE);
                    viewerImage.setBitmap(bitmap);
                    pageNumber.setText((index + 1) + " / " + count + " · Added manually");
                    previousPage.setEnabled(index > 0);
                    nextPage.setEnabled(index + 1 < count);
                    previousPage.setAlpha(index > 0 ? 1 : .35f);
                    nextPage.setAlpha(index + 1 < count ? 1 : .35f);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (request != renderRequest || isDestroyed()) return;
                    viewerLoading.setVisibility(View.GONE);
                    toast("Couldn’t open this page.");
                });
            }
        });
    }

    private static Bitmap renderPdf(PdfRenderer pdf, int index, int max) {
        try (PdfRenderer.Page item = pdf.openPage(index)) {
            float ratio = (float) max / Math.max(item.getWidth(), item.getHeight());
            Bitmap bitmap = Bitmap.createBitmap(Math.max(1, Math.round(item.getWidth() * ratio)),
                    Math.max(1, Math.round(item.getHeight() * ratio)), Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(WHITE);
            item.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return bitmap;
        }
    }

    private static BitmapFactory.Options sampled(BitmapFactory.Options bounds, int max) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > max) {
            options.inSampleSize *= 2;
        }
        return options;
    }

    private void share(DocumentStore.Entry entry) {
        ArrayList<Uri> uris = new ArrayList<>();
        for (int i = 0; i < entry.pages().size(); i++) {
            uris.add(new Uri.Builder().scheme("content").authority(getPackageName() + ".share")
                    .appendPath(entry.id()).appendPath(Integer.toString(i)).build());
        }
        Intent intent = new Intent(uris.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        intent.setType(uris.size() == 1 ? entry.pages().get(0).mime() : "image/*");
        if (uris.size() == 1) intent.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        else intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        ClipData grant = ClipData.newUri(getContentResolver(), "Document", uris.get(0));
        for (int i = 1; i < uris.size(); i++) grant.addItem(new ClipData.Item(uris.get(i)));
        intent.setClipData(grant);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Share document"));
    }

    private void confirmRemove(DocumentStore.Entry entry) {
        new AlertDialog.Builder(this).setTitle("Remove document?")
                .setMessage("Remove “" + entry.name() + "” from this device?")
                .setNegativeButton("Cancel", null).setPositiveButton("Remove", (dialog, which) -> {
                    try {
                        store.delete(entry);
                        documents = store.list();
                        show(Screen.ISSUED);
                    } catch (Exception error) { toast("Couldn’t remove this document."); }
                }).show();
    }

    private void returnToMain() {
        show(previous);
        ScrollView target = scroll;
        if (target != null) target.post(() -> target.scrollTo(0, returnScroll));
    }

    private void bottomNavigation() {
        LinearLayout nav = row();
        nav.setPadding(dp(3), 0, dp(3), 0);
        nav.setBackgroundColor(WHITE);
        nav.setElevation(dp(4));
        tab(nav, "Home", "home", Screen.HOME);
        tab(nav, "Search", "search", Screen.SEARCH);
        tab(nav, "Issued", "issued", Screen.ISSUED);
        tab(nav, "Menu", "profile", Screen.MENU);
        TextView umang = button("UMANG", 12, 0xffef7417, WHITE, this::serviceUnavailable);
        umang.setSingleLine(true);
        umang.setPadding(dp(5), 0, dp(5), 0);
        LinearLayout.LayoutParams badge = new LinearLayout.LayoutParams(dp(64), dp(39));
        badge.leftMargin = dp(2);
        nav.addView(umang, badge);
        root.addView(nav, new LinearLayout.LayoutParams(-1, dp(55)));
    }

    private void tab(LinearLayout nav, String title, String icon, Screen destination) {
        int tint = screen == destination ? VIOLET : INK;
        LinearLayout item = column();
        item.setGravity(Gravity.CENTER);
        item.setBackground(touch(WHITE, 6));
        item.addView(new LockerIcon(this, icon, tint), new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView caption = label(title, 10, tint, true);
        caption.setGravity(Gravity.CENTER);
        item.addView(caption);
        item.setContentDescription(title);
        item.setSelected(screen == destination);
        item.setOnClickListener(v -> show(destination));
        nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void menu() {
        root.addView(toolbar("Menu", false, false, null));
        LinearLayout body = primaryScroll();
        addInset(body, button("My Profile", 16, WHITE, PURPLE, this::openProfile), 17, 14, 8, 50);
        addInset(body, button("Issued Documents", 16, WHITE, PURPLE, () -> show(Screen.ISSUED)), 17, 0, 8, 50);
        addInset(body, button("Drive", 16, WHITE, PURPLE, this::driveInfo), 17, 0, 8, 50);
        addInset(body, label("Android prototype · v0.1.0", 13, MUTED, false), 17, 10, 8);
    }

    private void openProfile() {
        previous = screen;
        returnScroll = scroll == null ? 0 : scroll.getScrollY();
        show(Screen.PROFILE);
    }

    private void profile() {
        root.addView(toolbar("My Profile", false, true, this::returnToMain));
        LinearLayout body = primaryScroll();
        FrameLayout header = new FrameLayout(this);
        header.addView(new HeroBackground(this), new FrameLayout.LayoutParams(-1, dp(125)));
        View avatar = avatar(112);
        FrameLayout.LayoutParams avatarParams = new FrameLayout.LayoutParams(dp(112), dp(112),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        avatarParams.topMargin = dp(19);
        header.addView(avatar, avatarParams);
        body.addView(header, new LinearLayout.LayoutParams(-1, dp(140)));
        TextView name = label(profileName(), 24, INK, true);
        name.setGravity(Gravity.CENTER);
        addInset(body, name, 16, 1, 8);
        TextView local = label("Local profile", 13, PURPLE, true);
        local.setGravity(Gravity.CENTER);
        addInset(body, local, 16, 0, 16);
        LinearLayout fields = column();
        fields.setBackground(shape(WHITE, 10));
        for (String field : new String[]{"Name", "DOB", "Gender", "Mobile", "Email"}) {
            LinearLayout line = row();
            line.setPadding(dp(13), dp(9), dp(13), dp(9));
            line.addView(label(field, 15, INK, true), new LinearLayout.LayoutParams(dp(107), -2));
            line.addView(label(getPreferences(MODE_PRIVATE).getString(field, "—"), 15, INK, false),
                    new LinearLayout.LayoutParams(0, -2, 1));
            fields.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        addInset(body, fields, 16, 0, 18);
        addInset(body, label("Quick Links", 15, INK, true), 16, 1, 7);
        addInset(body, button("Edit profile", 15, LAVENDER, PURPLE, this::editProfile), 16, 0, 12, 44);
    }

    private void editProfile() {
        LinearLayout editor = column();
        editor.setPadding(dp(20), dp(8), dp(20), 0);
        String[] keys = {"Name", "DOB", "Gender", "Mobile", "Email"};
        EditText[] values = new EditText[keys.length];
        for (int i = 0; i < keys.length; i++) {
            values[i] = field(keys[i]);
            values[i].setSingleLine(true);
            values[i].setText(getPreferences(MODE_PRIVATE).getString(keys[i], ""));
            editor.addView(values[i]);
        }
        new AlertDialog.Builder(this).setTitle("Edit local profile").setView(editor)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, which) -> {
                    android.content.SharedPreferences.Editor prefs = getPreferences(MODE_PRIVATE).edit();
                    for (int i = 0; i < keys.length; i++) prefs.putString(keys[i], values[i].getText().toString().trim());
                    prefs.apply();
                    show(Screen.PROFILE);
                }).show();
    }

    private String profileName() {
        String value = getPreferences(MODE_PRIVATE).getString("Name", "");
        return value.trim().isEmpty() ? "DigiLocker User" : value;
    }

    private void driveInfo() {
        new AlertDialog.Builder(this).setTitle("Drive").setMessage("Add your documents directly from Issued.")
                .setNegativeButton("Close", null).setPositiveButton("Go to Issued", (d, w) -> show(Screen.ISSUED)).show();
    }

    private void serviceUnavailable() {
        new AlertDialog.Builder(this).setTitle("Service unavailable")
                .setMessage("This Android prototype uses on-device documents.")
                .setPositiveButton("Close", null).show();
    }

    private LinearLayout brand(boolean light) {
        LinearLayout brand = row();
        brand.setPadding(dp(21), 0, dp(16), 0);
        ImageView emblem = new ImageView(this);
        emblem.setImageResource(light ? R.drawable.india_emblem_dark : R.drawable.india_emblem_white);
        emblem.setScaleType(ImageView.ScaleType.FIT_CENTER);
        brand.addView(emblem, new LinearLayout.LayoutParams(dp(13), dp(21)));
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.brand_mark_white);
        if (light) mark.setImageTintList(ColorStateList.valueOf(PURPLE));
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(23), dp(22));
        markParams.leftMargin = dp(4);
        brand.addView(mark, markParams);
        TextView name = label("DigiLocker", 18, light ? PURPLE : WHITE, true);
        name.setPadding(dp(4), 0, 0, 0);
        brand.addView(name);
        return brand;
    }

    private LinearLayout toolbar(String title, boolean light, boolean back, Runnable action) {
        LinearLayout bar = row();
        bar.setBackgroundColor(light ? WHITE : PURPLE);
        int tint = light ? INK : WHITE;
        if (back) {
            TextView arrow = button("‹", 27, light ? WHITE : PURPLE, tint, action);
            arrow.setContentDescription("Back");
            bar.addView(arrow, new LinearLayout.LayoutParams(dp(49), dp(53)));
        }
        TextView text = label(title, 19, tint, true);
        if (!back) text.setPadding(dp(18), 0, 0, 0);
        text.setMaxLines(1);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bar.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        if (screen == Screen.VIEWER) {
            View icon = avatar(35);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(35), dp(35));
            params.rightMargin = dp(15);
            bar.addView(icon, params);
        }
        bar.setMinimumHeight(dp(53));
        return bar;
    }

    private View avatar(int diameter) {
        TextView view = label(profileName().substring(0, 1).toUpperCase(Locale.ROOT), diameter / 2, PURPLE, true);
        view.setGravity(Gravity.CENTER);
        GradientDrawable oval = shape(0xffe9e1ff, diameter);
        oval.setStroke(dp(2), WHITE);
        view.setBackground(oval);
        view.setContentDescription("My Profile");
        return view;
    }

    private void tile(LinearLayout tiles, String title, String icon, Runnable action) {
        LinearLayout view = column();
        view.setPadding(dp(10), dp(9), dp(7), dp(8));
        view.setBackground(touch(0xfff0eff2, 5));
        view.setElevation(dp(1));
        view.addView(new LockerIcon(this, icon, icon.equals("folder") ? 0xffc48516 : 0xff367ba7),
                new LinearLayout.LayoutParams(dp(31), dp(31)));
        TextView text = label(title, 13, INK, false);
        text.setPadding(0, dp(6), 0, 0);
        view.addView(text);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(89), 1);
        params.setMargins(dp(4), 0, dp(4), 0);
        tiles.addView(view, params);
        view.setOnClickListener(v -> action.run());
    }

    private String kind(String type) {
        return switch (type) {
            case "Aadhaar Card" -> "aadhaar";
            case "Driving Licence", "Vehicle Registration" -> "licence";
            case "PAN Card" -> "pan";
            default -> "card";
        };
    }

    private LinearLayout primaryScroll() {
        ScrollView view = new ScrollView(this);
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        return scrollContents(view);
    }

    private LinearLayout scrollBody(FrameLayout frame) {
        ScrollView view = new ScrollView(this);
        frame.addView(view, new FrameLayout.LayoutParams(-1, -1));
        return scrollContents(view);
    }

    private LinearLayout scrollContents(ScrollView view) {
        scroll = view;
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = column();
        body.setPadding(0, 0, 0, dp(6));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        return body;
    }

    private LinearLayout column() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        return row;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView label(String value, int size, int tint, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(tint);
        text.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return text;
    }

    private TextView button(String title, int size, int background, int text, Runnable action) {
        TextView view = label(title, size, text, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(12), 0, dp(12), 0);
        view.setBackground(touch(background, 20));
        if (action != null) view.setOnClickListener(v -> action.run());
        return view;
    }

    private EditText field(String hint) {
        EditText view = new EditText(this);
        view.setTextSize(15);
        view.setTextColor(INK);
        view.setHintTextColor(MUTED);
        view.setHint(hint);
        view.setPadding(dp(12), dp(5), dp(12), dp(5));
        view.setMinHeight(dp(48));
        GradientDrawable border = shape(WHITE, 8);
        border.setStroke(dp(1), 0xffdddbe7);
        view.setBackground(border);
        return view;
    }

    private GradientDrawable shape(int tint, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(tint);
        result.setCornerRadius(dp(radius));
        return result;
    }

    private RippleDrawable touch(int tint, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x223520c6), shape(tint, radius), shape(WHITE, radius));
    }

    private void addInset(LinearLayout parent, View view, int horizontal, int top, int bottom) {
        addInset(parent, view, horizontal, top, bottom, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void addInset(LinearLayout parent, View view, int horizontal, int top, int bottom, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height < 0 ? height : dp(height));
        params.setMargins(dp(horizontal), dp(top), dp(horizontal), dp(bottom));
        parent.addView(view, params);
    }

    int dp(float value) { return Math.round(getResources().getDisplayMetrics().density * value); }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
}
