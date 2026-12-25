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
import android.widget.ImageView;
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
import com.aetheris.app.model.GuardedApp;
import com.aetheris.app.model.UserProfile;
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
    private final Set<String> selectedStarterPackages = new LinkedHashSet<>();
    private List<UsageTracker.InstalledApp> starterCandidates = new ArrayList<>();
    private int selectedMinutes = 270; // 4h 30m default
    private boolean screenTimeUnsure = false;
    private int starterThresholdMins = 45;
    private int step = 1;

    private ScrollView scrollView;
    private LinearLayout chatContainer;
    private TextView tvStepPill;
    private LinearLayout nameInputBar;
    private EditText etNameInput;
    private ImageButton btnSendName;
    private MaterialButton btnAction;
    private TextView tvSecondaryAction;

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
                submitStarterApps();
            } else if (step == 5) {
                requestNotificationsThenFinish();
            } else if (step == 6) {
                finishOnboarding();
            }
        });

        tvSecondaryAction.setOnClickListener(v -> {
            if (step == 4) {
                addUserBubble("I'll pick apps later");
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
        int mStart = dp(36);
        int mBottom = dp(14);
        params.setMargins(mStart, dp(2), 0, mBottom);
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
        pill.setTextColor(ContextCompat.getColor(this,
                selected ? R.color.white : R.color.aetheris_ink));
    }

    private void submitGoals() {
        if (selectedGoals.isEmpty()) return;
        profile.goals = new ArrayList<>(selectedGoals);
        btnAction.setVisibility(View.GONE);
        String summary = String.join(" · ", selectedGoals);
        addUserBubble(summary);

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

        // range: 30m to 720m (12h) in 15m steps -> 46 steps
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

            @Override
            public void onStartTrackingTouch(SeekBar sb) {}

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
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
                    : "Got it. Setting clear thresholds can help you reclaim a meaningful slice of that every week.";
            addBotBubble(note);
            handler.postDelayed(() -> {
                addBotBubble("Which apps would you like to guard first? Each gets a calm daily threshold — and you can ask me for a pass when it truly matters.");
                addStarterAppsCard();
                btnAction.setVisibility(View.VISIBLE);
                btnAction.setText("Continue");
                tvSecondaryAction.setVisibility(View.VISIBLE);
                tvSecondaryAction.setText("I'll pick apps later");
            }, 380);
        }, 300);
    }

    private void addStarterAppsCard() {
        List<UsageTracker.InstalledApp> all = UsageTracker.getLaunchableApps(this);
        starterCandidates = new ArrayList<>();
        for (UsageTracker.InstalledApp app : all) {
            if (starterCandidates.size() >= 6) break;
            starterCandidates.add(app);
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(dp(36), dp(2), 0, dp(14));
        card.setLayoutParams(cardLp);

        // Threshold preset row
        TextView tvLimitLabel = new TextView(this);
        tvLimitLabel.setText("DEFAULT DAILY THRESHOLD");
        tvLimitLabel.setTextSize(11f);
        tvLimitLabel.setLetterSpacing(0.04f);
        tvLimitLabel.setTextColor(ContextCompat.getColor(this, R.color.aetheris_ink_tertiary));
        card.addView(tvLimitLabel);

        LinearLayout limitRow = new LinearLayout(this);
        limitRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lrLp.setMargins(0, dp(8), 0, dp(14));
        limitRow.setLayoutParams(lrLp);

        int[] presets = {30, 45, 60};
        List<TextView> presetPills = new ArrayList<>();
        for (int p : presets) {
            TextView pill = new TextView(this);
            pill.setText(p + " min");
            pill.setTextSize(13f);
            pill.setGravity(android.view.Gravity.CENTER);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            pill.setPadding(dp(14), dp(7), dp(14), dp(7));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            plp.setMargins(0, 0, p == 60 ? 0 : dp(8), 0);
            pill.setLayoutParams(plp);
            styleSelectablePill(pill, p == starterThresholdMins);
            pill.setOnClickListener(v -> {
                starterThresholdMins = p;
                for (int i = 0; i < presetPills.size(); i++) {
                    styleSelectablePill(presetPills.get(i), presets[i] == starterThresholdMins);
                }
            });
            presetPills.add(pill);
            limitRow.addView(pill);
        }
        card.addView(limitRow);

        if (starterCandidates.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("You can add any app from your phone anytime in the Apps tab.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.aetheris_ink_secondary));
            empty.setTextSize(13f);
            card.addView(empty);
        } else {
            for (int i = 0; i < starterCandidates.size(); i++) {
                UsageTracker.InstalledApp app = starterCandidates.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(dp(6), dp(8), dp(6), dp(8));

                ImageView icon = new ImageView(this);
                icon.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
                icon.setImageDrawable(UsageTracker.loadAppIcon(this, app.packageName));
                row.addView(icon);

                TextView label = new TextView(this);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                llp.setMarginStart(dp(12));
                label.setLayoutParams(llp);
                label.setText(app.label);
                label.setTextSize(14f);
                label.setTextColor(ContextCompat.getColor(this, R.color.aetheris_ink));
                row.addView(label);

                TextView badge = new TextView(this);
                badge.setTextSize(12f);
                badge.setPadding(dp(12), dp(5), dp(12), dp(5));
                badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                boolean isPopular = UsageTracker.isCommonDistraction(app.packageName) && selectedStarterPackages.size() < 2;
                if (isPopular) selectedStarterPackages.add(app.packageName);
                updateStarterBadge(badge, selectedStarterPackages.contains(app.packageName));
                row.addView(badge);

                row.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (selectedStarterPackages.contains(app.packageName)) {
                        selectedStarterPackages.remove(app.packageName);
                    } else {
                        selectedStarterPackages.add(app.packageName);
                    }
                    updateStarterBadge(badge, selectedStarterPackages.contains(app.packageName));
                });

                card.addView(row);
                if (i < starterCandidates.size() - 1) {
                    View div = new View(this);
                    div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
                    div.setBackgroundColor(ContextCompat.getColor(this, R.color.aetheris_divider));
                    card.addView(div);
                }
            }
        }

        appendAnimated(card);
    }

    private void updateStarterBadge(TextView badge, boolean selected) {
        badge.setText(selected ? "Guarded" : "Add");
        badge.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_pill_neutral);
        badge.setTextColor(ContextCompat.getColor(this, selected ? R.color.white : R.color.aetheris_ink_secondary));
    }

    private void submitStarterApps() {
        List<GuardedApp> chosen = new ArrayList<>();
        for (UsageTracker.InstalledApp app : starterCandidates) {
            if (selectedStarterPackages.contains(app.packageName)) {
                chosen.add(new GuardedApp(app.packageName, app.label, starterThresholdMins, true));
            }
        }
        if (!chosen.isEmpty()) {
            store.saveGuardedApps(chosen);
            addUserBubble("Guard " + chosen.size() + (chosen.size() == 1 ? " app" : " apps") + " (" + starterThresholdMins + "m limit)");
        } else {
            addUserBubble("I'll add apps later");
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
        TextView tv = v.findViewById(R.id.tvBotMessage);
        tv.setText(text);
        appendAnimated(v);
    }

    private void addUserBubble(String text) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_chat_user, chatContainer, false);
        TextView tv = v.findViewById(R.id.tvUserMessage);
        tv.setText(text);
        appendAnimated(v);
    }

    private void appendAnimated(View v) {
        v.setAlpha(0f);
        v.setTranslationY(dp(12));
        chatContainer.addView(v);
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(260)
                .setInterpolator(new DecelerateInterpolator())
                .start();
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
