package id.pribadi.iphone15launcher;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Draggable, focusable, maximizable, minimizable floating desktop window
 * with smooth OS Box "streaming" entrance and exit animations.
 */
final class OsBoxWindowView extends LinearLayout {

    interface WindowListener {
        void onFocus(OsBoxWindowView win);
        void onMinimize(OsBoxWindowView win);
        void onClose(OsBoxWindowView win);
        void onToggleMaximize(OsBoxWindowView win);
    }

    final String windowId;
    final String appId;
    final String windowTitle;
    final WindowListener listener;

    private final FrameLayout contentContainer;
    private final LinearLayout titleBar;
    private final View liveStreamDot;
    private final TextView titleView;
    private final View maxBtn;
    private final View resizeHandle;

    boolean minimized = false;
    boolean maximized = false;
    boolean focused = true;

    int savedX;
    int savedY;
    int savedW;
    int savedH;

    private float dragDownRawX;
    private float dragDownRawY;
    private int dragStartLeft;
    private int dragStartTop;
    private boolean isDragging;

    private float resizeDownRawX;
    private float resizeDownRawY;
    private int resizeStartW;
    private int resizeStartH;

    Runnable onTickCallback;
    Runnable onDestroyCallback;

    OsBoxWindowView(Context ctx, String windowId, String appId, String title,
                    int iconStart, int iconEnd, WindowListener listener) {
        super(ctx);
        this.windowId = windowId;
        this.appId = appId;
        this.windowTitle = title;
        this.listener = listener;

        setOrientation(VERTICAL);
        setClickable(true);
        setElevation(OsBoxModels.dp(ctx, 14));
        setBackground(OsBoxModels.roundRect(ctx, 0xEE0D1526, 18, 0x66FFFFFF, OsBoxModels.dp(ctx, 1)));
        setClipToOutline(true);

        // Title bar (draggable chrome + macOS-style traffic light dots)
        titleBar = new LinearLayout(ctx);
        titleBar.setOrientation(HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.setPadding(OsBoxModels.dp(ctx, 10), 0, OsBoxModels.dp(ctx, 8), 0);
        titleBar.setBackgroundColor(0xFF152238);

        // 48dp accessible hit targets wrapping crisp 13dp dots
        titleBar.addView(makeTrafficButton(ctx, 0xFFFF5F57, "Tutup jendela", new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (OsBoxWindowView.this.listener != null) {
                    OsBoxWindowView.this.listener.onClose(OsBoxWindowView.this);
                }
            }
        }));
        titleBar.addView(makeTrafficButton(ctx, 0xFFFEBC2E, "Kecilkan ke dock", new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (OsBoxWindowView.this.listener != null) {
                    OsBoxWindowView.this.listener.onMinimize(OsBoxWindowView.this);
                }
            }
        }));
        maxBtn = makeTrafficButton(ctx, 0xFF28C840, "Perbesar jendela", new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (OsBoxWindowView.this.listener != null) {
                    OsBoxWindowView.this.listener.onToggleMaximize(OsBoxWindowView.this);
                }
            }
        });
        titleBar.addView(maxBtn);

        View miniIcon = OsBoxModels.createAppIcon(ctx, appId, iconStart, iconEnd);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                OsBoxModels.dp(ctx, 18), OsBoxModels.dp(ctx, 18));
        icLp.leftMargin = OsBoxModels.dp(ctx, 4);
        icLp.rightMargin = OsBoxModels.dp(ctx, 6);
        titleBar.addView(miniIcon, icLp);

        titleView = new TextView(ctx);
        titleView.setTypeface(OsBoxModels.fontBold());
        titleView.setText(title);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleBar.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        liveStreamDot = new View(ctx);
        liveStreamDot.setBackground(OsBoxModels.roundRect(ctx, 0xFF38BDF8, 6, 0, 0));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                OsBoxModels.dp(ctx, 7), OsBoxModels.dp(ctx, 7));
        dotLp.leftMargin = OsBoxModels.dp(ctx, 6);
        titleBar.addView(liveStreamDot, dotLp);

        TextView streamTag = new TextView(ctx);
        streamTag.setTypeface(OsBoxModels.fontMedium());
        streamTag.setText("OS");
        streamTag.setTextColor(0xAA38BDF8);
        streamTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.leftMargin = OsBoxModels.dp(ctx, 4);
        stLp.rightMargin = OsBoxModels.dp(ctx, 4);
        titleBar.addView(streamTag, stLp);

        addView(titleBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, OsBoxModels.dp(ctx, 44)));

        View hairline = new View(ctx);
        hairline.setBackgroundColor(0x22FFFFFF);
        addView(hairline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Main app content container + corner resize grip overlay
        FrameLayout bodyWrap = new FrameLayout(ctx);
        contentContainer = new FrameLayout(ctx);
        bodyWrap.addView(contentContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        resizeHandle = new View(ctx);
        resizeHandle.setContentDescription("Ubah ukuran jendela");
        resizeHandle.setBackground(OsBoxModels.roundRect(ctx, 0x4438BDF8, 4, 0, 0));
        FrameLayout.LayoutParams rhLp = new FrameLayout.LayoutParams(
                OsBoxModels.dp(ctx, 18), OsBoxModels.dp(ctx, 18));
        rhLp.gravity = Gravity.BOTTOM | Gravity.END;
        rhLp.rightMargin = OsBoxModels.dp(ctx, 4);
        rhLp.bottomMargin = OsBoxModels.dp(ctx, 4);
        bodyWrap.addView(resizeHandle, rhLp);

        addView(bodyWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setupDragOnTitleBar();
        setupResizeHandle();
    }

    private View makeTrafficButton(Context ctx, int color, String desc, OnClickListener click) {
        FrameLayout hit = new FrameLayout(ctx);
        hit.setContentDescription(desc);
        hit.setMinimumWidth(OsBoxModels.dp(ctx, 30));
        hit.setMinimumHeight(OsBoxModels.dp(ctx, 44));
        View dot = new View(ctx);
        dot.setBackground(OsBoxModels.roundRect(ctx, color, 8, 0x33000000, 1));
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                OsBoxModels.dp(ctx, 13), OsBoxModels.dp(ctx, 13));
        dlp.gravity = Gravity.CENTER;
        hit.addView(dot, dlp);
        hit.setOnClickListener(click);
        return hit;
    }

    private void setupDragOnTitleBar() {
        titleBar.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (maximized) {
                    if (event.getAction() == MotionEvent.ACTION_DOWN && listener != null) {
                        listener.onFocus(OsBoxWindowView.this);
                    }
                    return false;
                }
                ViewGroup parent = (ViewGroup) getParent();
                if (parent == null) return false;
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
                if (lp == null) return false;

                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (listener != null) listener.onFocus(OsBoxWindowView.this);
                        dragDownRawX = event.getRawX();
                        dragDownRawY = event.getRawY();
                        dragStartLeft = lp.leftMargin;
                        dragStartTop = lp.topMargin;
                        isDragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - dragDownRawX;
                        float dy = event.getRawY() - dragDownRawY;
                        if (!isDragging && Math.hypot(dx, dy) > OsBoxModels.dp(getContext(), 5)) {
                            isDragging = true;
                        }
                        if (isDragging) {
                            int maxL = Math.max(0, parent.getWidth() - OsBoxModels.dp(getContext(), 80));
                            int maxT = Math.max(0, parent.getHeight() - OsBoxModels.dp(getContext(), 48));
                            int newL = Math.max(-lp.width + OsBoxModels.dp(getContext(), 80),
                                    Math.min(maxL, dragStartLeft + Math.round(dx)));
                            int newT = Math.max(0, Math.min(maxT, dragStartTop + Math.round(dy)));
                            lp.leftMargin = newL;
                            lp.topMargin = newT;
                            savedX = newL;
                            savedY = newT;
                            setLayoutParams(lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!isDragging) {
                            v.performClick();
                        }
                        isDragging = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void setupResizeHandle() {
        resizeHandle.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (maximized) return false;
                ViewGroup parent = (ViewGroup) getParent();
                if (parent == null) return false;
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
                if (lp == null) return false;

                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (listener != null) listener.onFocus(OsBoxWindowView.this);
                        resizeDownRawX = event.getRawX();
                        resizeDownRawY = event.getRawY();
                        resizeStartW = lp.width;
                        resizeStartH = lp.height;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - resizeDownRawX);
                        int dy = Math.round(event.getRawY() - resizeDownRawY);
                        int minW = OsBoxModels.dp(getContext(), 220);
                        int minH = OsBoxModels.dp(getContext(), 200);
                        int maxW = Math.max(minW, parent.getWidth() - lp.leftMargin);
                        int maxH = Math.max(minH, parent.getHeight() - lp.topMargin);
                        lp.width = Math.max(minW, Math.min(maxW, resizeStartW + dx));
                        lp.height = Math.max(minH, Math.min(maxH, resizeStartH + dy));
                        savedW = lp.width;
                        savedH = lp.height;
                        setLayoutParams(lp);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.performClick();
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && listener != null) {
            listener.onFocus(this);
        }
        return super.onInterceptTouchEvent(ev);
    }

    void setContentView(View content) {
        contentContainer.removeAllViews();
        contentContainer.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void setFocusedState(boolean isFocused) {
        this.focused = isFocused;
        Context ctx = getContext();
        int border = isFocused ? 0x9938BDF8 : 0x33FFFFFF;
        int strokeW = isFocused ? Math.max(2, OsBoxModels.dp(ctx, 1)) : 1;
        setBackground(OsBoxModels.roundRect(ctx, isFocused ? 0xF20D1526 : 0xDD0A101D,
                maximized ? 0 : 18, border, maximized ? 0 : strokeW));
        titleBar.setBackgroundColor(isFocused ? 0xFF172844 : 0xFF101929);
        titleView.setAlpha(isFocused ? 1f : 0.72f);
        liveStreamDot.setBackground(OsBoxModels.roundRect(
                ctx, isFocused ? 0xFF22C55E : 0xFF64748B, 6, 0, 0));
        setElevation(OsBoxModels.dp(ctx, isFocused ? 18 : 6));
    }

    void setMaximizedVisual(boolean max) {
        this.maximized = max;
        resizeHandle.setVisibility(max ? View.GONE : View.VISIBLE);
        maxBtn.setContentDescription(max ? "Kembalikan ukuran jendela" : "Perbesar jendela");
        setFocusedState(focused);
    }

    void playStreamIn(float originOffsetX, float originOffsetY, boolean animated) {
        if (!animated) {
            setAlpha(1f);
            setScaleX(1f);
            setScaleY(1f);
            setTranslationX(0f);
            setTranslationY(0f);
            return;
        }
        setAlpha(0f);
        setScaleX(0.32f);
        setScaleY(0.32f);
        setTranslationX(originOffsetX);
        setTranslationY(originOffsetY);
        animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .translationY(0f)
                .setDuration(260)
                .setInterpolator(new OvershootInterpolator(0.75f))
                .start();
        // Pulse the green streaming dot once
        liveStreamDot.setScaleX(1.8f);
        liveStreamDot.setScaleY(1.8f);
        liveStreamDot.animate().scaleX(1f).scaleY(1f).setDuration(350).start();
    }

    void playCloseOut(boolean animated, final Runnable onDone) {
        if (!animated) {
            if (onDone != null) onDone.run();
            return;
        }
        animate()
                .alpha(0f)
                .scaleX(0.72f)
                .scaleY(0.72f)
                .setDuration(150)
                .withEndAction(onDone)
                .start();
    }
}
