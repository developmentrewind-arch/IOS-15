package id.pribadi.iphone15launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.Locale;

public class FakeGpsConfigActivity extends Activity implements FakeGpsManager.StatusListener {

    private final Typeface fontMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface fontBold = Typeface.create("sans-serif-medium", Typeface.BOLD);

    private TextView statusBadge;
    private TextView toggleButton;
    private TextView favoriteToggleBtn;
    private TextView warningText;
    private EditText searchInput;
    private TextView searchBtn;
    private TextView searchStatusText;
    private LinearLayout searchResultsContainer;
    private LinearLayout favoritesContainer;
    private LinearLayout historyContainer;
    private TextView historyClearBtn;
    private EditText latInput;
    private EditText lngInput;
    private String selectedLabel;
    private LocationSearchHelper searchHelper;

    private int dp(int val) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        searchHelper = new LocationSearchHelper(this);

        selectedLabel = FakeGpsManager.getSavedLabel(this);
        double curLat = FakeGpsManager.getSavedLat(this);
        double curLng = FakeGpsManager.getSavedLng(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setClickable(true);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xF2111827);
        cardBg.setCornerRadius(dp(26));
        cardBg.setStroke(dp(1), 0x33FFFFFF);
        card.setBackground(cardBg);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setTypeface(fontBold);
        title.setText("Pengaturan Fake GPS");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        statusBadge = new TextView(this);
        statusBadge.setTypeface(fontBold);
        statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        statusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        header.addView(statusBadge);
        card.addView(header);

        TextView subtitle = new TextView(this);
        subtitle.setText("Aktifkan lokasi simulasi dari sini atau langsung dari tombol melayang Aksesibilitas.");
        subtitle.setTextColor(0xB3FFFFFF);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(6);
        subLp.bottomMargin = dp(14);
        card.addView(subtitle, subLp);

