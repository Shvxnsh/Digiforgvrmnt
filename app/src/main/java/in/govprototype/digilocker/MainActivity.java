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
    private static final int PICK_PHOTO = 102;
    private static final int EXPORT_VCARD = 103;
    private static final String[] TYPES = {
            DocumentStore.AADHAAR, "Driving Licence", "PAN Card", "Passport", "Voter ID",
            "Vehicle Registration", "Marksheet", "Other"
    };

    private enum Screen { HOME, SEARCH, ISSUED, MENU, PROFILE, SETTINGS, IMPORT, VIEWER }
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArrayList<Uri> selected = new ArrayList<>();
    private List<DocumentStore.Entry> documents = Collections.emptyList();
    private Screen screen = Screen.HOME;
    private Screen previous = Screen.HOME;
    private DocumentStore store;
    private ProfilePhoto profilePhoto;
    private Bitmap portrait;
    private LinearLayout root;
    private ScrollView scroll;
    private LinearLayout results;
    private EditText importName;
    private DocumentStore.Entry replacing;
    private String importType = TYPES[0];
    private String importLastFour = "";
    private DocumentStore.Entry viewing;
    private ZoomImageView viewerImage;
    private TextView pageNumber;
    private TextView previousPage;
    private TextView nextPage;
    private int page;
    private int pages;
    private int renderRequest;
    private int returnScroll;
    private int homeCardScroll;
    private String savedSearch = "";
    private String savedIssuedSearch = "";
    private ProgressBar viewerLoading;
    private boolean saving;
    private Typeface metropolisBold;
    private Typeface metropolisSemibold;
    private Typeface metropolisRegular;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        store = new DocumentStore(this);
        profilePhoto = new ProfilePhoto(this);
        portrait = profilePhoto.read();
        metropolisBold = getResources().getFont(R.font.metropolis_bold);
        metropolisSemibold = getResources().getFont(R.font.metropolis_semi_bold);
        metropolisRegular = getResources().getFont(R.font.metropolis_regular);
        try { documents = store.list(); }
        catch (Exception error) { toast("Couldn’t load saved documents."); }
        if (state != null) {
            screen = Screen.valueOf(state.getString("screen", "HOME"));
            if (screen == Screen.VIEWER) screen = Screen.ISSUED;
            ArrayList<Uri> restored = state.getParcelableArrayList("selection");
            if (restored != null) selected.addAll(restored);
            importType = state.getString("type", TYPES[0]);
            homeCardScroll = state.getInt("homeCardScroll");
            importLastFour = state.getString("aadhaarLastFour", "");
            savedSearch = state.getString("search", "");
            savedIssuedSearch = state.getString("issuedSearch", "");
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
        state.putInt("homeCardScroll", homeCardScroll);
        state.putString("aadhaarLastFour", importLastFour);
        state.putString("search", savedSearch);
        state.putString("issuedSearch", savedIssuedSearch);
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
            case SETTINGS -> show(Screen.MENU);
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
        boolean light = next == Screen.VIEWER || next == Screen.IMPORT || next == Screen.MENU || next == Screen.SETTINGS;
        getWindow().setStatusBarColor(light ? SURFACE : PURPLE);
        getWindow().getDecorView().setSystemUiVisibility(light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
        getWindow().setNavigationBarColor(WHITE);
        switch (next) {
            case HOME -> home();
            case ISSUED -> issued();
            case SEARCH -> search();
            case MENU -> menu();
            case PROFILE -> profile();
            case SETTINGS -> settings();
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
        hero.addView(curve, new FrameLayout.LayoutParams(-1, dp(309)));
        LinearLayout stack = column();
        hero.addView(stack, new FrameLayout.LayoutParams(-1, -2));
        stack.addView(brand(false), new LinearLayout.LayoutParams(-1, dp(49)));

        LinearLayout greeting = row();
        greeting.setPadding(dp(19), dp(8), dp(19), dp(10));
        TextView welcome = referenceLabel("Welcome, " + profileName(), 24, WHITE, metropolisBold);
        welcome.setLineSpacing(dp(2), 1f);
        welcome.setPadding(0, 0, dp(8), 0);
        greeting.addView(welcome, new LinearLayout.LayoutParams(0, -2, 1));
        greeting.addView(avatar(47), new LinearLayout.LayoutParams(dp(47), dp(47)));
        greeting.getChildAt(1).setOnClickListener(v -> openProfile());
        stack.addView(greeting);
        TextView intro = label("Access your identity cards and documents in one place.", 14, WHITE, false);
        intro.setPadding(dp(19), dp(7), dp(24), dp(11));
        stack.addView(intro);

        LinearLayout heading = row();
        heading.setPadding(dp(15), dp(4), dp(15), dp(13));
        heading.addView(referenceLabel("Issued Document", 17, WHITE, metropolisBold),
                new LinearLayout.LayoutParams(0, -2, 1));
        TextView seeAll = button("See All", 12, 0xffd9d0ff, PURPLE, () -> show(Screen.ISSUED));
        seeAll.setTypeface(metropolisRegular);
        heading.addView(seeAll, new LinearLayout.LayoutParams(dp(77), dp(38)));
        stack.addView(heading);

        HorizontalScrollView carousel = new HorizontalScrollView(this);
        carousel.setHorizontalScrollBarEnabled(false);
        carousel.setClipToPadding(false);
        carousel.setPadding(dp(18), dp(2), dp(18), dp(7));
        LinearLayout cards = row();
        carousel.addView(cards);
        int cardWidth = Math.min(272, Math.max(220, (int)(getResources().getDisplayMetrics().widthPixels /
                getResources().getDisplayMetrics().density * .69)));
        List<DocumentStore.Entry> homeDocuments = new ArrayList<>(documents);
        homeDocuments.sort(java.util.Comparator.comparingInt(entry -> switch (entry.type()) {
            case DocumentStore.AADHAAR -> 0;
            case "Driving Licence" -> 1;
            case "PAN Card" -> 2;
            default -> 3;
        }));
        for (DocumentStore.Entry entry : homeDocuments) {
            String format = entry.pages().get(0).mime().equals("application/pdf") ? "PDF document" : "Photo document";
            String subtitle = isAadhaar(entry) ? maskedAadhaar(entry) : format;
            String icon = kind(entry.type());
            addCard(cards, displayTitle(entry), subtitle, issuer(entry.type()), icon,
                    cardWidth, () -> open(entry));
        }
        if (documents.isEmpty()) {
            addCard(cards, "No documents yet", "Issued Documents", "See All", "issued",
                    cardWidth, () -> show(Screen.ISSUED));
        }
        stack.addView(carousel);
        int previousCardScroll = homeCardScroll;
        carousel.setOnScrollChangeListener((v, x, y, oldX, oldY) -> homeCardScroll = x);
        if (previousCardScroll != 0) carousel.post(() -> carousel.scrollTo(previousCardScroll, 0));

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
        HorizontalScrollView banners = horizontal();
        LinearLayout bannerRow = row();
        banners.addView(bannerRow);
        int panelWidth = Math.min(550, Math.max(250, getResources().getConfiguration().screenWidthDp - 38));
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(dp(panelWidth), dp(135));
        bannerParams.rightMargin = dp(12);
        bannerRow.addView(banner, bannerParams);
        LinearLayout access = column();
        access.setBackground(outline(WHITE, 10));
        access.setPadding(dp(14), dp(13), dp(12), dp(12));
        access.addView(label("Access UMANG in DigiLocker", 16, 0xff244b85, true));
        access.addView(label("Your one-stop destination for all Government services.", 13, INK, false));
        LinearLayout.LayoutParams accessButton = new LinearLayout.LayoutParams(-2, dp(36));
        accessButton.topMargin = dp(10);
        access.addView(button("Access UMANG", 13, 0xffed791e, WHITE, this::serviceUnavailable), accessButton);
        bannerRow.addView(access, new LinearLayout.LayoutParams(dp(panelWidth), dp(135)));
        addInset(body, banners, 15, 17, 12);

        TextView utility = referenceLabel("DigiLocker Utility", 17, INK, metropolisBold);
        addInset(body, utility, 15, 15, 9);
        utilityRow(body, new String[]{"Authenticator", "Drive", "Verifiable Credential"}, new String[]{"lock", "folder", "card"});
        utilityRow(body, new String[]{"Govt. Employee", "Nominee", "My Consent"}, new String[]{"emblem", "nominee", "consent"});
        utilityRow(body, new String[]{"My Activity", "Scan QR", "UMANG"}, new String[]{"activity", "qr", "phone"});
        utilityRow(body, new String[]{"ABHA"}, new String[]{"abha"});
        section(body, "Document you might need");
        LinearLayout suggestions = row();
        for (String suggestion : new String[]{"Employees Provident Fund", "Ministry of Road Transport", "Food and Public Distribution"}) {
            TextView link = button(suggestion, 12, WHITE, INK, () -> show(Screen.SEARCH));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(72), 1);
            params.setMargins(dp(4), 0, dp(4), 0);
            suggestions.addView(link, params);
        }
        addInset(body, suggestions, 12, 0, 12);
        section(body, "New in DigiLocker");

        LinearLayout floating = brand(false);
        floating.setBackgroundColor(PURPLE);
        floating.setElevation(dp(2));
        floating.setVisibility(View.GONE);
        frame.addView(floating, new FrameLayout.LayoutParams(-1, dp(49)));
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            boolean collapsed = y >= dp(49);
            floating.setVisibility(collapsed ? View.VISIBLE : View.GONE);
        });
    }

    private void addCard(LinearLayout cards, String title, String subtitle, String footer,
                         String icon, int width, Runnable action) {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(touch(WHITE, 9));
        card.setElevation(dp(2));
        card.setClipToOutline(true);
        card.setMinimumHeight(dp(164));
        int accent = VIOLET;
        if (!icon.equals("issued")) {
            View watermark = graphic(icon, accent);
            watermark.setAlpha(.10f);
            watermark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams faded = new FrameLayout.LayoutParams(dp(98), dp(82),
                    Gravity.BOTTOM | Gravity.END);
            faded.rightMargin = dp(4);
            faded.bottomMargin = dp(4);
            card.addView(watermark, faded);
        }
        LinearLayout body = column();
        body.setPadding(dp(16), dp(15), dp(14), dp(17));
        card.addView(body, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout top = row();
        View mark = graphic(icon, accent);
        top.addView(mark, new LinearLayout.LayoutParams(dp(66), dp(63)));
        LinearLayout copy = column();
        copy.setPadding(dp(12), 0, 0, 0);
        TextView name = referenceLabel(title, 16, INK, metropolisSemibold);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(name);
        TextView detail = referenceLabel(subtitle, 13, MUTED, metropolisRegular);
        detail.setPadding(0, dp(10), 0, 0);
        copy.addView(detail);
        top.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(top);
        TextView bottom = referenceLabel(footer, 12, MUTED, metropolisRegular);
        bottom.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(-1, -2);
        footerParams.topMargin = dp(24);
        body.addView(bottom, footerParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(width), -2);
        params.rightMargin = dp(19);
        cards.addView(card, params);
        card.setOnClickListener(v -> action.run());
    }

    private void issued() {
        root.addView(toolbar("Issued Documents", false, false, null));
        LinearLayout body = primaryScroll();
        EditText filter = field("Search Issued Documents");
        filter.setSingleLine(true);
        addInset(body, filter, 17, 15, 10);
        addInset(body, button("+ Add document", 15, VIOLET, WHITE, () -> beginImport(null)), 17, 0, 10, 45);
        results = column();
        body.addView(results);
        filter.setText(savedIssuedSearch);
        showResults(savedIssuedSearch);
        watchSearch(filter, () -> {
            savedIssuedSearch = filter.getText().toString();
            showResults(savedIssuedSearch);
        });
    }

    private void search() {
        LinearLayout body = primaryScroll();
        FrameLayout header = new FrameLayout(this);
        header.addView(new HeroBackground(this), new FrameLayout.LayoutParams(-1, dp(220)));
        LinearLayout content = column();
        header.addView(content, new FrameLayout.LayoutParams(-1, -2));
        content.addView(brand(false), new LinearLayout.LayoutParams(-1, dp(51)));
        addInset(content, label("Find your documents\nin DigiLocker", 27, WHITE, true), 20, 14, 18);
        EditText field = field("Search for documents");
        field.setSingleLine();
        field.setPadding(dp(23), 0, dp(20), 0);
        field.setBackground(shape(WHITE, 28));
        field.setElevation(dp(6));
        addInset(content, field, 19, 3, 14, 53);
        body.addView(header);
        LinearLayout browse = column();
        body.addView(browse);
        HorizontalScrollView tags = horizontal();
        LinearLayout tagsRow = row();
        tags.addView(tagsRow);
        for (String type : new String[]{"PAN Card", "UAN Card", "Aadhaar Card", "Driving Licence"}) {
            TextView chip = button(type, 13, SURFACE, INK, () -> field.setText(type));
            chip.setBackground(outline(SURFACE, 24));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(39));
            params.rightMargin = dp(7);
            tagsRow.addView(chip, params);
        }
        addInset(browse, tags, 12, 6, 8);
        section(browse, "Most Popular Documents");
        browseCards(browse, field, new String[]{"PAN Card", "UAN Card", "Aadhaar Card"});
        section(browse, "New Added Documents");
        browseCards(browse, field, new String[]{"Degree / Diploma Marksheet", "Vehicle Registration"});
        section(browse, "States");
        browseCards(browse, field, new String[]{"Andaman and Nicobar", "Arunachal Pradesh", "Assam", "Bihar"});
        results = column();
        body.addView(results);
        results.setVisibility(View.GONE);
        Runnable update = () -> {
            savedSearch = field.getText().toString();
            String query = field.getText().toString().trim();
            browse.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
            results.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
            if (!query.isEmpty()) showResults(query);
        };
        field.setText(savedSearch);
        update.run();
        watchSearch(field, update);
    }

    private void watchSearch(EditText filter, Runnable update) {
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                update.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void showResults(String query) {
        if (results == null) return;
        results.removeAllViews();
        String match = normalizeSearch(query);
        int hits = 0;
        for (DocumentStore.Entry entry : documents) {
            if (!normalizeSearch(displayTitle(entry) + " " + entry.name() + " " + entry.type()).contains(match)) continue;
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

    private static String normalizeSearch(String value) {
        return value.trim().toLowerCase(Locale.ROOT).replace("aadhar", "aadhaar").replace("license", "licence");
    }

    private void documentRow(DocumentStore.Entry entry) {
        LinearLayout card = row();
        card.setBackground(touch(WHITE, 9));
        card.setPadding(dp(12), dp(7), dp(4), dp(7));
        String icon = kind(entry.type());
        card.addView(graphic(icon, VIOLET),
                new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout text = column();
        text.setPadding(dp(9), dp(4), 0, dp(4));
        text.addView(label(displayTitle(entry), 16, INK, true));
        text.addView(label(issuer(entry.type()), 13, MUTED, false));
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = button("⋮", 24, WHITE, INK, null);
        more.setContentDescription("Options for " + displayTitle(entry));
        more.setOnClickListener(v -> actions(v, entry));
        card.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.setOnClickListener(v -> open(entry));
        addInset(results, card, 17, 0, 6);
    }

    private void actions(View anchor, DocumentStore.Entry entry) {
        PopupMenu popup = new PopupMenu(this, anchor);
        for (String action : new String[]{"View", "Share", "Details", "Replace", "Remove"}) popup.getMenu().add(action);
        if (screen == Screen.ISSUED && isAadhaar(entry)) popup.getMenu().add("Edit Aadhaar number");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getTitle().toString()) {
                case "View" -> open(entry);
                case "Share" -> share(entry);
                case "Details" -> new AlertDialog.Builder(this).setTitle(entry.name())
                        .setMessage("Type: " + entry.type() + "\nSource: Imported file")
                        .setPositiveButton("Close", null).show();
                case "Replace" -> beginImport(entry);
                case "Remove" -> confirmRemove(entry);
                case "Edit Aadhaar number" -> editAadhaarNumber(entry);
            }
            return true;
        });
        popup.show();
    }

    private void beginImport(DocumentStore.Entry entry) {
        selected.clear();
        replacing = entry;
        importType = entry == null ? TYPES[0] : entry.type();
        importLastFour = entry == null ? "" : entry.aadhaarLastFour();
        show(Screen.IMPORT);
        if (entry != null) importName.setText(entry.name());
    }

    private void editAadhaarNumber(DocumentStore.Entry entry) {
        if (saving) return;
        LinearLayout body = column();
        addInset(body, label("Enter the last four digits printed on the card.", 14, MUTED, false), 22, 8, 10);
        EditText digits = aadhaarField(entry.aadhaarLastFour());
        addInset(body, digits, 22, 0, 12);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Edit Aadhaar number").setView(body)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = digits.getText().toString();
            if (!value.isEmpty() && !value.matches("[0-9]{4}")) {
                digits.setError("Enter four digits or leave blank to remove the number.");
                return;
            }
            int position = scroll == null ? 0 : scroll.getScrollY();
            dialog.dismiss();
            saving = true;
            worker.execute(() -> {
                try {
                    store.updateAadhaarLastFour(entry.id(), value);
                    List<DocumentStore.Entry> updated = store.list();
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        saving = false;
                        documents = updated;
                        if (screen == Screen.ISSUED) {
                            show(Screen.ISSUED);
                            ScrollView list = scroll;
                            list.post(() -> list.scrollTo(0, position));
                        }
                        toast(value.isEmpty() ? "Number removed" : "Number updated");
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        saving = false;
                        toast("Couldn’t update the Aadhaar number.");
                    });
                }
            });
        }));
        dialog.show();
    }

    private EditText aadhaarField(String value) {
        EditText digits = field("Last four digits");
        digits.setSingleLine(true);
        digits.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        digits.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789"));
        digits.setFilters(new android.text.InputFilter[]{(source, start, end, dest, from, to) ->
                dest.length() - (to - from) + (end - start) > 4 ? dest.subSequence(from, to) : null});
        digits.setText(value);
        return digits;
    }

    private static boolean isAadhaar(DocumentStore.Entry entry) {
        return DocumentStore.AADHAAR.equals(entry.type());
    }

    private static String displayTitle(DocumentStore.Entry entry) {
        if (isAadhaar(entry) && entry.name().equalsIgnoreCase("Aadhar Card")) return DocumentStore.AADHAAR;
        if (entry.type().equals("PAN Card") && entry.name().equalsIgnoreCase("PAN Card")) {
            return "PAN Verification Record";
        }
        if (entry.type().equals("Driving Licence") && entry.name().equalsIgnoreCase("Driving Licence")) {
            return "Driving License";
        }
        return entry.name();
    }

    private static String maskedAadhaar(DocumentStore.Entry entry) {
        return "xxxxxxxx" + (entry.aadhaarLastFour().isEmpty() ? "xxxx" : entry.aadhaarLastFour());
    }

    private void importScreen(String name) {
        root.addView(toolbar(replacing == null ? "Add document" : "Replace document", true, true, () -> {
            if (!saving) show(Screen.ISSUED);
        }));
        LinearLayout body = primaryScroll();
        addInset(body, label("Document type", 15, INK, true), 18, 15, 6);
        TextView type = button(importType + "  ▾", 15, WHITE, PURPLE, null);
        type.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Document type").setItems(TYPES, (dialog, i) -> {
            String inputName = importName.getText().toString();
            importType = TYPES[i];
            show(Screen.IMPORT);
            importName.setText(inputName);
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
        if (DocumentStore.AADHAAR.equals(importType)) {
            addInset(body, label("Aadhaar number (optional)", 15, INK, true), 18, 0, 6);
            EditText digits = aadhaarField(importLastFour);
            digits.setEnabled(!saving);
            addInset(body, digits, 18, 0, 13);
            watchSearch(digits, () -> importLastFour = digits.getText().toString());
        }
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
        if (result == RESULT_OK && data != null && data.getData() != null) {
            if (request == PICK_PHOTO) {
                savePhoto(data.getData());
                return;
            }
            if (request == EXPORT_VCARD) {
                exportVCard(data.getData());
                return;
            }
        }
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
        String lastFour = DocumentStore.AADHAAR.equals(importType) ? importLastFour : "";
        if (!lastFour.isEmpty() && !lastFour.matches("[0-9]{4}")) {
            toast("Enter all four digits or leave the field blank.");
            return;
        }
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
                store.save(finalName, type, lastFour, sources, old);
                List<DocumentStore.Entry> updated = store.list();
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    documents = updated;
                    savedIssuedSearch = "";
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
        View focused = getCurrentFocus();
        if (focused instanceof EditText) {
            android.view.inputmethod.InputMethodManager keyboard =
                    getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
        viewing = entry;
        page = 0;
        pages = 1;
        show(Screen.VIEWER);
    }

    private void viewer() {
        root.addView(toolbar(displayTitle(viewing), true, true, this::returnToMain));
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
        pageNumber = label("", 13, MUTED, false);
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
                    pageNumber.setText((index + 1) + " / " + count);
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
        item.addView(graphic(icon, tint), new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView caption = label(title, 10, tint, true);
        caption.setGravity(Gravity.CENTER);
        item.addView(caption);
        item.setContentDescription(title);
        item.setSelected(screen == destination);
        item.setOnClickListener(v -> show(destination));
        nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void menu() {
        LinearLayout body = primaryScroll();
        LinearLayout account = row();
        account.setPadding(dp(9), dp(7), dp(11), dp(7));
        account.setBackground(outline(WHITE, 12));
        account.addView(avatar(53, 8), new LinearLayout.LayoutParams(dp(53), dp(61)));
        TextView name = label(profileName(), 17, INK, true);
        name.setPadding(dp(11), 0, 0, 0);
        account.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        account.addView(label("›", 23, MUTED, false));
        account.setContentDescription("My Profile");
        account.setOnClickListener(v -> openProfile());
        addInset(body, account, 16, 23, 15, 76);
        menuGroup(body, new String[]{"Drive", "My Account", "Nominee", "Settings"},
                new String[]{"folder", "profile", "nominee", "settings"},
                new Runnable[]{this::driveInfo, this::openProfile, this::serviceUnavailable, () -> show(Screen.SETTINGS)});
        menuGroup(body, new String[]{"Scan QR", "My Activity"}, new String[]{"qr", "activity"},
                new Runnable[]{this::serviceUnavailable, this::serviceUnavailable});
        menuGroup(body, new String[]{"Need Help", "About"}, new String[]{"info", "info"},
                new Runnable[]{this::serviceUnavailable, this::about});
        menuGroup(body, new String[]{"Switch Account", "Logout"}, new String[]{"switch", "logout"},
                new Runnable[]{this::serviceUnavailable, this::serviceUnavailable});
        TextView version = label("APP VERSION : " + appVersion(), 13, INK, false);
        version.setGravity(Gravity.CENTER);
        addInset(body, version, 16, 0, 10);
    }

    private void menuGroup(LinearLayout body, String[] titles, String[] icons, Runnable[] actions) {
        LinearLayout group = column();
        group.setBackground(outline(WHITE, 12));
        group.setPadding(dp(17), 0, dp(17), 0);
        for (int i = 0; i < titles.length; i++) {
            if (i > 0) divider(group);
            LinearLayout item = row();
            int tint = titles[i].equals("Logout") ? 0xffd51e24 : PURPLE;
            item.addView(graphic(icons[i], tint), new LinearLayout.LayoutParams(dp(23), dp(23)));
            TextView title = label(titles[i], 16, titles[i].equals("Logout") ? tint : INK, false);
            title.setPadding(dp(16), 0, 0, 0);
            item.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            Runnable action = actions[i];
            item.setOnClickListener(v -> action.run());
            group.addView(item, new LinearLayout.LayoutParams(-1, dp(54)));
        }
        addInset(body, group, 16, 0, 14);
    }

    private void openProfile() {
        previous = screen;
        returnScroll = scroll == null ? 0 : scroll.getScrollY();
        show(Screen.PROFILE);
    }

    private void profile() {
        FrameLayout navigation = new FrameLayout(this);
        navigation.setBackgroundColor(PURPLE);
        TextView title = label("My Profile", 19, WHITE, true);
        title.setGravity(Gravity.CENTER);
        navigation.addView(title, new FrameLayout.LayoutParams(-1, -1));
        TextView back = button("‹", 30, PURPLE, WHITE, this::returnToMain);
        back.setContentDescription("Back");
        navigation.addView(back, new FrameLayout.LayoutParams(dp(55), -1, Gravity.START));
        LinearLayout right = row();
        right.addView(profileAction("refresh", "Refresh profile", () -> {
            portrait = profilePhoto.read();
            show(Screen.PROFILE);
        }), new LinearLayout.LayoutParams(dp(43), -1));
        right.addView(profileAction("share", "Export contact", this::chooseVCardLocation),
                new LinearLayout.LayoutParams(dp(43), -1));
        navigation.addView(right, new FrameLayout.LayoutParams(-2, -1, Gravity.END));
        root.addView(navigation, new LinearLayout.LayoutParams(-1, dp(53)));
        LinearLayout body = primaryScroll();
        FrameLayout header = new FrameLayout(this);
        header.addView(new HeroBackground(this), new FrameLayout.LayoutParams(-1, dp(157)));
        View avatar = avatar(156);
        FrameLayout.LayoutParams avatarParams = new FrameLayout.LayoutParams(dp(156), dp(156),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        avatarParams.topMargin = dp(34);
        header.addView(avatar, avatarParams);
        body.addView(header, new LinearLayout.LayoutParams(-1, dp(198)));
        TextView name = label(profileName(), 24, INK, true);
        name.setGravity(Gravity.CENTER);
        addInset(body, name, 16, 1, 10);
        TextView verification = label("✓  Verified", 12, WHITE, false);
        verification.setGravity(Gravity.CENTER);
        verification.setPadding(dp(10), 0, dp(10), 0);
        verification.setBackground(shape(0xff2da45c, 14));
        verification.setContentDescription("Verified");
        LinearLayout.LayoutParams badge = new LinearLayout.LayoutParams(-2, dp(23));
        badge.gravity = Gravity.CENTER_HORIZONTAL;
        badge.bottomMargin = dp(10);
        body.addView(verification, badge);
        TextView vcard = button("Generate vCard   ▦", 16, 0xffdaf5fc, INK, this::chooseVCardLocation);
        LinearLayout.LayoutParams vcardParams = new LinearLayout.LayoutParams(-2, dp(40));
        vcardParams.gravity = Gravity.CENTER_HORIZONTAL;
        vcardParams.bottomMargin = dp(28);
        body.addView(vcard, vcardParams);
        LinearLayout fields = column();
        fields.setBackground(shape(WHITE, 10));
        fields.setPadding(dp(16), 0, 0, 0);
        String[] keys = {"DOB", "Gender", "Mobile", "Email"};
        for (int i = 0; i < keys.length; i++) {
            if (i > 0) divider(fields);
            String field = keys[i];
            LinearLayout line = row();
            line.setPadding(dp(8), dp(10), dp(18), dp(10));
            line.addView(label(field, 16, INK, true), new LinearLayout.LayoutParams(dp(89), -2));
            String value = getPreferences(MODE_PRIVATE).getString(field, "").trim();
            line.addView(label(value.isEmpty() ? "—" : value, 16, INK, false),
                    new LinearLayout.LayoutParams(0, -2, 1));
            line.setMinimumHeight(dp(58));
            fields.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        addInset(body, fields, 16, 0, 18);
        addInset(body, label("Quick Links", 17, INK, true), 16, 1, 14);
        HorizontalScrollView links = horizontal();
        LinearLayout linksRow = row();
        links.addView(linksRow);
        for (String text : new String[]{"My Account", "Nominee", "My Activity"}) {
            TextView link = button(text, 13, SURFACE, MUTED, text.equals("My Account")
                    ? () -> show(Screen.MENU) : this::serviceUnavailable);
            link.setBackground(outline(SURFACE, 25));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(40));
            params.rightMargin = dp(9);
            linksRow.addView(link, params);
        }
        addInset(body, links, 16, 0, 16);
    }

    private View profileAction(String icon, String description, Runnable action) {
        FrameLayout panel = new FrameLayout(this);
        panel.addView(new LockerIcon(this, icon, WHITE), new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER));
        panel.setContentDescription(description);
        panel.setOnClickListener(v -> action.run());
        return panel;
    }

    private void settings() {
        root.addView(toolbar("Settings", true, true, () -> show(Screen.MENU)));
        LinearLayout body = primaryScroll();
        View photo = avatar(92);
        LinearLayout.LayoutParams photoParams = new LinearLayout.LayoutParams(dp(92), dp(92));
        photoParams.gravity = Gravity.CENTER_HORIZONTAL;
        photoParams.setMargins(0, dp(18), 0, dp(16));
        body.addView(photo, photoParams);
        menuGroup(body, new String[]{portrait == null ? "Choose profile photo" : "Change profile photo", "Edit profile"},
                new String[]{"card", "profile"}, new Runnable[]{this::pickPhoto, this::editProfile});
        if (portrait != null) {
            menuGroup(body, new String[]{"Remove photo"}, new String[]{"profile"}, new Runnable[]{() ->
                new AlertDialog.Builder(this).setTitle("Remove profile photo?")
                        .setNegativeButton("Cancel", null).setPositiveButton("Remove", (d, w) -> {
                            profilePhoto.remove();
                            portrait = null;
                            show(Screen.SETTINGS);
                        }).show()});
        }
        menuGroup(body, new String[]{"About"}, new String[]{"info"}, new Runnable[]{this::about});
    }

    private void about() {
        new AlertDialog.Builder(this).setTitle("DigiLocker Beta")
                .setMessage("Android demonstration build · v" + appVersion() + "\n\nThe profile badge is a demonstration of the interface. Identity and document verification require a live issuer connection.")
                .setPositiveButton("Close", null).show();
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException error) {
            throw new IllegalStateException("App package is unavailable", error);
        }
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
        ScrollView form = new ScrollView(this);
        form.addView(editor);
        new AlertDialog.Builder(this).setTitle("Edit profile").setView(form)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, which) -> {
                    android.content.SharedPreferences.Editor prefs = getPreferences(MODE_PRIVATE).edit();
                    for (int i = 0; i < keys.length; i++) prefs.putString(keys[i], values[i].getText().toString().trim());
                    prefs.apply();
                    show(Screen.SETTINGS);
                }).show();
    }

    private void pickPhoto() {
        if (saving) return;
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*");
        startActivityForResult(picker, PICK_PHOTO);
    }

    private void savePhoto(Uri uri) {
        saving = true;
        worker.execute(() -> {
            try {
                Bitmap photo = profilePhoto.save(uri);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    saving = false;
                    portrait = photo;
                    show(Screen.SETTINGS);
                    toast("Profile photo updated");
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    saving = false;
                    toast("Couldn’t read that photo. Try another image.");
                });
            }
        });
    }

    private void chooseVCardLocation() {
        if (getPreferences(MODE_PRIVATE).getString("Name", "").trim().isEmpty()) {
            toast("Add your name in Settings first");
            return;
        }
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/x-vcard").putExtra(Intent.EXTRA_TITLE, "contact.vcf");
        startActivityForResult(create, EXPORT_VCARD);
    }

    private void exportVCard(Uri uri) {
        android.content.SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        String name = vcardText(prefs.getString("Name", ""));
        String phone = vcardText(prefs.getString("Mobile", ""));
        String email = vcardText(prefs.getString("Email", ""));
        String card = "BEGIN:VCARD\r\nVERSION:3.0\r\nN:" + name + ";;;;\r\nFN:" + name + "\r\n"
                + (phone.isEmpty() ? "" : "TEL;TYPE=CELL:" + phone + "\r\n")
                + (email.isEmpty() ? "" : "EMAIL:" + email + "\r\n") + "END:VCARD\r\n";
        try (java.io.OutputStream output = getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new java.io.IOException("File unavailable");
            output.write(card.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            toast("vCard saved");
        } catch (java.io.IOException error) {
            toast("Couldn’t save the vCard");
        }
    }

    private static String vcardText(String value) {
        return value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n");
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
        return avatar(diameter, diameter);
    }

    private View avatar(int diameter, int corner) {
        if (portrait != null) {
            FrameLayout frame = new FrameLayout(this);
            frame.setBackground(shape(WHITE, corner));
            frame.setClipToOutline(true);
            int ring = dp(diameter > 100 ? 8 : 2);
            frame.setPadding(ring, ring, ring, ring);
            ImageView image = new ImageView(this);
            image.setImageBitmap(portrait);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(shape(WHITE, corner));
            image.setClipToOutline(true);
            frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
            frame.setContentDescription("My Profile");
            return frame;
        }
        TextView view = label(profileName().substring(0, 1).toUpperCase(Locale.ROOT), diameter / 2, PURPLE, true);
        view.setGravity(Gravity.CENTER);
        GradientDrawable oval = shape(0xffe9e1ff, corner);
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
        view.addView(graphic(icon, 0xff367ba7),
                new LinearLayout.LayoutParams(dp(31), dp(31)));
        view.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        TextView text = label(title, 13, INK, false);
        text.setPadding(0, dp(6), 0, 0);
        view.addView(text);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(89), 1);
        params.setMargins(dp(4), 0, dp(4), 0);
        tiles.addView(view, params);
        view.setOnClickListener(v -> action.run());
    }

    private void utilityRow(LinearLayout body, String[] labels, String[] icons) {
        LinearLayout tiles = row();
        for (int i = 0; i < labels.length; i++) {
            tile(tiles, labels[i], icons[i].equals("folder") ? "drive_art" : icons[i],
                    labels[i].equals("Drive") ? this::driveInfo : this::serviceUnavailable);
        }
        for (int i = labels.length; i < 3; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(89), 1);
            params.setMargins(dp(4), 0, dp(4), 0);
            tiles.addView(new View(this), params);
        }
        addInset(body, tiles, 10, 0, 13);
    }

    private void browseCards(LinearLayout body, EditText filter, String[] titles) {
        HorizontalScrollView scroller = horizontal();
        LinearLayout cards = row();
        scroller.addView(cards);
        for (int i = 0; i < titles.length; i++) {
            String title = titles[i];
            LinearLayout card = row();
            card.setBackground(outline(i % 2 == 0 ? WHITE : LAVENDER, 10));
            card.setPadding(dp(11), dp(8), dp(9), dp(8));
            card.addView(graphic(kind(title), VIOLET), new LinearLayout.LayoutParams(dp(34), dp(36)));
            TextView text = label(title, 14, PURPLE, true);
            text.setPadding(dp(7), 0, 0, 0);
            card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
            card.setOnClickListener(v -> filter.setText(title));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(157), dp(88));
            params.rightMargin = dp(10);
            cards.addView(card, params);
        }
        addInset(body, scroller, 14, 0, 9);
    }

    private void section(LinearLayout body, String title) {
        addInset(body, label(title, 18, INK, true), 15, 12, 11);
    }

    private HorizontalScrollView horizontal() {
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        return scroller;
    }

    private void divider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(0xffdedce2);
        parent.addView(line, new LinearLayout.LayoutParams(-1, 1));
    }

    private GradientDrawable outline(int fill, int radius) {
        GradientDrawable background = shape(fill, radius);
        background.setStroke(dp(1), 0xffd9d6de);
        return background;
    }

    private View graphic(String name, int tint) {
        int resource = switch (name) {
            case "identity" -> R.drawable.issuer_aadhaar;
            case "pan" -> R.drawable.issuer_income_tax;
            case "licence" -> R.drawable.issuer_maharashtra_transport;
            case "home" -> R.drawable.ref_home;
            case "search" -> R.drawable.ref_search;
            case "issued" -> R.drawable.ref_issued;
            case "profile" -> screen == Screen.MENU || screen == Screen.SETTINGS
                    ? R.drawable.ref_menu_account : R.drawable.ref_account;
            case "folder" -> R.drawable.ref_menu_drive;
            case "settings" -> R.drawable.ref_menu_settings;
            case "qr" -> R.drawable.ref_menu_qr;
            case "info" -> R.drawable.ref_menu_help;
            case "consent" -> R.drawable.ref_consent;
            case "emblem" -> R.drawable.india_emblem_dark;
            case "abha" -> R.drawable.ref_abha;
            case "nominee" -> R.drawable.ref_nominee;
            case "activity" -> R.drawable.ref_activity;
            case "drive_art" -> R.drawable.ref_drive;
            default -> 0;
        };
        if (resource == 0) return new LockerIcon(this, name, tint);
        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImageResource(resource);
        if (resource == R.drawable.ref_home || resource == R.drawable.ref_account ||
                resource == R.drawable.ref_search || resource == R.drawable.ref_issued ||
                resource == R.drawable.ref_menu_account || resource == R.drawable.ref_menu_drive ||
                resource == R.drawable.ref_menu_settings || resource == R.drawable.ref_menu_qr ||
                resource == R.drawable.ref_menu_help) {
            icon.setImageTintList(ColorStateList.valueOf(tint));
        }
        return icon;
    }

    private static String issuer(String type) {
        return switch (type) {
            case "Aadhaar Card" -> "Unique Identification Authority of India (UIDAI)";
            case "Driving Licence" -> "Motor Vehicle Department, Maharashtra";
            case "Vehicle Registration" -> "Motor Vehicles Department";
            case "PAN Card" -> "Income Tax Department";
            case "Passport" -> "Ministry of External Affairs";
            case "Voter ID" -> "Election Commission of India";
            default -> type;
        };
    }

    private String kind(String type) {
        return switch (type) {
            case "Aadhaar Card" -> "identity";
            case "Driving Licence", "Driving License" -> "licence";
            case "PAN Card", "PAN Verification Record" -> "pan";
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

    private TextView referenceLabel(String value, int size, int tint, Typeface font) {
        TextView text = label(value, size, tint, false);
        text.setTypeface(font);
        text.setIncludeFontPadding(false);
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
