package id.pribadi.iphone15launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Dynamically constructs live interactive desktop app interfaces streamed into OsBoxWindowView.
 */
final class OsBoxAppFactory {

    interface OsBoxHost {
        void streamApp(String appId, View originView);
        void streamCustomWindow(String title, String iconKind, int cStart, int cEnd, View content, View originView);
        void applyTheme(String themeId);
        void setAnimationsEnabled(boolean enabled);
        boolean isAnimationsEnabled();
        String getCurrentThemeId();
        int getOpenWindowCount();
        void closeWindow(OsBoxWindowView win);
        boolean isWifiConnected();
        void launchAndroidPackage(String pkg);
    }

    private OsBoxAppFactory() {}

    static View buildContent(Context act, OsBoxHost host, OsBoxWindowView win, String appId) {
        if (OsBoxModels.APP_OS_HUB.equals(appId)) {
            return buildOsHub(act, host);
        } else if (OsBoxModels.APP_TERMINAL.equals(appId)) {
            return buildTerminal(act, host, win);
        } else if (OsBoxModels.APP_CALC.equals(appId)) {
            return buildCalculator(act);
        } else if (OsBoxModels.APP_NOTES.equals(appId)) {
            return buildNotes(act);
        } else if (OsBoxModels.APP_FILES.equals(appId)) {
            return buildFiles(act, host);
        } else if (OsBoxModels.APP_SETTINGS.equals(appId)) {
            return buildSettings(act, host);
        } else if (OsBoxModels.APP_AI.equals(appId)) {
            return OsBoxAiAssistantView.build(act, win);
        } else {
            return OsBoxAppsExtra.buildContent(act, host, win, appId);
        }
    }

    private static ScrollView scrollWrap(Context ctx, LinearLayout inner) {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(inner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    static TextView makeHeader(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setTypeface(OsBoxModels.fontBold());
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        return tv;
    }

    static TextView makeMuted(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setTypeface(OsBoxModels.fontRegular());
        tv.setText(text);
        tv.setTextColor(0xAAFFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        return tv;
    }

    static TextView makeActionChip(Context ctx, String label, int bgColor, View.OnClickListener click) {
        TextView btn = new TextView(ctx);
        btn.setTypeface(OsBoxModels.fontBold());
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(OsBoxModels.dp(ctx, 40));
        btn.setPadding(OsBoxModels.dp(ctx, 12), OsBoxModels.dp(ctx, 8),
                OsBoxModels.dp(ctx, 12), OsBoxModels.dp(ctx, 8));
        btn.setBackground(OsBoxModels.roundRect(ctx, bgColor, 12, 0x28FFFFFF, 1));
        btn.setOnClickListener(click);
        return btn;
    }

    // ---- 1. OS BOX DYNAMIC STREAMER HUB ----
    private static View buildOsHub(final Context act, final OsBoxHost host) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 12),
                OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 18));

        root.addView(makeHeader(act, "OS Box · Streamer Antarmuka"));
        TextView sub = makeMuted(act, "Ketuk modul atau elemen UI di bawah untuk mengalirkan jendela baru secara dinamis.");
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.bottomMargin = OsBoxModels.dp(act, 12);
        root.addView(sub, subLp);

