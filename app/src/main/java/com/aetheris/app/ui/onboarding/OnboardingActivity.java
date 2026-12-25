package com.aetheris.app.ui.onboarding;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.aetheris.app.R;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.AppGroup;
import com.aetheris.app.model.UserProfile;
import com.aetheris.app.ui.main.GroupEditorDialog;
import com.aetheris.app.ui.main.MainActivity;
import com.aetheris.app.util.FormatUtil;
import com.aetheris.app.util.PermissionHelper;
import com.aetheris.app.util.UsageTracker;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class OnboardingActivity extends AppCompatActivity {
    public static final String EXTRA_REPLAY = "extra_replay";

    private static final String[] GOAL_OPTIONS = {
            "Reduce screen time",
            "Better sleep",
            "Deeper focus",
            "Time with people",
            "Less doom scrolling",
            "Calmer head",
            "Just curious"
    };

    private AetherisStore store;
    private UserProfile profile;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> selectedGoals = new LinkedHashSet<>();
    private int selectedMinutes = 270;
    private boolean screenTimeUnsure = false;
    private int step = 1;

    private ScrollView scrollView;
    private LinearLayout chatContainer;
    private TextView tvStepPill;
    private LinearLayout nameInputBar;
    private EditText etNameInput;
    private ImageButton btnSendName;
    private MaterialButton btnAction;
    private TextView tvSecondaryAction;
    private LinearLayout starterGroupsSummaryBox;

    private ActivityResultLauncher<String> notifLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = AetherisStore.get(this);
        profile = store.getProfile();

        boolean replay = getIntent().getBooleanExtra(EXTRA_REPLAY, false);
        if (!replay && profile.onboardingComplete) {
            goToMain();
            return;
        }

        // Pre-warm installed apps off the main thread for snappy group creation
        UsageTracker.preloadAppsAsync(this);

        setContentView(R.layout.activity_onboarding);

        notifLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    profile.notificationsEnabled = granted;
                    onNotificationStepResolved(granted);
                }
        );

        bindViews();
        setupListeners();
        startStep1();
    }

    private void bindViews() {
        scrollView = findViewById(R.id.onboardingScroll);
        chatContainer = findViewById(R.id.chatContainer);
        tvStepPill = findViewById(R.id.tvStepPill);
        nameInputBar = findViewById(R.id.nameInputBar);
        etNameInput = findViewById(R.id.etNameInput);
        btnSendName = findViewById(R.id.btnSendName);
        btnAction = findViewById(R.id.btnOnboardingAction);
        tvSecondaryAction = findViewById(R.id.tvSecondaryAction);
    }

    private void setupListeners() {
        btnSendName.setOnClickListener(v -> submitName());
        etNameInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitName();
                return true;
            }
            return false;
        });

        btnAction.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (step == 2) {
                submitGoals();
            } else if (step == 3) {
                submitScreenTime();
            } else if (step == 4) {
                submitGroupsStep();
            } else if (step == 5) {
                requestNotificationsThenFinish();
            } else if (step == 6) {
                finishOnboarding();
            }
        });

        tvSecondaryAction.setOnClickListener(v -> {
            if (step == 4) {
                addUserBubble("I'll create groups later");
                tvSecondaryAction.setVisibility(View.GONE);
                btnAction.setVisibility(View.GONE);
                goToStep5Notifications();
            } else if (step == 5) {
                onNotificationStepResolved(false);
            }
        });
    }

    private void startStep1() {
        step = 1;
        tvStepPill.setText("1 / 5");
        addBotBubble("Welcome to Aetheris. Let's make room for the things you love.");
        handler.postDelayed(() -> addBotBubble("What should we call you?"), 360);
    }

    private void submitName() {
        String name = etNameInput.getText().toString().trim();
        if (name.isEmpty()) {
            etNameInput.requestFocus();
            Toast.makeText(this, "Enter your name to begin", Toast.LENGTH_SHORT).show();
            return;
        }
        hideKeyboard();
        profile.name = name;
        nameInputBar.setVisibility(View.GONE);
        addUserBubble(name);

        step = 2;
        tvStepPill.setText("2 / 5");

        handler.postDelayed(() -> {
            addBotBubble("Great to meet you, " + profile.getFirstName() + ". What brings you here?");
            handler.postDelayed(() -> {
                addBotBubble("Choose up to 3.");
                addGoalSelector();
                btnAction.setVisibility(View.VISIBLE);
                btnAction.setText("Continue");
                btnAction.setEnabled(false);
                btnAction.setAlpha(0.5f);
            }, 340);
        }, 320);
    }

    private void addGoalSelector() {
        ChipGroup chipGroup = new ChipGroup(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(36), dp(2), 0, dp(14));
        chipGroup.setLayoutParams(params);
        chipGroup.setChipSpacingHorizontal(dp(8));
        chipGroup.setChipSpacingVertical(dp(8));

        for (String goal : GOAL_OPTIONS) {
            TextView pill = new TextView(this);
            pill.setText(goal);
            pill.setTextSize(14f);
            pill.setPadding(dp(16), dp(10), dp(16), dp(10));
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            styleSelectablePill(pill, false);

            pill.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (selectedGoals.contains(goal)) {
                    selectedGoals.remove(goal);
                    styleSelectablePill(pill, false);
                } else {
                    if (selectedGoals.size() >= 3) {
                        Toast.makeText(this, "You can pick up to 3 goals", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    selectedGoals.add(goal);
                    styleSelectablePill(pill, true);
                }
                int count = selectedGoals.size();
                btnAction.setEnabled(count > 0);
                btnAction.setAlpha(count > 0 ? 1f : 0.5f);
                btnAction.setText(count > 0 ? "Continue (" + count + "/3)" : "Continue");
            });

            chipGroup.addView(pill);
        }

        appendAnimated(chipGroup);
    }

    private void styleSelectablePill(TextView pill, boolean selected) {
        pill.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        pill.setTextColor(ContextCompat.getColor(this, selected ? R.color.white : R.color.aetheris_ink));
    }

    private void submitGoals() {
        if (selectedGoals.isEmpty()) return;
        profile.goals = new ArrayList<>(selectedGoals);
        btnAction.setVisibility(View.GONE);
        addUserBubble(String.join(" · ", selectedGoals));

        step = 3;
        tvStepPill.setText("3 / 5");

        handler.postDelayed(() -> {
            addBotBubble("All great places to start.");
            handler.postDelayed(() -> {
                addBotBubble("Roughly how much time do you spend on your phone each day right now?");
                addScreenTimeSliderCard();
                btnAction.setVisibility(View.VISIBLE);
                btnAction.setEnabled(true);
                btnAction.setAlpha(1f);
                btnAction.setText("Continue");
            }, 340);
        }, 300);
    }

    private void addScreenTimeSliderCard() {
        View card = LayoutInflater.from(this).inflate(R.layout.widget_screen_time_slider, chatContainer, false);
        TextView tvBig = card.findViewById(R.id.tvScreenTimeBig);
        SeekBar seekBar = card.findViewById(R.id.seekScreenTime);
        TextView btnNotSure = card.findViewById(R.id.btnNotSure);

        selectedMinutes = 270;
        seekBar.setMax(46);
        seekBar.setProgress((selectedMinutes - 30) / 15);
        tvBig.setText(FormatUtil.formatReadableDuration(selectedMinutes));

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                screenTimeUnsure = false;
                selectedMinutes = 30 + (progress * 15);
                tvBig.setText(FormatUtil.formatReadableDuration(selectedMinutes));
                tvBig.setTextColor(ContextCompat.getColor(OnboardingActivity.this, R.color.aetheris_teal));
                btnNotSure.setBackgroundResource(R.drawable.bg_pill_neutral);
                btnNotSure.setTextColor(ContextCompat.getColor(OnboardingActivity.this, R.color.aetheris_ink_secondary));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                sb.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        });

        btnNotSure.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            screenTimeUnsure = true;
            selectedMinutes = 240;
            tvBig.setText("I'll figure it out with you");
            tvBig.setTextColor(ContextCompat.getColor(this, R.color.aetheris_ink_secondary));
            btnNotSure.setBackgroundResource(R.drawable.bg_pill_teal_soft);
            btnNotSure.setTextColor(ContextCompat.getColor(this, R.color.aetheris_teal));
        });

        appendAnimated(card);
    }

    private void submitScreenTime() {
        profile.dailyScreenTimeMinutes = selectedMinutes;
        profile.screenTimeUnsure = screenTimeUnsure;
        btnAction.setVisibility(View.GONE);
        addUserBubble(screenTimeUnsure ? "Not sure yet" : FormatUtil.formatReadableDuration(selectedMinutes));

        step = 4;
        tvStepPill.setText("4 / 5");

        handler.postDelayed(() -> {
            String note = screenTimeUnsure
                    ? "No worries at all — once Usage Access is enabled, Aetheris tracks this gently for you."
                    : "Got it. Grouping apps under clear daily limits makes reclaiming time effortless.";
            addBotBubble(note);
            handler.postDelayed(() -> {
                addBotBubble("Create your own app groups — like Social, Games, or Browsers — each with its own shared daily limit.");
                addCreateGroupCard();
                btnAction.setVisibility(View.VISIBLE);
                btnAction.setText("Continue");
                tvSecondaryAction.setVisibility(View.VISIBLE);
                tvSecondaryAction.setText("I'll create groups later");
            }, 340);
        }, 300);
    }

    private void addCreateGroupCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(dp(36), dp(2), 0, dp(14));
        card.setLayoutParams(cardLp);

        TextView label = new TextView(this);
        label.setText("YOUR APP GROUPS");
        label.setTextSize(11f);
        label.setLetterSpacing(0.05f);
        label.setTextColor(ContextCompat.getColor(this, R.color.aetheris_ink_tertiary));
        card.addView(label);

        starterGroupsSummaryBox = new LinearLayout(this);
        starterGroupsSummaryBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(0, dp(10), 0, dp(12));
        starterGroupsSummaryBox.setLayoutParams(slp);
        card.addView(starterGroupsSummaryBox);

        TextView btnNew = new TextView(this);
        btnNew.setText("+ Create app group");
        btnNew.setTextSize(14f);
        btnNew.setGravity(android.view.Gravity.CENTER);
        btnNew.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btnNew.setBackgroundResource(R.drawable.bg_chip_selected);
        btnNew.setTextColor(ContextCompat.getColor(this, R.color.white));
        btnNew.setPadding(dp(16), dp(11), dp(16), dp(11));
        btnNew.setOnClickListener(v ->
                GroupEditorDialog.show(this, null, this::refreshStarterGroupsSummary));
        card.addView(btnNew);

        refreshStarterGroupsSummary();
        appendAnimated(card);
    }

    private void refreshStarterGroupsSummary() {
        if (starterGroupsSummaryBox == null) return;
        starterGroupsSummaryBox.removeAllViews();
        List<AppGroup> groups = store.getAppGroups();
        if (groups.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No groups yet. Name your first group, pick its apps, and set a daily limit.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.aetheris_ink_secondary));
            empty.setTextSize(13f);
            starterGroupsSummaryBox.addView(empty);
            return;
        }
        for (AppGroup g : groups) {
            TextView row = new TextView(this);
            int c = g.packageNames == null ? 0 : g.packageNames.size();
            row.setText("• " + g.name + "  (" + FormatUtil.formatMinutesCompact(g.thresholdMinutes)
                    + "/day · " + c + (c == 1 ? " app)" : " apps)"));
            row.setTextSize(13.5f);
            row.setPadding(0, dp(4), 0, dp(4));
            row.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.setTextColor(ContextCompat.getColor(this, R.color.aetheris_teal));
            starterGroupsSummaryBox.addView(row);
        }
        scrollToBottom();
    }

    private void submitGroupsStep() {
        List<AppGroup> groups = store.getAppGroups();
        if (groups.isEmpty()) {
            addUserBubble("I'll create groups later");
        } else {
            addUserBubble("Created " + groups.size() + (groups.size() == 1 ? " group" : " groups"));
        }
        btnAction.setVisibility(View.GONE);
        tvSecondaryAction.setVisibility(View.GONE);
        goToStep5Notifications();
    }

    private void goToStep5Notifications() {
        step = 5;
        tvStepPill.setText("5 / 5");

        handler.postDelayed(() -> {
            addBotBubble("Last step — allow notifications so Aetheris can keep you gently in the loop.");
            View card = LayoutInflater.from(this).inflate(R.layout.widget_notification_card, chatContainer, false);
            appendAnimated(card);

            btnAction.setVisibility(View.VISIBLE);
            btnAction.setText("Allow notifications");
            tvSecondaryAction.setVisibility(View.VISIBLE);
            tvSecondaryAction.setText("Maybe later");
        }, 320);
    }

    private void requestNotificationsThenFinish() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !PermissionHelper.hasNotificationPermission(this)) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                return;
            }
        }
        profile.notificationsEnabled = true;
        onNotificationStepResolved(true);
    }

    private void onNotificationStepResolved(boolean granted) {
        tvSecondaryAction.setVisibility(View.GONE);
        if (granted) {
            addUserBubble("Notifications allowed");
            addBotBubble("All set, " + profile.getFirstName() + ". You're ready to reclaim your focus.");
        } else {
            addUserBubble("I'll enable them later");
            addBotBubble("No problem — you can turn notifications on anytime inside Apps & Settings.");
        }
        step = 6;
        btnAction.setVisibility(View.VISIBLE);
        btnAction.setText("Start Aetheris");
    }

    private void finishOnboarding() {
        profile.onboardingComplete = true;
        store.saveProfile(profile);
        goToMain();
    }

    private void goToMain() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private void addBotBubble(String text) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_chat_bot, chatContainer, false);
        ((TextView) v.findViewById(R.id.tvBotMessage)).setText(text);
        appendAnimated(v);
    }

    private void addUserBubble(String text) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_chat_user, chatContainer, false);
        ((TextView) v.findViewById(R.id.tvUserMessage)).setText(text);
        appendAnimated(v);
    }

    private void appendAnimated(View v) {
        v.setAlpha(0f);
        v.setTranslationY(dp(12));
        chatContainer.addView(v);
        v.animate().alpha(1f).translationY(0f).setDuration(240)
                .setInterpolator(new DecelerateInterpolator()).start();
        scrollToBottom();
    }

    private void scrollToBottom() {
        scrollView.postDelayed(() -> scrollView.fullScroll(View.FOCUS_DOWN), 90);
    }

    private void hideKeyboard() {
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
