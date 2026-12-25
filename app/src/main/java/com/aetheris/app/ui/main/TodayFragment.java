package com.aetheris.app.ui.main;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.aetheris.app.R;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.DayStats;
import com.aetheris.app.model.GuardedApp;
import com.aetheris.app.model.UserProfile;
import com.aetheris.app.ui.recap.WeeklyRecapActivity;
import com.aetheris.app.util.FormatUtil;
import com.aetheris.app.util.PermissionHelper;
import com.aetheris.app.util.UsageTracker;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.Calendar;
import java.util.List;
import java.util.Map;

public class TodayFragment extends Fragment {
    private AetherisStore store;
    private final Handler passHandler = new Handler(Looper.getMainLooper());
    private boolean viewActive = false;

    private TextView tvGreeting;
    private TextView tvGoalSubtitle;
    private SwitchMaterial switchShield;
    private TextView tvReclaimedBig;
    private TextView tvHoldsCount;
    private TextView tvPassesCount;
    private TextView tvFocusCount;
    private LinearLayout cardActivePass;
    private TextView tvActivePassTitle;
    private TextView tvActivePassCountdown;
    private TextView btnEndActivePass;
    private LinearLayout cardSetupGuard;
    private TextView btnGrantUsage;
    private TextView btnGrantGuard;
    private TextView tvFocusPresetHint;
    private LinearLayout guardedAppsContainer;
    private LinearLayout emptyGuardedCard;