        // Big ON/OFF Toggle
        toggleButton = new TextView(this);
        toggleButton.setTypeface(fontBold);
        toggleButton.setTextColor(Color.WHITE);
        toggleButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        toggleButton.setGravity(Gravity.CENTER);
        toggleButton.setMinimumHeight(dp(48));
        toggleButton.setPadding(dp(16), dp(12), dp(16), dp(12));
        toggleButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (FakeGpsManager.isEnabled(FakeGpsConfigActivity.this)) {
                    FakeGpsManager.stop(FakeGpsConfigActivity.this);
                    warningText.setVisibility(View.GONE);
                } else {
                    FakeGpsManager.Result res = FakeGpsManager.start(FakeGpsConfigActivity.this);
                    if (res == FakeGpsManager.Result.NEEDS_MOCK_SETTING) {
                        warningText.setVisibility(View.VISIBLE);
                    } else if (res == FakeGpsManager.Result.UNAVAILABLE) {
                        Toast.makeText(FakeGpsConfigActivity.this,
                                "Layanan lokasi tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show();
                    } else {
                        warningText.setVisibility(View.GONE);
                    }
                }
                refreshStatusUi();
            }
        });
        LinearLayout.LayoutParams togLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        togLp.bottomMargin = dp(8);
        card.addView(toggleButton, togLp);

        favoriteToggleBtn = makeActionChip("☆ Simpan ke Favorit", 0x33FBBF24, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleCurrentFavorite();
            }
        });
        LinearLayout.LayoutParams favBtnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        favBtnLp.bottomMargin = dp(10);
        card.addView(favoriteToggleBtn, favBtnLp);

        // Warning card if Mock Location app isn't configured in Developer Options
        warningText = new TextView(this);
        warningText.setText("Izin lokasi palsu belum aktif. Buka Opsi Pengembang → Pilih aplikasi lokasi palsu → pilih \"iPhone 15 Launcher Pribadi\".");
        warningText.setTextColor(0xFFFDE68A);
        warningText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        warningText.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable warnBg = new GradientDrawable();
        warnBg.setColor(0x33F59E0B);
        warnBg.setCornerRadius(dp(14));
        warnBg.setStroke(dp(1), 0x66F59E0B);
        warningText.setBackground(warnBg);
        boolean showHint = getIntent() != null && getIntent().getBooleanExtra("show_mock_hint", false);
        warningText.setVisibility(showHint ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams warnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        warnLp.bottomMargin = dp(12);
        card.addView(warningText, warnLp);

        // Place / Address / Postal Code Search
        TextView searchLabel = new TextView(this);
        searchLabel.setTypeface(fontMedium);
        searchLabel.setText("Cari Lokasi (Nama, Alamat, Kode Pos)");
        searchLabel.setTextColor(0xDDFFFFFF);
        searchLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slLp.bottomMargin = dp(6);
        card.addView(searchLabel, slLp);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchInput = new EditText(this);
        searchInput.setHint("Monas, Jl. Malioboro, 40115...");
        searchInput.setHintTextColor(0x88FFFFFF);
        searchInput.setTextColor(Color.WHITE);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        searchInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable siBg = new GradientDrawable();
        siBg.setColor(0x26FFFFFF);
        siBg.setCornerRadius(dp(14));
        siBg.setStroke(dp(1), 0x4438BDF8);
        searchInput.setBackground(siBg);
        searchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    performLocationSearch();
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        siLp.rightMargin = dp(6);
        searchRow.addView(searchInput, siLp);

        searchBtn = makeActionChip("Cari", 0xFF2563EB, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                performLocationSearch();
            }
        });
        searchRow.addView(searchBtn, new LinearLayout.LayoutParams(dp(72), dp(48)));
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.bottomMargin = dp(6);
        card.addView(searchRow, srLp);

        searchStatusText = new TextView(this);
        searchStatusText.setText("Ketik nama tempat, alamat jalan, kota, atau kode pos lalu tekan Cari.");
        searchStatusText.setTextColor(0x99FFFFFF);
        searchStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssLp.bottomMargin = dp(6);
        card.addView(searchStatusText, ssLp);

        searchResultsContainer = new LinearLayout(this);
        searchResultsContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams resLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        resLp.bottomMargin = dp(10);
        card.addView(searchResultsContainer, resLp);

        // Favorite locations section
        TextView favLabel = new TextView(this);
        favLabel.setTypeface(fontMedium);
        favLabel.setText("Lokasi Favorit");
        favLabel.setTextColor(0xFFFDE68A);
        favLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams flLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flLp.bottomMargin = dp(6);
        card.addView(favLabel, flLp);

        favoritesContainer = new LinearLayout(this);
        favoritesContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams fcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fcLp.bottomMargin = dp(10);
        card.addView(favoritesContainer, fcLp);

        // Search history section
        LinearLayout histHdr = new LinearLayout(this);
        histHdr.setOrientation(LinearLayout.HORIZONTAL);
        histHdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView histLabel = new TextView(this);
        histLabel.setTypeface(fontMedium);
        histLabel.setText("Riwayat Pencarian");
        histLabel.setTextColor(0xDDFFFFFF);
        histLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        histHdr.addView(histLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        historyClearBtn = new TextView(this);
        historyClearBtn.setTypeface(fontMedium);
        historyClearBtn.setText("Hapus Semua");
        historyClearBtn.setTextColor(0xFF7DD3FC);
        historyClearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        historyClearBtn.setMinimumHeight(dp(48));
        historyClearBtn.setGravity(Gravity.CENTER_VERTICAL);
        historyClearBtn.setPadding(dp(8), 0, dp(4), 0);
        historyClearBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FakeGpsManager.clearHistory(FakeGpsConfigActivity.this);
                renderSavedSections();
            }
        });
        histHdr.addView(historyClearBtn);
        card.addView(histHdr);

        historyContainer = new LinearLayout(this);
        historyContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hcLp.bottomMargin = dp(10);
        card.addView(historyContainer, hcLp);

        // Preset label
        TextView presetLabel = new TextView(this);
        presetLabel.setTypeface(fontMedium);
        presetLabel.setText("Pilih Kota Cepat");
        presetLabel.setTextColor(0xDDFFFFFF);
        presetLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plLp.bottomMargin = dp(8);
        card.addView(presetLabel, plLp);

        // Preset rows (2 columns x 3 rows)
        for (int i = 0; i < FakeGpsManager.PRESETS.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(makePresetChip(FakeGpsManager.PRESETS[i]), makeChipLp(true));
            if (i + 1 < FakeGpsManager.PRESETS.length) {
                row.addView(makePresetChip(FakeGpsManager.PRESETS[i + 1]), makeChipLp(false));
            }
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(8);
            card.addView(row, rLp);
        }

        // Custom coordinates
        TextView coordLabel = new TextView(this);
        coordLabel.setTypeface(fontMedium);
        coordLabel.setText("Koordinat Kustom (Opsional)");
        coordLabel.setTextColor(0xDDFFFFFF);
        coordLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clLp.topMargin = dp(6);
        clLp.bottomMargin = dp(8);
        card.addView(coordLabel, clLp);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        latInput = makeCoordInput("Latitude", String.format(Locale.US, "%.4f", curLat));
        lngInput = makeCoordInput("Longitude", String.format(Locale.US, "%.4f", curLng));
        LinearLayout.LayoutParams inLpLeft = new LinearLayout.LayoutParams(0, dp(48), 1f);
        inLpLeft.rightMargin = dp(6);
        LinearLayout.LayoutParams inLpRight = new LinearLayout.LayoutParams(0, dp(48), 1f);
        inLpRight.leftMargin = dp(6);
        inputRow.addView(latInput, inLpLeft);
        inputRow.addView(lngInput, inLpRight);
        LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irLp.bottomMargin = dp(10);
        card.addView(inputRow, irLp);

        TextView applyBtn = makeActionChip("Terapkan Koordinat", 0xFF2563EB, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applyCustomCoordinates();
            }
        });
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        apLp.bottomMargin = dp(8);
        card.addView(applyBtn, apLp);

        TextView devBtn = makeActionChip("Buka Opsi Pengembang (Mock Location)", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDeveloperSettings();
            }
        });
        LinearLayout.LayoutParams dvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        dvLp.bottomMargin = dp(8);
        card.addView(devBtn, dvLp);

        TextView closeBtn = makeActionChip("Tutup", 0x22FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        card.addView(closeBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        scroll.addView(card);
        FrameLayout.LayoutParams scLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.gravity = Gravity.CENTER;
        scLp.setMargins(dp(20), dp(36), dp(20), dp(36));
        root.addView(scroll, scLp);

        setContentView(root);
        refreshStatusUi();
    }

    private LinearLayout.LayoutParams makeChipLp(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        if (left) lp.rightMargin = dp(4);
        else lp.leftMargin = dp(4);
        return lp;
    }

    private TextView makePresetChip(final FakeGpsManager.PresetLocation preset) {
        return makeActionChip(preset.label, 0x2BFFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedLabel = preset.label;
                latInput.setText(String.format(Locale.US, "%.4f", preset.lat));
                lngInput.setText(String.format(Locale.US, "%.4f", preset.lng));
                FakeGpsManager.saveLocation(FakeGpsConfigActivity.this, preset.label, preset.lat, preset.lng);
                Toast.makeText(FakeGpsConfigActivity.this,
                        "Lokasi diset ke " + preset.label, Toast.LENGTH_SHORT).show();
                refreshStatusUi();
            }
        });
    }

    private EditText makeCoordInput(String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setHintTextColor(0x88FFFFFF);
        et.setTextColor(Color.WHITE);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        et.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        et.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x26FFFFFF);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), 0x33FFFFFF);
        et.setBackground(bg);
        return et;
    }

    private TextView makeActionChip(String text, int color, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setTypeface(fontMedium);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(dp(48));
        tv.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0x26FFFFFF);
        tv.setBackground(bg);
        tv.setOnClickListener(click);
        return tv;
    }

    private void applyCustomCoordinates() {
        try {
            double lat = Double.parseDouble(latInput.getText().toString().trim().replace(',', '.'));
            double lng = Double.parseDouble(lngInput.getText().toString().trim().replace(',', '.'));
            if (lat < -90 || lat > 90 || lng < -180 || lng > 180) {
                Toast.makeText(this, "Koordinat di luar batas (-90..90 / -180..180).", Toast.LENGTH_SHORT).show();
                return;
            }
            selectedLabel = "Kustom";
            FakeGpsManager.saveLocation(this, selectedLabel, lat, lng);
            FakeGpsManager.recordHistory(this, selectedLabel, lat, lng);
            Toast.makeText(this,
                    String.format(Locale.US, "Koordinat disimpan: %.4f, %.4f", lat, lng),
                    Toast.LENGTH_SHORT).show();
            refreshStatusUi();
        } catch (NumberFormatException e) {
            Toast.makeText(this, "Format angka koordinat tidak valid.", Toast.LENGTH_SHORT).show();
        }
    }

    private void performLocationSearch() {
        if (searchInput == null || searchHelper == null) return;
        final String query = searchInput.getText().toString().trim();
        hideKeyboard();
        if (query.isEmpty()) {
            if (searchStatusText != null) {
                searchStatusText.setText("Masukkan nama tempat, alamat, kota, atau kode pos.");
            }
            return;
        }
        if (searchBtn != null) {
            searchBtn.setEnabled(false);
            searchBtn.setText("...");
        }
        if (searchStatusText != null) {
            searchStatusText.setText("Mencari \"" + query + "\"...");
        }
        if (searchResultsContainer != null) {
            searchResultsContainer.removeAllViews();
        }
        searchHelper.search(query, new LocationSearchHelper.Callback() {
            @Override
            public void onResults(List<LocationSearchHelper.SearchResult> results, String statusMessage) {
                if (isFinishing() || isDestroyed()) return;
                if (searchBtn != null) {
                    searchBtn.setEnabled(true);
                    searchBtn.setText("Cari");
                }
                if (searchStatusText != null) {
                    searchStatusText.setText(statusMessage);
                }
                renderSearchResults(results);
            }
        });
    }

    private void renderSearchResults(List<LocationSearchHelper.SearchResult> results) {
        if (searchResultsContainer == null) return;
        searchResultsContainer.removeAllViews();
        if (results == null || results.isEmpty()) return;

        for (final LocationSearchHelper.SearchResult item : results) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setMinimumHeight(dp(48));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF1E293B);
            bg.setCornerRadius(dp(14));
            bg.setStroke(dp(1), 0x4438BDF8);
            row.setBackground(bg);

            TextView nameTv = new TextView(this);
            nameTv.setTypeface(fontBold);
            nameTv.setText(item.title);
            nameTv.setTextColor(Color.WHITE);
            nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(nameTv);

            TextView addrTv = new TextView(this);
            addrTv.setText(item.subtitle);
            addrTv.setTextColor(0xB3FFFFFF);
            addrTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            addrTv.setMaxLines(2);
            addrTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.topMargin = dp(2);
            row.addView(addrTv, aLp);

            TextView metaTv = new TextView(this);
            metaTv.setTypeface(fontMedium);
            metaTv.setText(String.format(Locale.US, "%.4f, %.4f · %s", item.lat, item.lng, item.source));
            metaTv.setTextColor(0xFF7DD3FC);
            metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.topMargin = dp(3);
            row.addView(metaTv, mLp);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedLabel = item.title;
                    if (latInput != null) {
                        latInput.setText(String.format(Locale.US, "%.5f", item.lat));
                    }
                    if (lngInput != null) {
                        lngInput.setText(String.format(Locale.US, "%.5f", item.lng));
                    }
                    FakeGpsManager.saveLocation(
                            FakeGpsConfigActivity.this, item.title, item.lat, item.lng);
                    FakeGpsManager.recordHistory(
                            FakeGpsConfigActivity.this, item.title, item.lat, item.lng);
                    if (searchStatusText != null) {
                        searchStatusText.setText("Lokasi dipilih: " + item.title);
                    }
                    Toast.makeText(FakeGpsConfigActivity.this,
                            "Lokasi diset ke " + item.title, Toast.LENGTH_SHORT).show();
                    refreshStatusUi();
                }
            });

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = dp(6);
            searchResultsContainer.addView(row, rowLp);
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            View focus = getCurrentFocus();
            if (imm != null && focus != null) {
                imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
    }

    private void openDeveloperSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    private void toggleCurrentFavorite() {
        String label = !TextUtils.isEmpty(selectedLabel) ? selectedLabel : FakeGpsManager.getSavedLabel(this);
        double lat = FakeGpsManager.getSavedLat(this);
        double lng = FakeGpsManager.getSavedLng(this);
        if (FakeGpsManager.isFavorite(this, label, lat, lng)) {
            FakeGpsManager.removeFavorite(this, label, lat, lng);
            Toast.makeText(this, label + " dihapus dari favorit.", Toast.LENGTH_SHORT).show();
        } else {
            FakeGpsManager.addFavorite(this, label, lat, lng);
            Toast.makeText(this, label + " disimpan ke favorit.", Toast.LENGTH_SHORT).show();
        }
        refreshStatusUi();
    }

    private void applySavedEntry(FakeGpsManager.PresetLocation loc) {
        selectedLabel = loc.label;
        if (latInput != null) latInput.setText(String.format(Locale.US, "%.5f", loc.lat));
        if (lngInput != null) lngInput.setText(String.format(Locale.US, "%.5f", loc.lng));
        FakeGpsManager.saveLocation(this, loc.label, loc.lat, loc.lng);
        FakeGpsManager.recordHistory(this, loc.label, loc.lat, loc.lng);
        Toast.makeText(this, "Lokasi diset ke " + loc.label, Toast.LENGTH_SHORT).show();
        refreshStatusUi();
    }

    private void renderSavedSections() {
        if (favoritesContainer != null) {
            favoritesContainer.removeAllViews();
            List<FakeGpsManager.PresetLocation> favs = FakeGpsManager.getFavorites(this);
            if (favs.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText("Belum ada lokasi favorit. Ketuk \"Simpan ke Favorit\" di atas.");
                empty.setTextColor(0x88FFFFFF);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                favoritesContainer.addView(empty);
            } else {
                for (final FakeGpsManager.PresetLocation loc : favs) {
                    favoritesContainer.addView(makeSavedLocationRow(loc, true), savedRowLp());
                }
            }
        }
        if (historyContainer != null) {
            historyContainer.removeAllViews();
            List<FakeGpsManager.PresetLocation> hist = FakeGpsManager.getHistory(this);
            if (historyClearBtn != null) {
                historyClearBtn.setVisibility(hist.isEmpty() ? View.GONE : View.VISIBLE);
            }
            if (hist.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText("Riwayat pencarian masih kosong.");
                empty.setTextColor(0x88FFFFFF);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                historyContainer.addView(empty);
            } else {
                for (final FakeGpsManager.PresetLocation loc : hist) {
                    historyContainer.addView(makeSavedLocationRow(loc, false), savedRowLp());
                }
            }
        }
    }

    private LinearLayout.LayoutParams savedRowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        return lp;
    }

    private View makeSavedLocationRow(final FakeGpsManager.PresetLocation loc, boolean isFav) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(12), dp(8), dp(6), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isFav ? 0x26FBBF24 : 0x1EFFFFFF);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), isFav ? 0x55FBBF24 : 0x2AFFFFFF);
        row.setBackground(bg);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(this);
        titleTv.setTypeface(fontMedium);
        titleTv.setText((isFav ? "★ " : "") + loc.label);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(titleTv);

        TextView coordTv = new TextView(this);
        coordTv.setText(String.format(Locale.US, "%.4f, %.4f", loc.lat, loc.lng));
        coordTv.setTextColor(0x99FFFFFF);
        coordTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        col.addView(coordTv);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (isFav) {
            TextView del = new TextView(this);
            del.setTypeface(fontBold);
            del.setText("×");
            del.setTextColor(0xFFFCA5A5);
            del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            del.setGravity(Gravity.CENTER);
            del.setMinimumWidth(dp(48));
            del.setMinimumHeight(dp(48));
            del.setContentDescription("Hapus favorit " + loc.label);
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    FakeGpsManager.removeFavorite(FakeGpsConfigActivity.this, loc.label, loc.lat, loc.lng);
                    refreshStatusUi();
                }
            });
            row.addView(del);
        }

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applySavedEntry(loc);
            }
        });
        return row;
    }

    private void refreshStatusUi() {
        boolean active = FakeGpsManager.isEnabled(this);
        String label = FakeGpsManager.getSavedLabel(this);
        double lat = FakeGpsManager.getSavedLat(this);
        double lng = FakeGpsManager.getSavedLng(this);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(12));
        badgeBg.setColor(active ? 0xFF16A34A : 0x44FFFFFF);
        statusBadge.setBackground(badgeBg);
        statusBadge.setTextColor(Color.WHITE);
        statusBadge.setText(active ? "AKTIF" : "NONAKTIF");

        GradientDrawable togBg = new GradientDrawable();
        togBg.setCornerRadius(dp(18));
        togBg.setColor(active ? 0xFFDC2626 : 0xFF16A34A);
        toggleButton.setBackground(togBg);
        toggleButton.setText(active
                ? "Matikan Fake GPS (" + label + ")"
                : "Aktifkan Fake GPS (" + label + ")");

        if (favoriteToggleBtn != null) {
            boolean isFav = FakeGpsManager.isFavorite(this, label, lat, lng);
            favoriteToggleBtn.setText(isFav ? "★ Tersimpan di Favorit (" + label + ")" : "☆ Simpan ke Favorit (" + label + ")");
            GradientDrawable fbBg = new GradientDrawable();
            fbBg.setCornerRadius(dp(16));
            fbBg.setColor(isFav ? 0xFFCA8A04 : 0x33FBBF24);
            fbBg.setStroke(dp(1), isFav ? 0x88FDE047 : 0x55FBBF24);
            favoriteToggleBtn.setBackground(fbBg);
        }
        renderSavedSections();
    }

    @Override
    protected void onResume() {
        super.onResume();
        FakeGpsManager.addListener(this);
        refreshStatusUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        FakeGpsManager.removeListener(this);
    }

    @Override
    protected void onDestroy() {
        if (searchHelper != null) {
            searchHelper.shutdown();
            searchHelper = null;
        }
        super.onDestroy();
    }

    @Override
    public void onFakeGpsStateChanged(boolean active, String label, double lat, double lng) {
        if (isFinishing() || isDestroyed()) return;
        refreshStatusUi();
    }
}
