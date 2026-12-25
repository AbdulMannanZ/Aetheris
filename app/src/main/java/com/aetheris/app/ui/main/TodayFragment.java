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
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.aetheris.app.R;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.AppGroup;
import com.aetheris.app.model.DayStats;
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

        View.OnClickListener openNewGroup = v ->
                GroupEditorDialog.show(requireContext(), null, this::refreshUi);
        view.findViewById(R.id.btnManageApps).setOnClickListener(openNewGroup);
        view.findViewById(R.id.btnPickFirstApps).setOnClickListener(openNewGroup);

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

    public void refreshIfVisible() {
        if (isAdded() && getContext() != null && tvGreeting != null) {
            refreshUi();
        }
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
        populateAppGroups();
    }

    private void updateActivePassBanner() {
        if (getContext() == null) return;
        Map.Entry<String, Long> pass = store.getSoonestActivePass();
        if (pass == null) {
            cardActivePass.setVisibility(View.GONE);
            return;
        }
        String key = pass.getKey();
        long rem = pass.getValue() - System.currentTimeMillis();
        if (rem <= 0) {
            store.revokePass(key);
            cardActivePass.setVisibility(View.GONE);
            return;
        }
        String name = store.getFriendlyPassName(key);
        cardActivePass.setVisibility(View.VISIBLE);
        tvActivePassTitle.setText("Active pass · " + name);
        tvActivePassCountdown.setText(FormatUtil.formatCountdown(rem) + " remaining");
        btnEndActivePass.setOnClickListener(v -> {
            store.revokePass(key);
            Toast.makeText(requireContext(), name + " pass ended", Toast.LENGTH_SHORT).show();
            refreshUi();
        });
    }

    private void populateAppGroups() {
        guardedAppsContainer.removeAllViews();
        List<AppGroup> groups = store.getAppGroups();
        if (groups.isEmpty()) {
            emptyGuardedCard.setVisibility(View.VISIBLE);
            return;
        }
        emptyGuardedCard.setVisibility(View.GONE);

        Map<String, Integer> usageMap = UsageTracker.getTodayUsageMinutesMap(requireContext());
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        boolean focusLock = store.isStrictFocusBlockingNow();

        for (AppGroup group : groups) {
            View card = inflater.inflate(R.layout.item_app_group, guardedAppsContainer, false);
            TextView tvName = card.findViewById(R.id.tvGroupName);
            TextView tvMeta = card.findViewById(R.id.tvGroupUsageMeta);
            TextView tvStatus = card.findViewById(R.id.tvGroupStatusPill);
            LinearLayout iconsRow = card.findViewById(R.id.groupIconsRow);
            ProgressBar pb = card.findViewById(R.id.pbGroupUsage);

            tvName.setText(group.name);
            int count = group.packageNames == null ? 0 : group.packageNames.size();
            int used = UsageTracker.getGroupUsageMinutes(group, usageMap);
            int limit = Math.max(5, group.thresholdMinutes);
            int pct = Math.min(100, Math.round((used * 100f) / limit));
            pb.setProgress(pct);
            tvMeta.setText(FormatUtil.formatMinutesCompact(used) + " / " + FormatUtil.formatMinutesCompact(limit)
                    + " · " + count + (count == 1 ? " app" : " apps"));

            // Show up to 6 real app icons cleanly
            iconsRow.removeAllViews();
            if (group.packageNames != null) {
                int iconSize = dp(28);
                int shown = 0;
                for (String pkg : group.packageNames) {
                    if (shown >= 6) break;
                    ImageView iv = new ImageView(requireContext());
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
                    ilp.setMarginEnd(dp(6));
                    iv.setLayoutParams(ilp);
                    iv.setImageDrawable(UsageTracker.loadAppIcon(requireContext(), pkg));
                    iconsRow.addView(iv);
                    shown++;
                }
                if (count > 6) {
                    TextView more = new TextView(requireContext());
                    more.setText("+" + (count - 6));
                    more.setTextSize(12f);
                    more.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_secondary));
                    iconsRow.addView(more);
                }
            }

            long groupPassExp = store.getPassExpiryForGroup(group.id);
            boolean passActive = groupPassExp > System.currentTimeMillis();
            if (passActive) {
                long rem = groupPassExp - System.currentTimeMillis();
                tvStatus.setText("Pass " + FormatUtil.formatCountdown(rem));
                tvStatus.setBackgroundResource(R.drawable.bg_pill_coral_soft);
                tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
                pb.setProgressDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.progress_threshold_coral));
            } else if (focusLock) {
                tvStatus.setText("Focus hold");
                tvStatus.setBackgroundResource(R.drawable.bg_pill_coral_soft);
                tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
                pb.setProgressDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.progress_threshold_coral));
            } else if (used >= limit) {
                tvStatus.setText("Held");
                tvStatus.setBackgroundResource(R.drawable.bg_pill_coral_soft);
                tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
                pb.setProgressDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.progress_threshold_coral));
            } else {
                tvStatus.setText(FormatUtil.formatMinutesCompact(limit - used) + " left");
                tvStatus.setBackgroundResource(R.drawable.bg_pill_teal_soft);
                tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
                pb.setProgressDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.progress_threshold_teal));
            }

            card.setOnClickListener(v -> showGroupSheet(group, used));
            guardedAppsContainer.addView(card);
        }
    }

    private void showGroupSheet(AppGroup group, int used) {
        String[] actions = {"Edit group & apps", "Ask Aetheris for a pass", "Delete group"};
        new AlertDialog.Builder(requireContext())
                .setTitle(group.name + " (" + used + "m / " + group.thresholdMinutes + "m)")
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        GroupEditorDialog.show(requireContext(), group, this::refreshUi);
                    } else if (which == 1 && getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).openCompanionForApp(group.name);
                    } else if (which == 2) {
                        store.deleteAppGroup(group.id);
                        refreshUi();
                    }
                })
                .show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
