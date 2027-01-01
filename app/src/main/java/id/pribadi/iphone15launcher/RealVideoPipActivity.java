package id.pribadi.iphone15launcher;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Rational;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * True visual Picture-in-Picture (PiP) video player activity.
 * Displays actual moving video inside Android's floating native mini window —
 * supports direct streams (.mp4/.m3u8/.webm), local videos via zero-permission picker,
 * and ANY video website shared from Chrome or other browsers.
 */
public class RealVideoPipActivity extends Activity {

    public static final String EXTRA_URL = "extra_video_url";
    public static final String EXTRA_AUTO_ENTER_PIP = "extra_auto_enter_pip";
    private static final int REQ_PICK_VIDEO = 701;
    private static final String ACTION_PIP_CONTROL = BuildConfig.APPLICATION_ID + ".ACTION_REAL_PIP_CONTROL";
    private static final String EXTRA_CONTROL_CMD = "cmd";
    private static final int CMD_TOGGLE_PLAY = 1;

    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s\"'<>]+");

    private enum Mode { IDLE, NATIVE_VIDEO, WEB_VIDEO }

    private LinearLayout rootLayout;
    private LinearLayout headerBar;
    private LinearLayout inputBar;
    private LinearLayout bottomBar;
    private EditText urlInput;
    private FrameLayout stageLayout;
    private VideoView videoView;
    private WebView webView;
    private View customFullscreenView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private LinearLayout smartEmptyCard;
    private TextView smartDetectedTv;
    private TextView statusTv;
    private TextView enterPipBtn;
    private TextView playPauseBtn;

    private Mode currentMode = Mode.IDLE;
    private boolean isPlayingVideo = false;
    private boolean hasLoadedMedia = false;
    private boolean autoEnterPipRequested = false;
    private int videoWidth = 16;
    private int videoHeight = 9;
    private boolean receiverRegistered = false;

    private final BroadcastReceiver pipActionReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !ACTION_PIP_CONTROL.equals(intent.getAction())) return;
            int cmd = intent.getIntExtra(EXTRA_CONTROL_CMD, 0);
            if (cmd == CMD_TOGGLE_PLAY) {
                togglePlayback();
            }
        }
    };

    private int dp(int val) {
        return OsBoxModels.dp(this, val);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        configureEdgeToEdge();
        buildUi();
        registerPipReceiver();
        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void configureEdgeToEdge() {
        try {
            Window window = getWindow();
            if (window == null) return;
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.BLACK);
            window.setNavigationBarColor(Color.BLACK);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false);
            }
        } catch (Exception ignored) {
        }
    }

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            rootLayout.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    if (isInPictureInPictureMode()) {
                        v.setPadding(0, 0, 0, 0);
                    } else {
                        android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                        v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
                    }
                    return insets;
                }
            });
        }

        // Top header bar (hidden automatically inside mini PiP window)
        headerBar = new LinearLayout(this);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setPadding(dp(12), dp(8), dp(12), dp(6));
        headerBar.setBackgroundColor(0xFF0F172A);

        TextView titleTv = new TextView(this);
        titleTv.setTypeface(OsBoxModels.fontBold());
        titleTv.setText("Video Mini (PiP Asli)");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        headerBar.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView manualToggleBtn = makeChip("Link?", 0x26FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (inputBar != null) {
                    boolean show = inputBar.getVisibility() != View.VISIBLE;
                    inputBar.setVisibility(show ? View.VISIBLE : View.GONE);
                }
            }
        });
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        mtLp.rightMargin = dp(6);
        headerBar.addView(manualToggleBtn, mtLp);

        TextView closeBtn = makeChip("Tutup", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        headerBar.addView(closeBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        rootLayout.addView(headerBar);

        // Optional URL bar — HIDDEN by default so users never feel confused
        inputBar = new LinearLayout(this);
        inputBar.setOrientation(LinearLayout.HORIZONTAL);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        inputBar.setPadding(dp(10), dp(6), dp(10), dp(8));
        inputBar.setBackgroundColor(0xFF111827);
        inputBar.setVisibility(View.GONE);

        urlInput = new EditText(this);
        urlInput.setHint("Opsional: tempel link https://...");
        urlInput.setHintTextColor(0x88FFFFFF);
        urlInput.setTextColor(Color.WHITE);
        urlInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        urlInput.setSingleLine(true);
        urlInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        urlInput.setBackground(OsBoxModels.roundRect(this, 0xFF1E293B, 12, 0x33FFFFFF, 1));
        urlInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    openFromInput();
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams uiLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        uiLp.rightMargin = dp(6);
        inputBar.addView(urlInput, uiLp);

        TextView pasteBtn = makeChip("Tempel", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pasteAndOpen();
            }
        });
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        pbLp.rightMargin = dp(6);
        inputBar.addView(pasteBtn, pbLp);

        TextView goBtn = makeChip("Putar", 0xFF2563EB, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFromInput();
            }
        });
        inputBar.addView(goBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        rootLayout.addView(inputBar);

        // Video stage (fills 100% of screen inside mini PiP window)
        stageLayout = new FrameLayout(this);
        stageLayout.setBackgroundColor(Color.BLACK);

        smartEmptyCard = new LinearLayout(this);
        smartEmptyCard.setOrientation(LinearLayout.VERTICAL);
        smartEmptyCard.setGravity(Gravity.CENTER);
        smartEmptyCard.setPadding(dp(24), dp(24), dp(24), dp(24));

        smartDetectedTv = new TextView(this);
        smartDetectedTv.setTypeface(OsBoxModels.fontBold());
        smartDetectedTv.setText("PiP Otomatis Siap");
        smartDetectedTv.setTextColor(Color.WHITE);
        smartDetectedTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        smartDetectedTv.setGravity(Gravity.CENTER);
        smartEmptyCard.addView(smartDetectedTv);

        TextView smartSubTv = new TextView(this);
        smartSubTv.setText("Tanpa perlu salin link. Ketuk tombol di bawah untuk langsung mengecilkan video yang sedang diputar atau pilih video dari HP.");
        smartSubTv.setTextColor(0xB3FFFFFF);
        smartSubTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        smartSubTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssLp.topMargin = dp(8);
        ssLp.bottomMargin = dp(18);
        smartEmptyCard.addView(smartSubTv, ssLp);

        TextView autoPipNowBtn = makeChip("Jadikan Video Aktif PiP", 0xFF16A34A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SmartAutoPipEngine.launch(RealVideoPipActivity.this, "", "", false);
                finish();
            }
        });
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        apLp.bottomMargin = dp(10);
        smartEmptyCard.addView(autoPipNowBtn, apLp);

        TextView galleryPipBtn = makeChip("Pilih Video dari Galeri HP", 0xFF0F766E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickLocalVideo();
            }
        });
        smartEmptyCard.addView(galleryPipBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        stageLayout.addView(smartEmptyCard, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        videoView = new VideoView(this);
        videoView.setVisibility(View.GONE);
        FrameLayout.LayoutParams vvLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        vvLp.gravity = Gravity.CENTER;
        stageLayout.addView(videoView, vvLp);
        setupVideoViewListeners();

        rootLayout.addView(stageLayout, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom control bar (hidden automatically in PiP mode)
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(dp(12), dp(8), dp(12), dp(10));
        bottomBar.setBackgroundColor(0xFF0F172A);

        statusTv = new TextView(this);
        statusTv.setText("Siap memutar video di jendela mini.");
        statusTv.setTextColor(0xAAFFFFFF);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        statusTv.setPadding(dp(2), 0, dp(2), dp(8));
        bottomBar.addView(statusTv);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView pickBtn = makeChip("Pilih Video HP", 0xFF0F766E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickLocalVideo();
            }
        });
        LinearLayout.LayoutParams pkLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        pkLp.rightMargin = dp(6);
        actionRow.addView(pickBtn, pkLp);

        playPauseBtn = makeChip("Play / Jeda", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlayback();
            }
        });
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(0, dp(48), 0.9f);
        ppLp.rightMargin = dp(6);
        actionRow.addView(playPauseBtn, ppLp);

        enterPipBtn = makeChip("Masuk PiP", 0xFF16A34A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                enterPipNow();
            }
        });
        actionRow.addView(enterPipBtn, new LinearLayout.LayoutParams(0, dp(48), 1f));

        bottomBar.addView(actionRow);
        rootLayout.addView(bottomBar);

        setContentView(rootLayout);
    }

    private TextView makeChip(String text, int color, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setTypeface(OsBoxModels.fontBold());
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(6), dp(12), dp(6));
        tv.setMinHeight(dp(44));
        tv.setBackground(OsBoxModels.roundRect(this, color, 12, 0x26FFFFFF, 1));
        tv.setOnClickListener(click);
        return tv;
    }

    private void setupVideoViewListeners() {
        videoView.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer mp) {
                try {
                    int w = mp.getVideoWidth();
                    int h = mp.getVideoHeight();
                    if (w > 0 && h > 0) {
                        videoWidth = w;
                        videoHeight = h;
                    }
                    mp.setLooping(false);
                } catch (Exception ignored) {
                }
                hasLoadedMedia = true;
                isPlayingVideo = true;
                smartEmptyCard.setVisibility(View.GONE);
                videoView.start();
                statusTv.setText("Video aktif — ketuk \"Masuk PiP\" atau tekan Home untuk jendela mini.");
                updatePipParams(false);
                if (autoEnterPipRequested && !isInPictureInPictureMode()) {
                    autoEnterPipRequested = false;
                    enterPipNow();
                }
            }
        });
        videoView.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer mp) {
                isPlayingVideo = false;
                statusTv.setText("Video selesai.");
                updatePipParams(false);
            }
        });
        videoView.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer mp, int what, int extra) {
                isPlayingVideo = false;
                statusTv.setText("Gagal memutar video langsung. Coba bagikan link halaman webnya.");
                Toast.makeText(RealVideoPipActivity.this,
                        "Format video tidak didukung langsung oleh pemutar bawaan.", Toast.LENGTH_SHORT).show();
                return true;
            }
        });
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        String type = intent.getType();

        if (Intent.ACTION_SEND.equals(action) && type != null) {
            if (type.startsWith("video/")) {
                Uri stream = extractStreamUri(intent);
                if (stream != null) {
                    playLocalOrStreamUri(stream, "Video dari aplikasi lain");
                    return;
                }
            } else if (type.startsWith("text/")) {
                CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (shared != null) {
                    String foundUrl = extractFirstHttpUrl(shared.toString());
                    if (!TextUtils.isEmpty(foundUrl)) {
                        urlInput.setText(foundUrl);
                        loadUrlSmart(foundUrl);
                        return;
                    }
                }
            }
        }

        autoEnterPipRequested = intent.getBooleanExtra(EXTRA_AUTO_ENTER_PIP, false);
        String explicitUrl = intent.getStringExtra(EXTRA_URL);
        if (!TextUtils.isEmpty(explicitUrl)) {
            String safe = extractFirstHttpUrl(explicitUrl);
            if (!TextUtils.isEmpty(safe)) {
                urlInput.setText(safe);
                loadUrlSmart(safe);
                return;
            }
        }
        refreshSmartEmptyLabel();
    }

    private void refreshSmartEmptyLabel() {
        if (smartDetectedTv == null) return;
        String fg = QuickAssistAccessibilityService.getCurrentForegroundPackage();
        VideoPlaybackDetector.DetectedSession s =
                VideoPlaybackDetector.detectPlayingVideoSession(this, fg);
        if (s != null) {
            smartDetectedTv.setText(TextUtils.isEmpty(s.title)
                    ? "Video aktif di " + s.appName
                    : s.appName + " · " + s.title);
        } else {
            smartDetectedTv.setText("PiP Otomatis Siap");
        }
    }

    private Uri extractStreamUri(Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            }
            @SuppressWarnings("deprecation")
            Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            return u;
        } catch (Exception e) {
            return null;
        }
    }

    private String extractFirstHttpUrl(String raw) {
        if (TextUtils.isEmpty(raw)) return "";
        String trimmed = raw.trim();
        Matcher m = URL_PATTERN.matcher(trimmed);
        if (m.find()) {
            return m.group();
        }
        if (trimmed.startsWith("www.") || (trimmed.contains(".") && !trimmed.contains(" "))) {
            return "https://" + trimmed;
        }
        return "";
    }

    private void pasteAndOpen() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData cd = cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null) {
                    String text = cd.getItemAt(0).getText().toString();
                    String url = extractFirstHttpUrl(text);
                    if (!TextUtils.isEmpty(url)) {
                        urlInput.setText(url);
                        loadUrlSmart(url);
                        return;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        Toast.makeText(this, "Tidak ada link https:// di clipboard.", Toast.LENGTH_SHORT).show();
    }

    private void openFromInput() {
        hideKeyboard();
        String raw = urlInput.getText() != null ? urlInput.getText().toString() : "";
        String url = extractFirstHttpUrl(raw);
        if (TextUtils.isEmpty(url)) {
            Toast.makeText(this, "Masukkan link situs atau video yang valid (https://...).", Toast.LENGTH_SHORT).show();
            return;
        }
        urlInput.setText(url);
        loadUrlSmart(url);
    }

    private boolean isDirectVideoUrl(String url) {
        if (TextUtils.isEmpty(url)) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        int q = lower.indexOf('?');
        String path = q >= 0 ? lower.substring(0, q) : lower;
        return path.endsWith(".mp4")
                || path.endsWith(".m3u8")
                || path.endsWith(".webm")
                || path.endsWith(".mov")
                || path.endsWith(".mkv")
                || path.endsWith(".3gp");
    }

    private void loadUrlSmart(String url) {
        if (isDirectVideoUrl(url)) {
            playLocalOrStreamUri(Uri.parse(url), "Memuat stream video...");
        } else {
            loadWebUrl(url);
        }
    }

    private void playLocalOrStreamUri(Uri uri, String label) {
        destroyWebViewOnly();
        currentMode = Mode.NATIVE_VIDEO;
        hasLoadedMedia = true;
        isPlayingVideo = true;
        smartEmptyCard.setVisibility(View.GONE);
        videoView.setVisibility(View.VISIBLE);
        statusTv.setText(label);
        try {
            videoView.setVideoURI(uri);
            videoView.requestFocus();
            videoView.start();
        } catch (Exception e) {
            statusTv.setText("Gagal membuka video.");
            Toast.makeText(this, "Tidak bisa memutar file/link video ini.", Toast.LENGTH_SHORT).show();
        }
        updatePipParams(false);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void loadWebUrl(String url) {
        stopNativeVideoOnly();
        currentMode = Mode.WEB_VIDEO;
        hasLoadedMedia = true;
        isPlayingVideo = true;
        smartEmptyCard.setVisibility(View.GONE);
        ensureWebView();
        webView.setVisibility(View.VISIBLE);
        statusTv.setText("Memuat situs — putar videonya lalu ketuk \"Masuk PiP\".");
        try {
            webView.loadUrl(url);
        } catch (Exception e) {
            statusTv.setText("Gagal memuat halaman.");
        }
        updatePipParams(false);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void ensureWebView() {
        if (webView != null) return;
        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setJavaScriptCanOpenWindowsAutomatically(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        try {
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        } catch (Exception ignored) {
        }

        webView.setBackgroundColor(Color.BLACK);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request != null ? request.getUrl() : null;
                if (u == null) return true;
                String scheme = u.getScheme() != null ? u.getScheme().toLowerCase(Locale.ROOT) : "";
                return !("http".equals(scheme) || "https".equals(scheme));
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customFullscreenView != null) {
                    if (callback != null) callback.onCustomViewHidden();
                    return;
                }
                customFullscreenView = view;
                customViewCallback = callback;
                if (webView != null) webView.setVisibility(View.GONE);
                stageLayout.addView(customFullscreenView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override
            public void onHideCustomView() {
                detachCustomFullscreenView();
            }
        });
        stageLayout.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void detachCustomFullscreenView() {
        if (customFullscreenView != null) {
            try {
                stageLayout.removeView(customFullscreenView);
            } catch (Exception ignored) {
            }
            customFullscreenView = null;
        }
        if (customViewCallback != null) {
            try {
                customViewCallback.onCustomViewHidden();
            } catch (Exception ignored) {
            }
            customViewCallback = null;
        }
        if (webView != null && currentMode == Mode.WEB_VIDEO) {
            webView.setVisibility(View.VISIBLE);
        }
    }

    private void pickLocalVideo() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("video/*");
            pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(pick, REQ_PICK_VIDEO);
        } catch (Exception e) {
            Toast.makeText(this, "Pemilih video tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_VIDEO && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                playLocalOrStreamUri(uri, "Memutar video lokal...");
            }
        }
    }

    private void togglePlayback() {
        if (currentMode == Mode.NATIVE_VIDEO) {
            try {
                if (videoView.isPlaying()) {
                    videoView.pause();
                    isPlayingVideo = false;
                } else {
                    videoView.start();
                    isPlayingVideo = true;
                }
            } catch (Exception ignored) {
            }
        } else if (currentMode == Mode.WEB_VIDEO && webView != null) {
            final String js = "(function(){var v=document.querySelector('video');if(!v)return 'none';"
                    + "if(v.paused){v.play();return 'playing';}else{v.pause();return 'paused';}})();";
            try {
                webView.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        if (value != null && value.contains("playing")) {
                            isPlayingVideo = true;
                        } else if (value != null && value.contains("paused")) {
                            isPlayingVideo = false;
                        }
                        updatePipParams(false);
                    }
                });
            } catch (Exception ignored) {
            }
        }
        updatePipParams(false);
    }

    private void applyWebPipTheaterMode(boolean enable) {
        if (currentMode != Mode.WEB_VIDEO || webView == null) return;
        String js;
        if (enable) {
            js = "(function(){var vs=document.querySelectorAll('video');if(!vs||!vs.length)return;"
                    + "var best=vs[0],area=0;for(var i=0;i<vs.length;i++){var r=vs[i].getBoundingClientRect();"
                    + "var a=r.width*r.height;if(a>area){area=a;best=vs[i];}}"
                    + "if(!best.dataset.origStyle){best.dataset.origStyle=best.getAttribute('style')||'';}"
                    + "best.style.cssText='position:fixed!important;inset:0!important;width:100vw!important;"
                    + "height:100vh!important;z-index:2147483647!important;background:#000!important;object-fit:contain!important;';"
                    + "document.documentElement.style.overflow='hidden';document.body.style.overflow='hidden';"
                    + "window.__pipActiveVideo=best;})();";
        } else {
            js = "(function(){var v=window.__pipActiveVideo;if(v){v.setAttribute('style',v.dataset.origStyle||'');"
                    + "delete v.dataset.origStyle;window.__pipActiveVideo=null;}"
                    + "document.documentElement.style.overflow='';document.body.style.overflow='';})();";
        }
        try {
            webView.evaluateJavascript(js, null);
        } catch (Exception ignored) {
        }
    }

    private boolean supportsPip() {
        try {
            return getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
        } catch (Exception e) {
            return false;
        }
    }

    private void enterPipNow() {
        if (!supportsPip()) {
            Toast.makeText(this, "Perangkat ini tidak mendukung Picture-in-Picture.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!hasLoadedMedia) {
            Toast.makeText(this, "Pilih video atau buka link situs terlebih dahulu.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            hideKeyboard();
            applyWebPipTheaterMode(true);
            PictureInPictureParams params = buildPipParams();
            enterPictureInPictureMode(params);
        } catch (IllegalStateException | SecurityException e) {
            applyWebPipTheaterMode(false);
            Toast.makeText(this,
                    "PiP ditolak sistem. Pastikan izin Picture-in-Picture aktif di Pengaturan aplikasi.",
                    Toast.LENGTH_LONG).show();
        } catch (Exception ignored) {
            applyWebPipTheaterMode(false);
        }
    }

    private PictureInPictureParams buildPipParams() {
        float ratio = (videoHeight > 0) ? ((float) videoWidth / (float) videoHeight) : (16f / 9f);
        // Clamp strictly within Android's required PiP aspect ratio bounds (0.42 - 2.39)
        if (ratio < 0.45f) ratio = 0.45f;
        if (ratio > 2.35f) ratio = 2.35f;
        int rw = Math.round(ratio * 100f);
        int rh = 100;

        ArrayList<RemoteAction> actions = new ArrayList<>();
        Intent ctrl = new Intent(ACTION_PIP_CONTROL);
        ctrl.setPackage(getPackageName());
        ctrl.putExtra(EXTRA_CONTROL_CMD, CMD_TOGGLE_PLAY);
        PendingIntent pi = PendingIntent.getBroadcast(
                this,
                CMD_TOGGLE_PLAY,
                ctrl,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        int iconRes = isPlayingVideo
                ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play;
        String label = isPlayingVideo ? "Jeda" : "Putar";
        actions.add(new RemoteAction(Icon.createWithResource(this, iconRes), label, label, pi));

        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(rw, rh))
                .setActions(actions);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(hasLoadedMedia && isPlayingVideo);
        }
        return builder.build();
    }

    private void updatePipParams(boolean ignoreErrors) {
        if (!supportsPip()) return;
        try {
            setPictureInPictureParams(buildPipParams());
        } catch (Exception e) {
            if (!ignoreErrors) {
                // Ignore quietly on restricted OEM states.
            }
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (hasLoadedMedia && isPlayingVideo && !isInPictureInPictureMode()) {
            enterPipNow();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPip, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPip, newConfig);
        int vis = isInPip ? View.GONE : View.VISIBLE;
        if (headerBar != null) headerBar.setVisibility(vis);
        if (inputBar != null) inputBar.setVisibility(vis);
        if (bottomBar != null) bottomBar.setVisibility(vis);
        if (rootLayout != null) {
            if (isInPip) {
                rootLayout.setPadding(0, 0, 0, 0);
            } else {
                rootLayout.requestApplyInsets();
            }
        }
        applyWebPipTheaterMode(isInPip);
    }

    private void registerPipReceiver() {
        if (receiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter(ACTION_PIP_CONTROL);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(pipActionReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(pipActionReceiver, f);
            }
            receiverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && urlInput != null) {
                imm.hideSoftInputFromWindow(urlInput.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
    }

    private void stopNativeVideoOnly() {
        try {
            if (videoView != null) {
                videoView.stopPlayback();
                videoView.setVisibility(View.GONE);
            }
        } catch (Exception ignored) {
        }
    }

    private void destroyWebViewOnly() {
        detachCustomFullscreenView();
        if (webView != null) {
            try {
                webView.onPause();
                webView.stopLoading();
                webView.loadUrl("about:blank");
                stageLayout.removeView(webView);
                webView.destroy();
            } catch (Exception ignored) {
            }
            webView = null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Do NOT pause video when entering PiP mode!
        if (!isInPictureInPictureMode()) {
            try {
                if (currentMode == Mode.NATIVE_VIDEO && videoView != null && videoView.isPlaying()) {
                    videoView.pause();
                    isPlayingVideo = false;
                }
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(pipActionReceiver);
            } catch (Exception ignored) {
            }
            receiverRegistered = false;
        }
        stopNativeVideoOnly();
        destroyWebViewOnly();
        super.onDestroy();
    }
}
