package com.aetheris.app.ui.main;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.aetheris.app.R;
import com.aetheris.app.ai.AetherisAiEngine;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.AppGroup;
import com.aetheris.app.model.ChatMessage;
import com.aetheris.app.ui.recap.WeeklyRecapActivity;
import com.aetheris.app.util.NotificationHelper;
import com.aetheris.app.util.UsageTracker;

import java.util.List;
import java.util.Locale;

public class CompanionFragment extends Fragment {
    private AetherisStore store;
    private AetherisAiEngine aiEngine;
    private List<ChatMessage> messages;

    private ScrollView scrollView;
    private LinearLayout chatContainer;
    private LinearLayout quickPromptsRow;
    private EditText etInput;
    private ImageButton btnSend;
    private TextView tvAiModeBadge;
    private View typingIndicatorView;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_companion, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        store = AetherisStore.get(requireContext());
        aiEngine = new AetherisAiEngine(requireContext());

        scrollView = view.findViewById(R.id.companionScroll);
        chatContainer = view.findViewById(R.id.companionChatContainer);
        quickPromptsRow = view.findViewById(R.id.quickPromptsRow);
        etInput = view.findViewById(R.id.etCompanionInput);
        btnSend = view.findViewById(R.id.btnSendCompanion);
        tvAiModeBadge = view.findViewById(R.id.tvAiModeBadge);

        refreshModeBadgeAndPrompts();

        messages = store.getChatMessages();
        if (messages.isEmpty()) {
            String name = store.getProfile().getFirstName();
            messages.add(ChatMessage.bot("Hey " + name + ". Tell me which app or group you need and the real reason — "
                    + "I won't hand out free pass loops, and I'll hold firmly if it's just boredom."));
            store.saveChatMessages(messages);
        }

        renderAllMessages();