    private final Runnable passTicker = new Runnable() {
        @Override
        public void run() {
            if (!viewActive || getContext() == null) return;
            updateActivePassBanner();
            passHandler.postDelayed(this, 1000);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_today, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        store = AetherisStore.get(requireContext());

        tvGreeting = view.findViewById(R.id.tvGreeting);
        tvGoalSubtitle = view.findViewById(R.id.tvGoalSubtitle);
        switchShield = view.findViewById(R.id.switchShield);
        tvReclaimedBig = view.findViewById(R.id.tvReclaimedBig);
        tvHoldsCount = view.findViewById(R.id.tvHoldsCount);
        tvPassesCount = view.findViewById(R.id.tvPassesCount);
        tvFocusCount = view.findViewById(R.id.tvFocusCount);
        cardActivePass = view.findViewById(R.id.cardActivePass);
        tvActivePassTitle = view.findViewById(R.id.tvActivePassTitle);
        tvActivePassCountdown = view.findViewById(R.id.tvActivePassCountdown);
        btnEndActivePass = view.findViewById(R.id.btnEndActivePass);
        cardSetupGuard = view.findViewById(R.id.cardSetupGuard);
        btnGrantUsage = view.findViewById(R.id.btnGrantUsage);
        btnGrantGuard = view.findViewById(R.id.btnGrantGuard);
        tvFocusPresetHint = view.findViewById(R.id.tvFocusPresetHint);
        guardedAppsContainer = view.findViewById(R.id.guardedAppsContainer);
        emptyGuardedCard = view.findViewById(R.id.emptyGuardedCard);

        view.findViewById(R.id.btnOpenRecapTop).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), WeeklyRecapActivity.class)));

        view.findViewById(R.id.cardQuickFocus).setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).selectTab(MainActivity.TAB_FOCUS);
            }
        });

        view.findViewById(R.id.cardQuickAsk).setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).selectTab(MainActivity.TAB_COMPANION);
            }
        });

        View.OnClickListener openApps = v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).selectTab(MainActivity.TAB_APPS);
            }
        };
        view.findViewById(R.id.btnManageApps).setOnClickListener(openApps);
        view.findViewById(R.id.btnPickFirstApps).setOnClickListener(openApps);

        switchShield.setOnCheckedChangeListener((btn, checked) -> {
            if (btn.isPressed()) {
                store.setShieldEnabled(checked);
                Toast.makeText(requireContext(),
                        checked ? "Aetheris shield active" : "Aetheris shield paused",
                        Toast.LENGTH_SHORT).show();
            }
        });

        btnGrantUsage.setOnClickListener(v -> PermissionHelper.openUsageAccessSettings(requireContext()));
        btnGrantGuard.setOnClickListener(v -> PermissionHelper.openAccessibilitySettings(requireContext()));
    }

    @Override
    public void onResume() {
        super.onResume();
        viewActive = true;
        refreshUi();
        passHandler.removeCallbacks(passTicker);
        passHandler.post(passTicker);
    }

    @Override
    public void onPause() {
        viewActive = false;
        passHandler.removeCallbacks(passTicker);
        super.onPause();
    }

    private void refreshUi() {
        if (getContext() == null) return;
        UserProfile profile = store.getProfile();
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String timeGreeting = hour < 12 ? "Good morning" : (hour < 17 ? "Good afternoon" : "Good evening");
        tvGreeting.setText(timeGreeting + ", " + profile.getFirstName());

        if (profile.goals != null && !profile.goals.isEmpty()) {
            tvGoalSubtitle.setText("Focus: " + profile.goals.get(0));
        } else {
            tvGoalSubtitle.setText("Making room for what matters");
        }

        switchShield.setChecked(store.isShieldEnabled());
        tvFocusPresetHint.setText(store.getFocusDurationMins() + "m block");

        DayStats today = store.getTodayStats();
        tvReclaimedBig.setText(FormatUtil.formatMinutesLong(today.reclaimedMinutes));
        tvHoldsCount.setText(String.valueOf(today.holdsKept));
        tvPassesCount.setText(String.valueOf(today.passesGranted));
        tvFocusCount.setText(String.valueOf(today.focusSessions));

        boolean hasUsage = PermissionHelper.hasUsageAccess(requireContext());
        boolean hasGuard = PermissionHelper.isAccessibilityEnabled(requireContext());
        cardSetupGuard.setVisibility((hasUsage && hasGuard) ? View.GONE : View.VISIBLE);
        if (hasUsage) {
            btnGrantUsage.setText("Usage Access ✓");
            btnGrantUsage.setBackgroundResource(R.drawable.bg_card);
            btnGrantUsage.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
        }
        if (hasGuard) {
            btnGrantGuard.setText("Guard On ✓");
        }

        updateActivePassBanner();
        populateGuardedApps();
    }

    private void updateActivePassBanner() {
        if (getContext() == null) return;
        Map.Entry<String, Long> pass = store.getSoonestActivePass();
        if (pass == null) {
            cardActivePass.setVisibility(View.GONE);
            return;
        }
        String pkg = pass.getKey();
        long rem = pass.getValue() - System.currentTimeMillis();
        if (rem <= 0) {
            store.revokePass(pkg);
            cardActivePass.setVisibility(View.GONE);
            return;
        }
        GuardedApp app = store.getGuardedApp(pkg);
        String name = app != null ? app.label : pkg;
        cardActivePass.setVisibility(View.VISIBLE);
        tvActivePassTitle.setText("Active pass · " + name);
        tvActivePassCountdown.setText(FormatUtil.formatCountdown(rem) + " remaining");
        btnEndActivePass.setOnClickListener(v -> {
            store.revokePass(pkg);
            Toast.makeText(requireContext(), name + " pass ended", Toast.LENGTH_SHORT).show();
            refreshUi();
        });
    }

    private void populateGuardedApps() {
        guardedAppsContainer.removeAllViews();
        List<GuardedApp> apps = store.getGuardedApps();
        if (apps.isEmpty()) {
            emptyGuardedCard.setVisibility(View.VISIBLE);
            return;
        }
        emptyGuardedCard.setVisibility(View.GONE);

        Map<String, Integer> usageMap = UsageTracker.getTodayUsageMinutesMap(requireContext());
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        boolean focusLock = store.isStrictFocusBlockingNow();

        for (GuardedApp app : apps) {
            View card = inflater.inflate(R.layout.item_guarded_app, guardedAppsContainer, false);
            ImageView icon = card.findViewById(R.id.ivAppIcon);
            TextView label = card.findViewById(R.id.tvAppLabel);
            TextView meta = card.findViewById(R.id.tvAppUsageMeta);
            TextView status = card.findViewById(R.id.tvAppStatusPill);
            ProgressBar pb = card.findViewById(R.id.pbAppUsage);

            icon.setImageDrawable(UsageTracker.loadAppIcon(requireContext(), app.packageName));
            label.setText(app.label);

            int used = usageMap.getOrDefault(app.packageName, 0);
            int limit = Math.max(5, app.thresholdMinutes);
            int pct = Math.min(100, Math.round((used * 100f) / limit));
            pb.setProgress(pct);
            meta.setText(FormatUtil.formatMinutesCompact(used) + " / " + FormatUtil.formatMinutesCompact(limit) + " today");

            boolean passActive = store.hasActivePass(app.packageName);
            if (passActive) {
                long rem = store.getActivePassExpiry(app.packageName) - System.currentTimeMillis();
                status.setText("Pass " + FormatUtil.formatCountdown(rem));
                status.setBackgroundResource(R.drawable.bg_pill_coral_soft);
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
                pb.setProgressDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.progress_threshold_coral));
            } else if (focusLock) {
                status.setText("Focus hold");
                status.setBackgroundResource(R.drawable.bg_pill_coral_soft);
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
                pb.setProgressDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.progress_threshold_coral));
            } else if (used >= limit) {
                status.setText("Held");
                status.setBackgroundResource(R.drawable.bg_pill_coral_soft);
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
                pb.setProgressDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.progress_threshold_coral));
            } else {
                int left = limit - used;
                status.setText(FormatUtil.formatMinutesCompact(left) + " left");
                status.setBackgroundResource(R.drawable.bg_pill_teal_soft);
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
                pb.setProgressDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.progress_threshold_teal));
            }

            card.setOnClickListener(v -> showAppQuickSheet(app, used));
            guardedAppsContainer.addView(card);
        }
    }

    private void showAppQuickSheet(GuardedApp app, int used) {
        String[] actions = {"Ask Aetheris for a pass", "Adjust daily threshold", "Remove from guard"};
        new AlertDialog.Builder(requireContext())
                .setTitle(app.label + " (" + used + "m / " + app.thresholdMinutes + "m)")
                .setItems(actions, (d, which) -> {
                    if (which == 0 && getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).openCompanionForApp(app.label);
                    } else if (which == 1) {
                        showThresholdDialog(app);
                    } else if (which == 2) {
                        store.removeGuardedApp(app.packageName);
                        refreshUi();
                    }
                })
                .show();
    }

    private void showThresholdDialog(GuardedApp app) {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(22 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad / 2);

        TextView tv = new TextView(requireContext());
        tv.setText(FormatUtil.formatMinutesLong(app.thresholdMinutes) + " per day");
        tv.setTextSize(18f);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
        box.addView(tv);

        SeekBar sb = new SeekBar(requireContext());
        sb.setMax(35); // 5m to 180m in 5m steps
        sb.setProgress(Math.max(0, (app.thresholdMinutes - 5) / 5));
        sb.setPadding(0, pad / 2, 0, pad / 2);
        final int[] chosen = {app.thresholdMinutes};
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                chosen[0] = 5 + (progress * 5);
                tv.setText(FormatUtil.formatMinutesLong(chosen[0]) + " per day");
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(sb);

        new AlertDialog.Builder(requireContext())
                .setTitle("Daily threshold for " + app.label)
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    app.thresholdMinutes = chosen[0];
                    store.upsertGuardedApp(app);
                    refreshUi();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