        // Quick custom element streamer input
        LinearLayout composer = new LinearLayout(act);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        composer.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6),
                OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 6));
        composer.setBackground(OsBoxModels.roundRect(act, 0xFF162238, 12, 0x3338BDF8, 1));

        final EditText nameInput = new EditText(act);
        nameInput.setHint("Nama jendela UI baru...");
        nameInput.setHintTextColor(0x66FFFFFF);
        nameInput.setTextColor(Color.WHITE);
        nameInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        nameInput.setBackground(null);
        nameInput.setSingleLine(true);
        composer.addView(nameInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        composer.addView(makeActionChip(act, "Alirkan +", 0xFF2563EB, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String customTitle = nameInput.getText().toString().trim();
                if (customTitle.isEmpty()) customTitle = "Modul Kustom #" + (host.getOpenWindowCount() + 1);
                nameInput.setText("");
                View card = buildDynamicWidgetDeck(act, host, customTitle);
                host.streamCustomWindow(customTitle, OsBoxModels.APP_OS_HUB, 0xFF2563EB, 0xFF06B6D4, card, v);
            }
        }));
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpLp.bottomMargin = OsBoxModels.dp(act, 14);
        root.addView(composer, cpLp);

        // Template cards
        TextView tplLbl = makeMuted(act, "TEMPLATE ELEMEN INTERAKTIF");
        LinearLayout.LayoutParams tlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlLp.bottomMargin = OsBoxModels.dp(act, 8);
        root.addView(tplLbl, tlLp);

        addStreamTemplateCard(act, root, "Deck Kontrol Cepat", "Volume, Fake GPS, Wi-Fi & Auto-PiP",
                0xFF0EA5E9, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.streamCustomWindow("Deck Kontrol", OsBoxModels.APP_SETTINGS,
                                0xFF0284C7, 0xFF38BDF8, buildDynamicWidgetDeck(act, host, "Deck Kontrol"), v);
                    }
                });

        addStreamTemplateCard(act, root, "Workspace Terminal + Monitor", "Gabungan perintah cepat & metrik sistem",
                0xFF10B981, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.streamApp(OsBoxModels.APP_TERMINAL, v);
                        host.streamApp(OsBoxModels.APP_MONITOR, v);
                    }
                });

        addStreamTemplateCard(act, root, "Alirkan Semua Alat Produktif", "Buka Catatan, Kalkulator & Berkas sekaligus",
                0xFFF59E0B, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.streamApp(OsBoxModels.APP_NOTES, v);
                        host.streamApp(OsBoxModels.APP_CALC, v);
                    }
                });

        // All built-in apps launcher list
        TextView allLbl = makeMuted(act, "SEMUA MODUL APLIKASI OS BOX");
        LinearLayout.LayoutParams alLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alLp.topMargin = OsBoxModels.dp(act, 10);
        alLp.bottomMargin = OsBoxModels.dp(act, 8);
        root.addView(allLbl, alLp);

        for (final OsBoxModels.DesktopApp app : OsBoxModels.getApps()) {
            if (OsBoxModels.APP_OS_HUB.equals(app.id)) continue;
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                    OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8));
            row.setBackground(OsBoxModels.roundRect(act, 0xFF132036, 12, 0x1EFFFFFF, 1));

            View ic = OsBoxModels.createAppIcon(act, app.id, app.colorStart, app.colorEnd);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    OsBoxModels.dp(act, 34), OsBoxModels.dp(act, 34));
            ilp.rightMargin = OsBoxModels.dp(act, 10);
            row.addView(ic, ilp);

            LinearLayout txt = new LinearLayout(act);
            txt.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(act);
            t.setTypeface(OsBoxModels.fontBold());
            t.setText(app.title);
            t.setTextColor(Color.WHITE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            txt.addView(t);
            txt.addView(makeMuted(act, app.subtitle));
            row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = new TextView(act);
            badge.setTypeface(OsBoxModels.fontBold());
            badge.setText("Buka");
            badge.setTextColor(0xFF38BDF8);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            row.addView(badge);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.streamApp(app.id, v);
                }
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = OsBoxModels.dp(act, 6);
            root.addView(row, rlp);
        }

        return scrollWrap(act, root);
    }

    private static void addStreamTemplateCard(Context ctx, LinearLayout parent,
                                              String title, String desc, int accent,
                                              View.OnClickListener click) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(OsBoxModels.dp(ctx, 12), OsBoxModels.dp(ctx, 10),
                OsBoxModels.dp(ctx, 12), OsBoxModels.dp(ctx, 10));
        card.setBackground(OsBoxModels.roundRect(ctx, 0xFF15233C, 14, accent & 0x66FFFFFF, 1));

        View dot = new View(ctx);
        dot.setBackground(OsBoxModels.roundRect(ctx, accent, 8, 0, 0));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                OsBoxModels.dp(ctx, 10), OsBoxModels.dp(ctx, 32));
        dlp.rightMargin = OsBoxModels.dp(ctx, 10);
        card.addView(dot, dlp);

        LinearLayout txt = new LinearLayout(ctx);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setTypeface(OsBoxModels.fontBold());
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        txt.addView(t);
        txt.addView(makeMuted(ctx, desc));
        card.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView go = new TextView(ctx);
        go.setTypeface(OsBoxModels.fontBold());
        go.setText("→");
        go.setTextColor(accent);
        go.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        card.addView(go);

        card.setOnClickListener(click);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = OsBoxModels.dp(ctx, 8);
        parent.addView(card, clp);
    }

    private static View buildDynamicWidgetDeck(final Context act, final OsBoxHost host, String title) {
        final AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 12),
                OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 16));

        root.addView(makeHeader(act, title));
        TextView sub = makeMuted(act, "Elemen UI langsung dialirkan dari OS Box");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = OsBoxModels.dp(act, 12);
        root.addView(sub, slp);

        final TextView volLabel = makeMuted(act, "Volume Media");
        root.addView(volLabel);
        SeekBar volSeek = new SeekBar(act);
        if (am != null) {
            int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            volSeek.setMax(max);
            volSeek.setProgress(cur);
            volLabel.setText("Volume Media: " + Math.round((cur * 100f) / max) + "%");
            volSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (fromUser) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
                        int pct = Math.round((progress * 100f) / Math.max(1, sb.getMax()));
                        volLabel.setText("Volume Media: " + pct + "%");
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override public void onStopTrackingTouch(SeekBar sb) {}
            });
        }
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.bottomMargin = OsBoxModels.dp(act, 12);
        root.addView(volSeek, vlp);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView gpsBtn = makeActionChip(act,
                FakeGpsManager.isEnabled(act) ? "GPS: ON" : "GPS: OFF",
                FakeGpsManager.isEnabled(act) ? 0xFF15803D : 0xFF334155,
                null);
        gpsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FakeGpsManager.Result res = FakeGpsManager.toggle(act);
                if (res == FakeGpsManager.Result.NEEDS_MOCK_SETTING) {
                    Toast.makeText(act, "Pilih aplikasi di Opsi Pengembang → Lokasi palsu.", Toast.LENGTH_SHORT).show();
                    safeStart(act, new Intent(act, FakeGpsConfigActivity.class));
                }
                boolean on = FakeGpsManager.isEnabled(act);
                gpsBtn.setText(on ? "GPS: ON" : "GPS: OFF");
                gpsBtn.setBackground(OsBoxModels.roundRect(act, on ? 0xFF15803D : 0xFF334155, 12, 0x28FFFFFF, 1));
            }
        });
        row.addView(gpsBtn, makeRowChipLp(act, 42));

        row.addView(makeActionChip(act, "Mini PiP", 0xFF1D4ED8, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!QuickAssistAccessibilityService.triggerAutoPipIfRunning()) {
                    safeStart(act, new Intent(act, MiniVideoPipActivity.class));
                }
            }
        }), makeRowChipLp(act, 42));

        row.addView(makeActionChip(act, "MiFi", 0xFF0F766E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                safeStart(act, new Intent(act, NetworkMifiActivity.class));
            }
        }), makeRowChipLp(act, 42));

        root.addView(row);
        return scrollWrap(act, root);
    }

    // ---- 2. INTERACTIVE TERMINAL (Real Outbound Network Gateway) ----
    private static View buildTerminal(final Context act, final OsBoxHost host, final OsBoxWindowView win) {
        final OsBoxNetworkTerminal gw = new OsBoxNetworkTerminal(act);
        win.onDestroyCallback = new Runnable() {
            @Override
            public void run() {
                gw.dispose();
            }
        };

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF050A14);
        root.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8));

        // Live Outbound Gateway Status Badge
        final TextView gwBadge = new TextView(act);
        gwBadge.setTypeface(OsBoxModels.fontMono());
        gwBadge.setTextColor(0xFF4ADE80);
        gwBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        gwBadge.setSingleLine(true);
        gwBadge.setEllipsize(TextUtils.TruncateAt.END);
        gwBadge.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 5),
                OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 5));
        gwBadge.setBackground(OsBoxModels.roundRect(act, 0xFF0B1F1A, 8, 0x4422C55E, 1));
        gwBadge.setText(gw.getBadgeText());
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gbLp.bottomMargin = OsBoxModels.dp(act, 6);
        root.addView(gwBadge, gbLp);

        final ScrollView outputScroll = new ScrollView(act);
        final TextView output = new TextView(act);
        output.setTypeface(OsBoxModels.fontMono());
        output.setTextColor(0xFF7DD3FC);
        output.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        output.setText("OS Box Gateway Shell v2.0\n"
                + gw.getBadgeText() + "\n"
                + "Ketik 'help' untuk perintah jaringan keluar real.\n\nosbox@gw:~$ ");
        outputScroll.addView(output);
        root.addView(outputScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final OsBoxNetworkTerminal.OutputListener gwListener = new OsBoxNetworkTerminal.OutputListener() {
            @Override
            public void onLine(String text) {
                output.append(text + "\n\nosbox@gw:~$ ");
                outputScroll.post(new Runnable() {
                    @Override
                    public void run() {
                        outputScroll.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }

            @Override
            public void onGatewayChanged() {
                gwBadge.setText(gw.getBadgeText());
                gwBadge.setBackground(OsBoxModels.roundRect(
                        act, gw.isProxyEnabled() ? 0xFF1E293B : 0xFF0B1F1A,
                        8, gw.isProxyEnabled() ? 0x6638BDF8 : 0x4422C55E, 1));
                gwBadge.setTextColor(gw.isProxyEnabled() ? 0xFF38BDF8 : 0xFF4ADE80);
            }
        };

        win.onTickCallback = new Runnable() {
            @Override
            public void run() {
                gwBadge.setText(gw.getBadgeText());
            }
        };

        gwBadge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runTerminalCmd(act, host, win, gw, gwListener, "gateway", output, outputScroll);
            }
        });

        // Quick command chips (focused on real outbound gateway functions)
        HorizontalScrollView chipScroll = new HorizontalScrollView(act);
        chipScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(act);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, OsBoxModels.dp(act, 6), 0, OsBoxModels.dp(act, 6));

        final EditText input = new EditText(act);
        final String[] quickCmds = new String[]{
                "apps", "gateway", "ifconfig", "ping 1.1.1.1", "myip",
                "nslookup google.com", "netstat", "proxy show", "mifi", "help", "clear"
        };
        for (final String cmd : quickCmds) {
            TextView chip = new TextView(act);
            chip.setTypeface(OsBoxModels.fontMono());
            chip.setText(cmd);
            chip.setTextColor(0xFF38BDF8);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            chip.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 5),
                    OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 5));
            chip.setBackground(OsBoxModels.roundRect(act, 0xFF0F1D33, 8, 0x4438BDF8, 1));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    runTerminalCmd(act, host, win, gw, gwListener, cmd, output, outputScroll);
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = OsBoxModels.dp(act, 5);
            chips.addView(chip, clp);
        }
        chipScroll.addView(chips);
        root.addView(chipScroll);

        // Input line
        LinearLayout inputRow = new LinearLayout(act);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 4),
                OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 4));
        inputRow.setBackground(OsBoxModels.roundRect(act, 0xFF0F172A, 10, 0x3338BDF8, 1));

        TextView prompt = new TextView(act);
        prompt.setTypeface(OsBoxModels.fontMono());
        prompt.setText("$ ");
        prompt.setTextColor(0xFF22C55E);
        prompt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        inputRow.addView(prompt);

        input.setTypeface(OsBoxModels.fontMono());
        input.setTextColor(Color.WHITE);
        input.setHint("curl / ping / proxy...");
        input.setHintTextColor(0x55FFFFFF);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        inputRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Runnable execAction = new Runnable() {
            @Override
            public void run() {
                String cmd = input.getText().toString().trim();
                input.setText("");
                if (!cmd.isEmpty()) {
                    runTerminalCmd(act, host, win, gw, gwListener, cmd, output, outputScroll);
                }
            }
        };
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    execAction.run();
                    return true;
                }
                return false;
            }
        });
        inputRow.addView(makeActionChip(act, "Run", 0xFF15803D, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                execAction.run();
            }
        }));
        root.addView(inputRow);
        return root;
    }

    private static void runTerminalCmd(Context act, OsBoxHost host, OsBoxWindowView win,
                                       OsBoxNetworkTerminal gw,
                                       OsBoxNetworkTerminal.OutputListener gwListener,
                                       String raw, TextView output, final ScrollView scroll) {
        String cmd = raw.trim();
        String lower = cmd.toLowerCase(Locale.ROOT);
        if ("clear".equals(lower)) {
            output.setText("osbox@gw:~$ ");
            return;
        } else if ("exit".equals(lower)) {
            host.closeWindow(win);
            return;
        }
        // Echo command first so async responses read naturally
        output.append(cmd + "\n");
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
        if (gw.tryHandle(cmd, gwListener)) {
            return;
        }
        String res;
        if ("help".equals(lower)) {
            res = gw.getHelpSection() + "\n\n"
                    + "--- Perintah Sistem & Ruang Virtual OS Box ---\n"
                    + "  apps [cari]         - daftar aplikasi Android & dock virtual\n"
                    + "  ai <pertanyaan>     - tanya Gemini AI langsung di terminal\n"
                    + "  open <nama/paket>   - buka modul OS Box atau app terpisah\n"
                    + "  pin <nama/paket>    - sematkan app ke Dock Virtual\n"
                    + "  unpin <nama/paket>  - lepas app dari Dock Virtual\n"
                    + "  web <url>           - buka situs di dalam jendela OS Box\n"
                    + "  ls / pwd / date / uname / whoami / battery / mem / wifi / gps\n"
                    + "  theme <nama>        - midnight|aurora|ember|graphite\n"
                    + "  calc <a op b> | echo <teks> | clear | exit";
        } else if ("ls".equals(lower)) {
            res = "Desktop/  Dokumen/  Catatan/  OS_Modules/  VirtualDock/\n"
                    + "apps: os_hub, files, terminal, notes, calc, monitor, media, network, gps, clock, apps, settings";
        } else if ("pwd".equals(lower)) {
            res = "/home/pribadi/OSBox/Desktop";
        } else if ("whoami".equals(lower)) {
            res = "pribadi (OS Box Desktop)";
        } else if ("date".equals(lower)) {
            res = new SimpleDateFormat("EEEE, d MMM yyyy HH:mm:ss", Locale.forLanguageTag("id-ID")).format(new Date());
        } else if ("uname".equals(lower)) {
            res = "OSBox Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") " + Build.MODEL;
        } else if ("battery".equals(lower)) {
            BatteryManager bm = (BatteryManager) act.getSystemService(Context.BATTERY_SERVICE);
            int pct = bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
            res = "Baterai: " + pct + "%";
        } else if ("mem".equals(lower)) {
            android.app.ActivityManager am = (android.app.ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            if (am != null) am.getMemoryInfo(mi);
            long usedMb = (mi.totalMem - mi.availMem) / (1024L * 1024L);
            long totalMb = mi.totalMem / (1024L * 1024L);
            res = "RAM: " + usedMb + " MB / " + totalMb + " MB";
        } else if ("wifi".equals(lower)) {
            res = host.isWifiConnected() ? "Wi-Fi: Terhubung" : "Wi-Fi: Tidak aktif / Seluler";
        } else if ("gps".equals(lower)) {
            res = FakeGpsManager.isEnabled(act)
                    ? "Fake GPS: ON (" + FakeGpsManager.getSavedLabel(act) + ")"
                    : "Fake GPS: OFF";
        } else if (lower.startsWith("echo ")) {
            res = cmd.substring(5);
        } else if (lower.startsWith("theme ")) {
            String t = lower.substring(6).trim();
            OsBoxModels.DesktopTheme theme = OsBoxModels.getThemeById(t);
            host.applyTheme(theme.id);
            res = "Tema diubah ke: " + theme.name;
        } else if ("apps".equals(lower) || lower.startsWith("apps ")) {
            final String filter = lower.length() > 5 ? cmd.substring(5).trim().toLowerCase(Locale.ROOT) : "";
            final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
            output.append("Memuat daftar aplikasi ruang virtual...\n");
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final java.util.List<OsBoxVirtualWorkspace.AppEntry> entries =
                            OsBoxVirtualWorkspace.loadInstalledAppsSync(act, false);
                    final java.util.List<String> pinned = OsBoxVirtualWorkspace.getPinnedPackages(act);
                    final StringBuilder sb = new StringBuilder();
                    sb.append("Mode peluncuran: ")
                            .append(OsBoxVirtualWorkspace.modeLabel(OsBoxVirtualWorkspace.getLaunchMode(act)))
                            .append(" | Disematkan: ").append(pinned.size()).append("\n");
                    int count = 0;
                    for (OsBoxVirtualWorkspace.AppEntry e : entries) {
                        if (!filter.isEmpty()
                                && !e.label.toLowerCase(Locale.ROOT).contains(filter)
                                && !e.pkg.toLowerCase(Locale.ROOT).contains(filter)) {
                            continue;
                        }
                        sb.append(pinned.contains(e.pkg) ? " ★ " : " - ")
                                .append(e.label).append("  (").append(e.pkg).append(")\n");
                        count++;
                        if (count >= 25) break;
                    }
                    if (count == 0) {
                        sb.append("Tidak ada aplikasi cocok dengan '").append(filter).append("'.\n");
                    } else if (entries.size() > count && filter.isEmpty()) {
                        sb.append("... total ").append(entries.size()).append(" app (gunakan: apps <nama>)\n");
                    }
                    sb.append("Ketik 'open <nama>' atau 'pin <nama>'.\n\nosbox@gw:~$ ");
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            output.append(sb.toString());
                            scroll.post(new Runnable() {
                                @Override public void run() { scroll.fullScroll(View.FOCUS_DOWN); }
                            });
                        }
                    });
                }
            }).start();
            return;
        } else if (lower.startsWith("pin ")) {
            String target = cmd.substring(4).trim();
            OsBoxVirtualWorkspace.AppEntry found = OsBoxVirtualWorkspace.findAppByQuery(act, target);
            if (found != null) {
                OsBoxVirtualWorkspace.pinApp(act, found.pkg);
                res = "Disematkan ke Dock Virtual: " + found.label + " (" + found.pkg + ")";
            } else {
                res = "Aplikasi tidak ditemukan: " + target;
            }
        } else if (lower.startsWith("unpin ")) {
            String target = cmd.substring(6).trim();
            OsBoxVirtualWorkspace.AppEntry found = OsBoxVirtualWorkspace.findAppByQuery(act, target);
            if (found != null) {
                OsBoxVirtualWorkspace.unpinApp(act, found.pkg);
                res = "Dilepas dari Dock Virtual: " + found.label;
            } else {
                OsBoxVirtualWorkspace.unpinApp(act, target);
                res = "Mencoba melepas paket: " + target;
            }
        } else if (lower.startsWith("ai ")) {
            String prompt = cmd.substring(3).trim();
            output.append("[Gemini] Memproses...\n");
            GeminiAiClient.generateSingleTurn(prompt, new GeminiAiClient.StreamCallback() {
                @Override public void onChunk(String accumulatedText) {}
                @Override
                public void onSuccess(String fullText) {
                    output.append("[Gemini] " + fullText + "\n\nosbox@gw:~$ ");
                    scroll.post(new Runnable() {
                        @Override public void run() { scroll.fullScroll(View.FOCUS_DOWN); }
                    });
                }
                @Override
                public void onError(String message) {
                    output.append("[Gemini Error] " + message + "\n\nosbox@gw:~$ ");
                    scroll.post(new Runnable() {
                        @Override public void run() { scroll.fullScroll(View.FOCUS_DOWN); }
                    });
                }
            });
            return;
        } else if (lower.startsWith("web ")) {
            String url = cmd.substring(4).trim();
            if (OsBoxVirtualWorkspace.openWebContainer(act, host, "", url, output)) {
                res = "Membuka container Web App di OS Box: " + url;
            } else {
                res = "URL tidak valid. Gunakan format: web https://contoh.com";
            }
        } else if (lower.startsWith("open ")) {
            String target = cmd.substring(5).trim();
            String tLower = target.toLowerCase(Locale.ROOT);
            String mapped = resolveAppId(tLower);
            if (mapped != null) {
                host.streamApp(mapped, output);
                res = "Mengalirkan antarmuka '" + mapped + "' dari OS Box...";
            } else {
                OsBoxVirtualWorkspace.AppEntry found = OsBoxVirtualWorkspace.findAppByQuery(act, target);
                if (found != null) {
                    String mode = OsBoxVirtualWorkspace.getLaunchMode(act);
                    OsBoxVirtualWorkspace.launchApp(act, found.pkg, mode);
                    res = "Meluncurkan " + found.label + " [" + OsBoxVirtualWorkspace.modeLabel(mode) + "]";
                } else {
                    res = "Aplikasi/modul tidak ditemukan: " + target + " (coba 'apps " + target + "')";
                }
            }
        } else if (lower.startsWith("calc ")) {
            res = evalSimpleExpr(cmd.substring(5).trim());
        } else {
            res = "Perintah tidak dikenal: " + cmd + " (ketik 'help')";
        }

        output.append(res + "\n\nosbox@gw:~$ ");
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private static String resolveAppId(String q) {
        if (q.contains("calc") || q.contains("kalk")) return OsBoxModels.APP_CALC;
        if (q.contains("note") || q.contains("catat")) return OsBoxModels.APP_NOTES;
        if (q.contains("file") || q.contains("berkas")) return OsBoxModels.APP_FILES;
        if (q.contains("term")) return OsBoxModels.APP_TERMINAL;
        if (q.contains("mon")) return OsBoxModels.APP_MONITOR;
        if (q.contains("med") || q.contains("pip")) return OsBoxModels.APP_MEDIA;
        if (q.contains("net") || q.contains("wifi") || q.contains("mifi") || q.contains("jar")) return OsBoxModels.APP_NETWORK;
        if (q.contains("gps")) return OsBoxModels.APP_GPS;
        if (q.contains("jam") || q.contains("clock") || q.contains("time")) return OsBoxModels.APP_CLOCK;
        if (q.contains("set") || q.contains("atur")) return OsBoxModels.APP_SETTINGS;
        if (q.contains("app")) return OsBoxModels.APP_ANDROID_APPS;
        if (q.contains("ai") || q.contains("gemini") || q.contains("asisten")) return OsBoxModels.APP_AI;
        if (q.contains("hub") || q.contains("box")) return OsBoxModels.APP_OS_HUB;
        return null;
    }

    private static String evalSimpleExpr(String expr) {
        try {
            String clean = expr.replace("×", "*").replace("÷", "/").replaceAll("\\s+", "");
            char op = 0;
            int idx = -1;
            for (int i = 1; i < clean.length(); i++) {
                char c = clean.charAt(i);
                if (c == '+' || c == '-' || c == '*' || c == '/') {
                    op = c;
                    idx = i;
                    break;
                }
            }
            if (idx <= 0) return "Format: calc 12 * 8";
            double a = Double.parseDouble(clean.substring(0, idx));
            double b = Double.parseDouble(clean.substring(idx + 1));
            double out;
            if (op == '+') out = a + b;
            else if (op == '-') out = a - b;
            else if (op == '*') out = a * b;
            else {
                if (b == 0) return "Error: bagi nol";
                out = a / b;
            }
            return "= " + formatNum(out);
        } catch (Exception e) {
            return "Format tidak valid (contoh: calc 15 + 25)";
        }
    }

    private static String formatNum(double val) {
        if (Double.isNaN(val) || Double.isInfinite(val)) return "Error";
        if (val == Math.rint(val) && Math.abs(val) < 1e12) {
            return String.valueOf((long) val);
        }
        return String.format(Locale.US, "%.6f", val).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    // ---- 3. WORKING CALCULATOR ----
    private static View buildCalculator(final Context act) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0A0F1C);
        root.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 10));

        final TextView historyTv = makeMuted(act, "");
        historyTv.setGravity(Gravity.END);
        historyTv.setSingleLine(true);
        historyTv.setEllipsize(TextUtils.TruncateAt.START);
        root.addView(historyTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView display = new TextView(act);
        display.setTypeface(OsBoxModels.fontBold());
        display.setText("0");
        display.setTextColor(Color.WHITE);
        display.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        display.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        display.setPadding(OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 6),
                OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 10));
        display.setSingleLine(true);
        root.addView(display);

        final String[] current = new String[]{"0"};
        final double[] acc = new double[]{0};
        final String[] pendingOp = new String[]{""};
        final boolean[] resetNext = new boolean[]{false};

        final String[][] keys = new String[][]{
                {"C", "⌫", "%", "÷"},
                {"7", "8", "9", "×"},
                {"4", "5", "6", "-"},
                {"1", "2", "3", "+"},
                {"±", "0", ".", "="}
        };

        for (String[] rowKeys : keys) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (final String key : rowKeys) {
                boolean isOp = "÷×-+=".contains(key);
                boolean isTop = "C⌫%".contains(key);
                int bg = "=".equals(key) ? 0xFF2563EB : isOp ? 0xFFD97706 : isTop ? 0xFF334155 : 0xFF1E293B;
                TextView btn = new TextView(act);
                btn.setTypeface(OsBoxModels.fontBold());
                btn.setText(key);
                btn.setTextColor(Color.WHITE);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                btn.setGravity(Gravity.CENTER);
                btn.setBackground(OsBoxModels.roundRect(act, bg, 12, 0x22FFFFFF, 1));
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if ("C".equals(key)) {
                            current[0] = "0";
                            acc[0] = 0;
                            pendingOp[0] = "";
                            resetNext[0] = false;
                            historyTv.setText("");
                        } else if ("⌫".equals(key)) {
                            if (current[0].length() > 1) {
                                current[0] = current[0].substring(0, current[0].length() - 1);
                            } else {
                                current[0] = "0";
                            }
                        } else if ("±".equals(key)) {
                            if (!"0".equals(current[0])) {
                                current[0] = current[0].startsWith("-")
                                        ? current[0].substring(1) : "-" + current[0];
                            }
                        } else if ("%".equals(key)) {
                            double val = safeParseDouble(current[0]);
                            current[0] = formatNum(val / 100.0);
                        } else if (".".equals(key)) {
                            if (resetNext[0]) {
                                current[0] = "0.";
                                resetNext[0] = false;
                            } else if (!current[0].contains(".")) {
                                current[0] += ".";
                            }
                        } else if ("÷×-+".contains(key)) {
                            double val = safeParseDouble(current[0]);
                            if (!pendingOp[0].isEmpty() && !resetNext[0]) {
                                acc[0] = applyCalcOp(acc[0], val, pendingOp[0]);
                                current[0] = formatNum(acc[0]);
                            } else {
                                acc[0] = val;
                            }
                            pendingOp[0] = key;
                            resetNext[0] = true;
                            historyTv.setText(formatNum(acc[0]) + " " + key);
                        } else if ("=".equals(key)) {
                            if (!pendingOp[0].isEmpty()) {
                                double rhs = safeParseDouble(current[0]);
                                double out = applyCalcOp(acc[0], rhs, pendingOp[0]);
                                historyTv.setText(formatNum(acc[0]) + " " + pendingOp[0] + " " + formatNum(rhs) + " =");
                                current[0] = formatNum(out);
                                pendingOp[0] = "";
                                resetNext[0] = true;
                            }
                        } else {
                            if (resetNext[0] || "0".equals(current[0])) {
                                current[0] = key;
                                resetNext[0] = false;
                            } else if (current[0].length() < 14) {
                                current[0] += key;
                            }
                        }
                        display.setText(current[0]);
                    }
                });
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                klp.setMargins(OsBoxModels.dp(act, 3), OsBoxModels.dp(act, 3),
                        OsBoxModels.dp(act, 3), OsBoxModels.dp(act, 3));
                row.addView(btn, klp);
            }
            root.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        return root;
    }

    private static double safeParseDouble(String s) {
        try { return Double.parseDouble(s); } catch (Exception e) { return 0; }
    }

    private static double applyCalcOp(double a, double b, String op) {
        if ("+".equals(op)) return a + b;
        if ("-".equals(op)) return a - b;
        if ("×".equals(op)) return a * b;
        if ("÷".equals(op)) return b == 0 ? Double.NaN : a / b;
        return b;
    }

    // ---- 4. PERSISTENT NOTES APP ----
    private static View buildNotes(final Context act) {
        final SharedPreferences prefs = act.getSharedPreferences(OsBoxModels.PREFS_NAME, Context.MODE_PRIVATE);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 10),
                OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 12));

        final EditText titleInput = new EditText(act);
        titleInput.setHint("Judul catatan...");
        titleInput.setHintTextColor(0x66FFFFFF);
        titleInput.setTextColor(Color.WHITE);
        titleInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleInput.setSingleLine(true);
        titleInput.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8));
        titleInput.setBackground(OsBoxModels.roundRect(act, 0xFF152238, 10, 0x22FFFFFF, 1));
        root.addView(titleInput);

        final EditText bodyInput = new EditText(act);
        bodyInput.setHint("Tulis isi catatan di sini...");
        bodyInput.setHintTextColor(0x66FFFFFF);
        bodyInput.setTextColor(Color.WHITE);
        bodyInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        bodyInput.setGravity(Gravity.TOP);
        bodyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        bodyInput.setMinLines(2);
        bodyInput.setMaxLines(4);
        bodyInput.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8));
        bodyInput.setBackground(OsBoxModels.roundRect(act, 0xFF152238, 10, 0x22FFFFFF, 1));
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        biLp.topMargin = OsBoxModels.dp(act, 6);
        root.addView(bodyInput, biLp);

        LinearLayout actionRow = new LinearLayout(act);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(0, OsBoxModels.dp(act, 6), 0, OsBoxModels.dp(act, 8));

        final LinearLayout listContainer = new LinearLayout(act);
        listContainer.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = new Runnable() {
            @Override
            public void run() {
                listContainer.removeAllViews();
                JSONArray arr = loadJsonArray(prefs, OsBoxModels.KEY_NOTES_JSON);
                if (arr.length() == 0) {
                    listContainer.addView(makeMuted(act, "Belum ada catatan tersimpan."));
                    return;
                }
                for (int i = arr.length() - 1; i >= 0; i--) {
                    final int idx = i;
                    final JSONObject obj = arr.optJSONObject(i);
                    if (obj == null) continue;
                    LinearLayout card = new LinearLayout(act);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                            OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8));
                    card.setBackground(OsBoxModels.roundRect(act, 0xFF132036, 12, 0x22F59E0B, 1));

                    LinearLayout top = new LinearLayout(act);
                    top.setGravity(Gravity.CENTER_VERTICAL);
                    TextView t = new TextView(act);
                    t.setTypeface(OsBoxModels.fontBold());
                    t.setText(obj.optString("title", "Catatan"));
                    t.setTextColor(0xFFFBBF24);
                    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    TextView del = new TextView(act);
                    del.setTypeface(OsBoxModels.fontBold());
                    del.setText("Hapus");
                    del.setTextColor(0xFFF87171);
                    del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                    del.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 4),
                            OsBoxModels.dp(act, 4), OsBoxModels.dp(act, 4));
                    del.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            JSONArray cur = loadJsonArray(prefs, OsBoxModels.KEY_NOTES_JSON);
                            JSONArray next = new JSONArray();
                            for (int j = 0; j < cur.length(); j++) {
                                if (j != idx) next.put(cur.opt(j));
                            }
                            prefs.edit().putString(OsBoxModels.KEY_NOTES_JSON, next.toString()).apply();
                            refreshRef[0].run();
                        }
                    });
                    top.addView(del);
                    card.addView(top);

                    TextView body = new TextView(act);
                    body.setTypeface(OsBoxModels.fontRegular());
                    body.setText(obj.optString("body", ""));
                    body.setTextColor(0xEEFFFFFF);
                    body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    card.addView(body);

                    card.addView(makeMuted(act, obj.optString("time", "")));

                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    clp.bottomMargin = OsBoxModels.dp(act, 6);
                    listContainer.addView(card, clp);
                }
            }
        };

        actionRow.addView(makeActionChip(act, "Simpan Catatan", 0xFFD97706, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String t = titleInput.getText().toString().trim();
                String b = bodyInput.getText().toString().trim();
                if (t.isEmpty() && b.isEmpty()) return;
                if (t.isEmpty()) t = "Catatan Baru";
                try {
                    JSONArray arr = loadJsonArray(prefs, OsBoxModels.KEY_NOTES_JSON);
                    JSONObject item = new JSONObject();
                    item.put("title", t);
                    item.put("body", b);
                    item.put("time", new SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(new Date()));
                    arr.put(item);
                    prefs.edit().putString(OsBoxModels.KEY_NOTES_JSON, arr.toString()).apply();
                    titleInput.setText("");
                    bodyInput.setText("");
                    refreshRef[0].run();
                } catch (Exception ignored) {
                }
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(actionRow);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(listContainer);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        refreshRef[0].run();
        return root;
    }

    // ---- 5. MINI FILE MANAGER ----
    private static View buildFiles(final Context act, final OsBoxHost host) {
        final SharedPreferences prefs = act.getSharedPreferences(OsBoxModels.PREFS_NAME, Context.MODE_PRIVATE);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 10),
                OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 12));

        root.addView(makeHeader(act, "Berkas · /OSBox/Desktop"));
        TextView pathNote = makeMuted(act, "Folder virtual & pintasan modul sistem");
        LinearLayout.LayoutParams pnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pnLp.bottomMargin = OsBoxModels.dp(act, 8);
        root.addView(pathNote, pnLp);

        LinearLayout addRow = new LinearLayout(act);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText newFileName = new EditText(act);
        newFileName.setHint("Buat file baru (mis: tugas.txt)");
        newFileName.setHintTextColor(0x66FFFFFF);
        newFileName.setTextColor(Color.WHITE);
        newFileName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        newFileName.setSingleLine(true);
        newFileName.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6),
                OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6));
        newFileName.setBackground(OsBoxModels.roundRect(act, 0xFF152238, 10, 0x22FFFFFF, 1));
        LinearLayout.LayoutParams nfLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nfLp.rightMargin = OsBoxModels.dp(act, 6);
        addRow.addView(newFileName, nfLp);

        final LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] reload = new Runnable[1];
        reload[0] = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                addFileRow(act, list, "[Folder] Dokumen & Catatan", "Buka aplikasi Catatan", 0xFFF59E0B,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) { host.streamApp(OsBoxModels.APP_NOTES, v); }
                        }, null);
                addFileRow(act, list, "[Folder] Aplikasi Android", "Daftar aplikasi terpasang", 0xFF8B5CF6,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) { host.streamApp(OsBoxModels.APP_ANDROID_APPS, v); }
                        }, null);
                addFileRow(act, list, "[Sistem] Diagnostik Jaringan", "Status Wi-Fi & MiFi", 0xFF14B8A6,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) { host.streamApp(OsBoxModels.APP_NETWORK, v); }
                        }, null);
                addFileRow(act, list, "[Sistem] Monitor Performa", "RAM, Penyimpanan & Baterai", 0xFF10B981,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) { host.streamApp(OsBoxModels.APP_MONITOR, v); }
                        }, null);

                JSONArray arr = loadJsonArray(prefs, OsBoxModels.KEY_FILES_JSON);
                for (int i = 0; i < arr.length(); i++) {
                    final int idx = i;
                    final String name = arr.optString(i, "file.txt");
                    addFileRow(act, list, "[File] " + name, "Ketuk untuk buka di Catatan", 0xFF38BDF8,
                            new View.OnClickListener() {
                                @Override public void onClick(View v) { host.streamApp(OsBoxModels.APP_NOTES, v); }
                            },
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    JSONArray cur = loadJsonArray(prefs, OsBoxModels.KEY_FILES_JSON);
                                    JSONArray next = new JSONArray();
                                    for (int j = 0; j < cur.length(); j++) {
                                        if (j != idx) next.put(cur.opt(j));
                                    }
                                    prefs.edit().putString(OsBoxModels.KEY_FILES_JSON, next.toString()).apply();
                                    reload[0].run();
                                }
                            });
                }
            }
        };

        addRow.addView(makeActionChip(act, "+ Buat", 0xFF0284C7, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String fn = newFileName.getText().toString().trim();
                if (fn.isEmpty()) return;
                JSONArray arr = loadJsonArray(prefs, OsBoxModels.KEY_FILES_JSON);
                arr.put(fn);
                prefs.edit().putString(OsBoxModels.KEY_FILES_JSON, arr.toString()).apply();
                newFileName.setText("");
                reload[0].run();
            }
        }));
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.bottomMargin = OsBoxModels.dp(act, 8);
        root.addView(addRow, arLp);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        reload[0].run();
        return root;
    }

    private static void addFileRow(Context ctx, LinearLayout parent, String title, String sub,
                                   int accent, View.OnClickListener click, View.OnClickListener onDelete) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(OsBoxModels.dp(ctx, 10), OsBoxModels.dp(ctx, 8),
                OsBoxModels.dp(ctx, 10), OsBoxModels.dp(ctx, 8));
        row.setBackground(OsBoxModels.roundRect(ctx, 0xFF132036, 10, 0x1EFFFFFF, 1));

        View dot = new View(ctx);
        dot.setBackground(OsBoxModels.roundRect(ctx, accent, 5, 0, 0));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                OsBoxModels.dp(ctx, 8), OsBoxModels.dp(ctx, 26));
        dlp.rightMargin = OsBoxModels.dp(ctx, 8);
        row.addView(dot, dlp);

        LinearLayout txt = new LinearLayout(ctx);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setTypeface(OsBoxModels.fontBold());
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        txt.addView(t);
        txt.addView(makeMuted(ctx, sub));
        row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (onDelete != null) {
            TextView del = new TextView(ctx);
            del.setTypeface(OsBoxModels.fontBold());
            del.setText("Hapus");
            del.setTextColor(0xFFF87171);
            del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            del.setPadding(OsBoxModels.dp(ctx, 6), OsBoxModels.dp(ctx, 4),
                    OsBoxModels.dp(ctx, 4), OsBoxModels.dp(ctx, 4));
            del.setOnClickListener(onDelete);
            row.addView(del);
        }

        row.setOnClickListener(click);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = OsBoxModels.dp(ctx, 6);
        parent.addView(row, rlp);
    }

    // ---- 6. SETTINGS & THEME ENGINE ----
    private static View buildSettings(final Context act, final OsBoxHost host) {
        final AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 12),
                OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 16));

        root.addView(makeHeader(act, "Pengaturan OS Box"));
        TextView tLbl = makeMuted(act, "TEMA WALLPAPER DESKTOP");
        LinearLayout.LayoutParams tlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlLp.topMargin = OsBoxModels.dp(act, 10);
        tlLp.bottomMargin = OsBoxModels.dp(act, 6);
        root.addView(tLbl, tlLp);

        LinearLayout themeRow1 = new LinearLayout(act);
        LinearLayout themeRow2 = new LinearLayout(act);
        themeRow1.setOrientation(LinearLayout.HORIZONTAL);
        themeRow2.setOrientation(LinearLayout.HORIZONTAL);

        int i = 0;
        for (final OsBoxModels.DesktopTheme th : OsBoxModels.getThemes()) {
            TextView tb = makeActionChip(act, th.name, th.bgBottom, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.applyTheme(th.id);
                    Toast.makeText(act, "Tema aktif: " + th.name, Toast.LENGTH_SHORT).show();
                }
            });
            tb.setBackground(OsBoxModels.gradientRect(act, th.bgBottom, th.accent, 12));
            LinearLayout.LayoutParams blp = makeRowChipLp(act, 42);
            blp.topMargin = OsBoxModels.dp(act, 3);
            blp.bottomMargin = OsBoxModels.dp(act, 3);
            if (i < 2) themeRow1.addView(tb, blp);
            else themeRow2.addView(tb, blp);
            i++;
        }
        root.addView(themeRow1);
        root.addView(themeRow2);

        // Animation toggle
        final TextView animBtn = makeActionChip(act,
                host.isAnimationsEnabled() ? "Animasi Streaming: ON" : "Animasi Streaming: OFF",
                host.isAnimationsEnabled() ? 0xFF15803D : 0xFF334155, null);
        animBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !host.isAnimationsEnabled();
                host.setAnimationsEnabled(next);
                animBtn.setText(next ? "Animasi Streaming: ON" : "Animasi Streaming: OFF");
                animBtn.setBackground(OsBoxModels.roundRect(act, next ? 0xFF15803D : 0xFF334155, 12, 0x28FFFFFF, 1));
            }
        });
        LinearLayout.LayoutParams alLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alLp.topMargin = OsBoxModels.dp(act, 12);
        alLp.bottomMargin = OsBoxModels.dp(act, 12);
        root.addView(animBtn, alLp);

        // Volume slider
        final TextView vLbl = makeMuted(act, "Volume Media");
        root.addView(vLbl);
        SeekBar vol = new SeekBar(act);
        if (am != null) {
            int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            vol.setMax(max);
            vol.setProgress(cur);
            vLbl.setText("Volume Media: " + Math.round((cur * 100f) / max) + "%");
            vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (fromUser) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
                        vLbl.setText("Volume Media: " + Math.round((progress * 100f) / Math.max(1, sb.getMax())) + "%");
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override public void onStopTrackingTouch(SeekBar sb) {}
            });
        }
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = OsBoxModels.dp(act, 12);
        root.addView(vol, slp);

        // System links
        LinearLayout sysRow = new LinearLayout(act);
        sysRow.setOrientation(LinearLayout.HORIZONTAL);
        sysRow.addView(makeActionChip(act, "Aksesibilitas", 0xFF1D4ED8, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                safeStart(act, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        }), makeRowChipLp(act, -1));
        sysRow.addView(makeActionChip(act, "Setelan HP", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                safeStart(act, new Intent(Settings.ACTION_SETTINGS));
            }
        }), makeRowChipLp(act, -1));
        root.addView(sysRow);

        return scrollWrap(act, root);
    }

    private static LinearLayout.LayoutParams makeRowChipLp(Context ctx, int heightDp) {
        int h = heightDp > 0 ? OsBoxModels.dp(ctx, heightDp) : ViewGroup.LayoutParams.WRAP_CONTENT;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h, 1f);
        lp.setMargins(OsBoxModels.dp(ctx, 3), 0, OsBoxModels.dp(ctx, 3), 0);
        return lp;
    }

    static void safeStart(Context act, Intent intent) {
        if (act == null || intent == null) return;
        try {
            if (!(act instanceof android.app.Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            act.startActivity(intent);
        } catch (Exception e) {
            try {
                Toast.makeText(act, "Tidak dapat membuka layar tersebut.", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {
            }
        }
    }

    private static JSONArray loadJsonArray(SharedPreferences prefs, String key) {
        try {
            String raw = prefs.getString(key, "[]");
            return new JSONArray(raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }
}