        btnSend.setOnClickListener(v -> sendUserText());
        etInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendUserText();
                return true;
            }
            return false;
        });

        view.findViewById(R.id.btnClearChat).setOnClickListener(v -> {
            store.clearChatMessages();
            messages.clear();
            messages.add(ChatMessage.bot("Fresh slate, " + store.getProfile().getFirstName() + ". How can I protect your focus right now?"));
            store.saveChatMessages(messages);
            renderAllMessages();
        });

        applyPendingPrefill();
    }

    public void applyPendingPrefill() {
        if (!isAdded() || etInput == null) return;
        if (getActivity() instanceof MainActivity) {
            String prefill = ((MainActivity) getActivity()).consumeCompanionPrefill();
            if (prefill != null && !prefill.isEmpty()) {
                etInput.setText("I need " + prefill + " because ");
                etInput.setSelection(etInput.getText().length());
                etInput.requestFocus();
            }
        }
    }

    public void refreshModeBadgeAndPrompts() {
        if (!isAdded() || getContext() == null || tvAiModeBadge == null) return;
        String strictness = store.getStrictness();
        String modeLabel = strictness.substring(0, 1).toUpperCase(Locale.US) + strictness.substring(1);
        String key = store.getGeminiApiKey();
        if (key.isEmpty()) {
            tvAiModeBadge.setText("Offline gatekeeper · " + modeLabel + " (" + store.getMaxDailyPassesPerTarget() + "/day)");
            tvAiModeBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_secondary));
        } else if (store.isGeminiVerified()) {
            tvAiModeBadge.setText("Gemini Live · " + store.getGeminiModel() + " · " + modeLabel);
            tvAiModeBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
        } else {
            tvAiModeBadge.setText("Gemini issue — check Apps tab · " + modeLabel);
            tvAiModeBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
        }
        populateQuickPrompts();
    }

    @Override
    public void onDestroyView() {
        if (aiEngine != null) aiEngine.shutdown();
        super.onDestroyView();
    }

    private void populateQuickPrompts() {
        if (quickPromptsRow == null || getContext() == null) return;
        quickPromptsRow.removeAllViews();
        List<AppGroup> groups = store.getAppGroups();
        String sampleTarget = groups.isEmpty() ? "Social" : groups.get(0).name;

        String[] prompts = {
                "Weekly recap",
                "Bored studying, want to scroll " + sampleTarget,
                "Need " + sampleTarget + " to send project PDF to classmate"
        };

        for (String p : prompts) {
            TextView pill = new TextView(requireContext());
            pill.setText(p);
            pill.setTextSize(12.5f);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            pill.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
            pill.setBackgroundResource(R.drawable.bg_chip_unselected);
            pill.setPadding(dp(13), dp(7), dp(13), dp(7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            pill.setLayoutParams(lp);
            pill.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                etInput.setText(p);
                sendUserText();
            });
            quickPromptsRow.addView(pill);
        }
    }

    private void sendUserText() {
        String text = etInput.getText().toString().trim();
        if (text.isEmpty()) return;
        etInput.setText("");

        ChatMessage userMsg = ChatMessage.user(text);
        messages.add(userMsg);
        store.saveChatMessages(messages);
        appendMessageView(userMsg, true);
        showTypingIndicator();

        btnSend.setEnabled(false);
        aiEngine.evaluateRequest(text, messages, (reply, usedLiveGemini, liveError) -> {
            if (!isAdded() || getContext() == null) return;
            hideTypingIndicator();
            btnSend.setEnabled(true);
            if (!liveError.isEmpty()) {
                Toast.makeText(requireContext(), "Gemini fallback: " + liveError, Toast.LENGTH_LONG).show();
            }
            refreshModeBadgeAndPrompts();
            messages.add(reply);
            store.saveChatMessages(messages);
            appendMessageView(reply, true);
        });
    }

    private void renderAllMessages() {
        chatContainer.removeAllViews();
        for (ChatMessage m : messages) {
            appendMessageView(m, false);
        }
        scrollToBottom();
    }

    private void appendMessageView(ChatMessage m, boolean animate) {
        if (getContext() == null) return;
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        if (ChatMessage.ROLE_USER.equals(m.role)) {
            View v = inflater.inflate(R.layout.item_chat_user, chatContainer, false);
            ((TextView) v.findViewById(R.id.tvUserMessage)).setText(m.text);
            addViewToThread(v, animate);
        } else {
            View v = inflater.inflate(R.layout.item_chat_bot, chatContainer, false);
            ((TextView) v.findViewById(R.id.tvBotMessage)).setText(m.text);
            addViewToThread(v, animate);

            if (!ChatMessage.ACTION_NONE.equals(m.actionType)) {
                View actionCard = buildActionCard(m);
                if (actionCard != null) addViewToThread(actionCard, animate);
            }
        }
    }

    private View buildActionCard(ChatMessage m) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(36), 0, dp(24), dp(14));
        card.setLayoutParams(lp);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        if (ChatMessage.ACTION_PASS.equals(m.actionType)) {
            card.setBackgroundResource(R.drawable.bg_card_coral_soft);
            TextView title = new TextView(requireContext());
            title.setText("Timed pass unlocked · " + m.passMinutes + " min");
            title.setTextSize(13f);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            title.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
            card.addView(title);

            if (m.targetPackage != null && !m.targetPackage.isEmpty() && !m.targetPackage.startsWith("group:")) {
                TextView btnOpen = makeCardPillButton("Open " + m.targetAppName, true);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.setMargins(0, dp(10), 0, 0);
                btnOpen.setLayoutParams(blp);
                btnOpen.setOnClickListener(v -> {
                    boolean launched = UsageTracker.launchApp(requireContext(), m.targetPackage);
                    if (!launched) {
                        Toast.makeText(requireContext(), "Couldn't open " + m.targetAppName, Toast.LENGTH_SHORT).show();
                    }
                });
                card.addView(btnOpen);
            } else if (m.targetPackage != null && m.targetPackage.startsWith("group:")) {
                TextView note = new TextView(requireContext());
                note.setText("All apps inside " + m.targetAppName + " are unlocked until the timer ends.");
                note.setTextSize(12.5f);
                note.setPadding(0, dp(4), 0, 0);
                note.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_secondary));
                card.addView(note);
            }
            return card;
        }

        // HOLD CARD — NO EASY "5m pass anyway" BYPASS BUTTON!
        if (ChatMessage.ACTION_HOLD.equals(m.actionType) || ChatMessage.ACTION_NEGOTIATE.equals(m.actionType)) {
            card.setBackgroundResource(R.drawable.bg_card_teal_soft);
            TextView title = new TextView(requireContext());
            title.setText(ChatMessage.ACTION_HOLD.equals(m.actionType) ? "HELD BY AETHERIS" : "EXPLAIN SPECIFICALLY TO UNLOCK");
            title.setTextSize(11f);
            title.setLetterSpacing(0.05f);
            title.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
            card.addView(title);

            if (m.actionResolved) {
                TextView done = new TextView(requireContext());
                done.setText(m.resolvedLabel);
                done.setTextSize(13f);
                done.setPadding(0, dp(6), 0, 0);
                done.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_secondary));
                card.addView(done);
                return card;
            }

            LinearLayout btnRow = new LinearLayout(requireContext());
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.setMargins(0, dp(10), 0, 0);
            btnRow.setLayoutParams(rlp);

            TextView btnHold = makeCardPillButton("I'll skip it (+1 Hold)", true);
            btnHold.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                store.recordHold(m.targetPackage, 15);
                NotificationHelper.maybeShowMilestoneNotification(requireContext());
                m.actionResolved = true;
                m.resolvedLabel = "Hold kept · +15 min reclaimed";
                store.saveChatMessages(messages);
                renderAllMessages();
            });
            btnRow.addView(btnHold);
            card.addView(btnRow);
            return card;
        }

        if (ChatMessage.ACTION_RECAP.equals(m.actionType)) {
            card.setBackgroundResource(R.drawable.bg_card);
            TextView btnRecap = makeCardPillButton("Open full weekly recap", true);
            btnRecap.setOnClickListener(v ->
                    startActivity(new Intent(requireContext(), WeeklyRecapActivity.class)));
            card.addView(btnRecap);
            return card;
        }
        return null;
    }

    private TextView makeCardPillButton(String text, boolean primary) {
        TextView btn = new TextView(requireContext());
        btn.setText(text);
        btn.setTextSize(12.5f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setPadding(dp(14), dp(8), dp(14), dp(8));
        btn.setBackgroundResource(primary ? R.drawable.bg_chip_selected : R.drawable.bg_card);
        btn.setTextColor(ContextCompat.getColor(requireContext(),
                primary ? R.color.white : R.color.aetheris_teal));
        return btn;
    }

    private void showTypingIndicator() {
        typingIndicatorView = LayoutInflater.from(requireContext()).inflate(R.layout.item_chat_bot, chatContainer, false);
        TextView tv = typingIndicatorView.findViewById(R.id.tvBotMessage);
        tv.setText("Thinking…");
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_tertiary));
        chatContainer.addView(typingIndicatorView);
        scrollToBottom();
    }

    private void hideTypingIndicator() {
        if (typingIndicatorView != null) {
            chatContainer.removeView(typingIndicatorView);
            typingIndicatorView = null;
        }
    }

    private void addViewToThread(View v, boolean animate) {
        if (animate) {
            v.setAlpha(0f);
            v.setTranslationY(dp(10));
            chatContainer.addView(v);
            v.animate().alpha(1f).translationY(0f).setDuration(200)
                    .setInterpolator(new DecelerateInterpolator()).start();
        } else {
            chatContainer.addView(v);
        }
        scrollToBottom();
    }

    private void scrollToBottom() {
        scrollView.postDelayed(() -> scrollView.fullScroll(View.FOCUS_DOWN), 80);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
