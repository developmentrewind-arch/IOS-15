package id.pribadi.iphone15launcher;

import android.content.Context;
import android.graphics.Color;
import android.text.InputType;
import android.text.TextUtils;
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
import android.widget.TextView;
import com.google.firebase.ai.type.Content;
import java.util.ArrayList;
import java.util.List;

/**
 * Interactive Gemini AI chat window streamed inside OS Box (and launched from Hub).
 */
final class OsBoxAiAssistantView {

    private OsBoxAiAssistantView() {}

    static View build(final Context act, final OsBoxWindowView win) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0A0F1C);
        root.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 10));

        final List<Content> history = new ArrayList<>();
        final GeminiAiClient.Cancellable[] activeCall = new GeminiAiClient.Cancellable[1];

        // Header strip
        LinearLayout topRow = new LinearLayout(act);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trLp.bottomMargin = OsBoxModels.dp(act, 6);

        TextView titleTv = new TextView(act);
        titleTv.setTypeface(OsBoxModels.fontBold());
        titleTv.setText("Asisten Gemini AI");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        topRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView statusTv = new TextView(act);
        statusTv.setTypeface(OsBoxModels.fontMedium());
        statusTv.setText("Siap");
        statusTv.setTextColor(0xFF4ADE80);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        statusTv.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 3),
                OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 3));
        statusTv.setBackground(OsBoxModels.roundRect(act, 0xFF142B24, 10, 0x444ADE80, 1));
        topRow.addView(statusTv);

        TextView clearBtn = new TextView(act);
        clearBtn.setTypeface(OsBoxModels.fontBold());
        clearBtn.setText("Baru");
        clearBtn.setTextColor(0xFF93C5FD);
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        clearBtn.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 4),
                OsBoxModels.dp(act, 4), OsBoxModels.dp(act, 4));
        topRow.addView(clearBtn);
        root.addView(topRow, trLp);

        // Chat transcript scroll
        final ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout messages = new LinearLayout(act);
        messages.setOrientation(LinearLayout.VERTICAL);
        messages.setPadding(0, OsBoxModels.dp(act, 2), 0, OsBoxModels.dp(act, 6));
        scroll.addView(messages);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final Runnable scrollBottom = new Runnable() {
            @Override
            public void run() {
                scroll.post(new Runnable() {
                    @Override public void run() { scroll.fullScroll(View.FOCUS_DOWN); }
                });
            }
        };

        // Welcome helper bubble
        final Runnable addWelcome = new Runnable() {
            @Override
            public void run() {
                messages.removeAllViews();
                messages.addView(makeBubble(act,
                        "Halo! Tanya apa saja tentang aplikasi, jaringan, ide catatan, atau bantuan cepat lainnya.",
                        false, false));
            }
        };
        addWelcome.run();

        // Quick prompt chips
        HorizontalScrollView chipScroll = new HorizontalScrollView(act);
        chipScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(act);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, OsBoxModels.dp(act, 6), 0, OsBoxModels.dp(act, 6));

        final EditText input = new EditText(act);
        final TextView sendBtn = new TextView(act);

        final Runnable[] sendRef = new Runnable[1];
        String[] suggestions = new String[]{
                "Jelaskan cara kerja DNS",
                "Tips hemat baterai HP",
                "Buatkan ringkasan jadwal harian",
                "Apa itu Picture-in-Picture?"
        };
        for (final String s : suggestions) {
            TextView chip = new TextView(act);
            chip.setTypeface(OsBoxModels.fontMedium());
            chip.setText(s);
            chip.setTextColor(0xFF93C5FD);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            chip.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 6),
                    OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 6));
            chip.setBackground(OsBoxModels.roundRect(act, 0xFF152238, 12, 0x3360A5FA, 1));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    input.setText(s);
                    if (sendRef[0] != null) sendRef[0].run();
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = OsBoxModels.dp(act, 6);
            chips.addView(chip, clp);
        }
        chipScroll.addView(chips);
        root.addView(chipScroll);

        // Input row
        LinearLayout inputRow = new LinearLayout(act);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 4),
                OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 4));
        inputRow.setBackground(OsBoxModels.roundRect(act, 0xFF132036, 12, 0x3360A5FA, 1));

        input.setTypeface(OsBoxModels.fontRegular());
        input.setHint("Tulis pertanyaan untuk Gemini...");
        input.setHintTextColor(0x66FFFFFF);
        input.setTextColor(Color.WHITE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        inputRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sendBtn.setTypeface(OsBoxModels.fontBold());
        sendBtn.setText("Kirim");
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setMinimumHeight(OsBoxModels.dp(act, 36));
        sendBtn.setPadding(OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 6),
                OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 6));
        sendBtn.setBackground(OsBoxModels.roundRect(act, 0xFF2563EB, 10, 0, 0));
        inputRow.addView(sendBtn);
        root.addView(inputRow);

        sendRef[0] = new Runnable() {
            @Override
            public void run() {
                final String prompt = input.getText().toString().trim();
                if (TextUtils.isEmpty(prompt)) return;
                if (activeCall[0] != null) {
                    activeCall[0].cancel();
                    activeCall[0] = null;
                }
                input.setText("");

                messages.addView(makeBubble(act, prompt, true, false));
                final TextView aiBubble = makeBubble(act, "Sedang berpikir...", false, false);
                messages.addView(aiBubble);
                scrollBottom.run();

                statusTv.setText("Memproses...");
                statusTv.setTextColor(0xFF93C5FD);
                statusTv.setBackground(OsBoxModels.roundRect(act, 0xFF172554, 10, 0x4460A5FA, 1));
                sendBtn.setEnabled(false);
                sendBtn.setAlpha(0.6f);

                activeCall[0] = GeminiAiClient.sendWithHistory(history, prompt, new GeminiAiClient.StreamCallback() {
                    @Override
                    public void onChunk(String accumulatedText) {
                        aiBubble.setText(accumulatedText);
                        scrollBottom.run();
                    }

                    @Override
                    public void onSuccess(String fullText) {
                        activeCall[0] = null;
                        aiBubble.setText(fullText);
                        history.add(GeminiAiClient.makeUserContent(prompt));
                        history.add(GeminiAiClient.makeModelContent(fullText));
                        statusTv.setText("Siap");
                        statusTv.setTextColor(0xFF4ADE80);
                        statusTv.setBackground(OsBoxModels.roundRect(act, 0xFF142B24, 10, 0x444ADE80, 1));
                        sendBtn.setEnabled(true);
                        sendBtn.setAlpha(1f);
                        scrollBottom.run();
                    }

                    @Override
                    public void onError(String message) {
                        activeCall[0] = null;
                        aiBubble.setText("Gagal: " + message);
                        aiBubble.setTextColor(0xFFFCA5A5);
                        aiBubble.setBackground(OsBoxModels.roundRect(act, 0xFF3B1519, 12, 0x55F87171, 1));
                        statusTv.setText("Error");
                        statusTv.setTextColor(0xFFF87171);
                        statusTv.setBackground(OsBoxModels.roundRect(act, 0xFF3B1519, 10, 0x55F87171, 1));
                        sendBtn.setEnabled(true);
                        sendBtn.setAlpha(1f);
                        scrollBottom.run();
                    }
                });
            }
        };

        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendRef[0].run(); }
        });
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    sendRef[0].run();
                    return true;
                }
                return false;
            }
        });
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (activeCall[0] != null) {
                    activeCall[0].cancel();
                    activeCall[0] = null;
                }
                history.clear();
                sendBtn.setEnabled(true);
                sendBtn.setAlpha(1f);
                statusTv.setText("Siap");
                statusTv.setTextColor(0xFF4ADE80);
                statusTv.setBackground(OsBoxModels.roundRect(act, 0xFF142B24, 10, 0x444ADE80, 1));
                addWelcome.run();
            }
        });

        Runnable cancelCleanup = new Runnable() {
            @Override
            public void run() {
                if (activeCall[0] != null) {
                    activeCall[0].cancel();
                    activeCall[0] = null;
                }
            }
        };
        if (win != null) {
            win.onDestroyCallback = cancelCleanup;
        }
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { cancelCleanup.run(); }
        });

        return root;
    }

    private static TextView makeBubble(Context act, String text, boolean fromUser, boolean isError) {
        TextView tv = new TextView(act);
        tv.setTypeface(OsBoxModels.fontRegular());
        tv.setText(text);
        tv.setTextColor(isError ? 0xFFFCA5A5 : Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTextIsSelectable(true);
        tv.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8));
        int bg = isError ? 0xFF3B1519 : (fromUser ? 0xFF1D4ED8 : 0xFF162238);
        int stroke = fromUser ? 0x4493C5FD : 0x22FFFFFF;
        tv.setBackground(OsBoxModels.roundRect(act, bg, 12, stroke, 1));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = fromUser ? Gravity.END : Gravity.START;
        lp.bottomMargin = OsBoxModels.dp(act, 6);
        if (fromUser) {
            lp.leftMargin = OsBoxModels.dp(act, 42);
        } else {
            lp.rightMargin = OsBoxModels.dp(act, 28);
        }
        tv.setLayoutParams(lp);
        return tv;
    }
}
