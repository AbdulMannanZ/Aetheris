package com.aetheris.app.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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
import com.aetheris.app.ai.AetherisAiEngine;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.AppGroup;
import com.aetheris.app.ui.onboarding.OnboardingActivity;
import com.aetheris.app.ui.recap.WeeklyRecapActivity;
import com.aetheris.app.util.FormatUtil;
import com.aetheris.app.util.PermissionHelper;
import com.aetheris.app.util.UsageTracker;

import java.util.List;
import java.util.Map;

public class AppsFragment extends Fragment {
    private AetherisStore store;

    private TextView tvPermUsage, tvPermAccess, tvPermNotif;
    private TextView btnGentle, btnBalanced, btnFirm, tvGeminiStatus, btnSaveKey;
    private EditText etGeminiKey;
    private LinearLayout groupsContainer;
    private AetherisAiEngine verifyEngine;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_apps, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        store = AetherisStore.get(requireContext());

        tvPermUsage = view.findViewById(R.id.tvPermUsageStatus);
        tvPermAccess = view.findViewById(R.id.tvPermAccessStatus);
        tvPermNotif = view.findViewById(R.id.tvPermNotifStatus);
        btnGentle = view.findViewById(R.id.btnStrictGentle);
        btnBalanced = view.findViewById(R.id.btnStrictBalanced);
        btnFirm = view.findViewById(R.id.btnStrictFirm);
        etGeminiKey = view.findViewById(R.id.etGeminiKey);
        tvGeminiStatus = view.findViewById(R.id.tvGeminiStatus);
        btnSaveKey = view.findViewById(R.id.btnSaveKey);
        groupsContainer = view.findViewById(R.id.allAppsContainer);
        verifyEngine = new AetherisAiEngine(requireContext());

        view.findViewById(R.id.btnRecapFromApps).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), WeeklyRecapActivity.class)));

        view.findViewById(R.id.rowPermUsage).setOnClickListener(v ->
                PermissionHelper.openUsageAccessSettings(requireContext()));
        view.findViewById(R.id.rowPermAccessibility).setOnClickListener(v ->
                PermissionHelper.openAccessibilitySettings(requireContext()));
        view.findViewById(R.id.rowPermNotifications).setOnClickListener(v ->
                PermissionHelper.openAppNotificationSettings(requireContext()));

        btnGentle.setOnClickListener(v -> selectStrictness(v, AetherisStore.STRICTNESS_GENTLE));
        btnBalanced.setOnClickListener(v -> selectStrictness(v, AetherisStore.STRICTNESS_BALANCED));
        btnFirm.setOnClickListener(v -> selectStrictness(v, AetherisStore.STRICTNESS_FIRM));

        etGeminiKey.setText(store.getGeminiApiKey());
        updateGeminiStatusUi();
        btnSaveKey.setOnClickListener(v -> {
            String key = etGeminiKey.getText().toString().trim();
            btnSaveKey.setEnabled(false);
            btnSaveKey.setText("Testing…");
            tvGeminiStatus.setText("Verifying key & finding best Gemini model…");
            tvGeminiStatus.setBackgroundResource(R.drawable.bg_pill_neutral);
            tvGeminiStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_secondary));

            verifyEngine.verifyAndSelectModel(key, (ok, modelName, message) -> {
                if (!isAdded() || getContext() == null) return;
                btnSaveKey.setEnabled(true);
                btnSaveKey.setText("Test & Save");
                updateGeminiStatusUi();
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            });
        });

        view.findViewById(R.id.btnCreateGroupApps).setOnClickListener(v ->
                GroupEditorDialog.show(requireContext(), null, this::refreshGroupsUi));

        view.findViewById(R.id.btnReplayOnboarding).setOnClickListener(v -> {
            Intent i = new Intent(requireContext(), OnboardingActivity.class);
            i.putExtra(OnboardingActivity.EXTRA_REPLAY, true);
            startActivity(i);
        });
    }

    private void selectStrictness(View v, String mode) {
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        store.setStrictness(mode);
        updateStrictnessUi();
        String note = AetherisStore.STRICTNESS_FIRM.equals(mode)
                ? "Firm: 1 pass/day per group · 45m cooldown"
                : (AetherisStore.STRICTNESS_GENTLE.equals(mode)
                ? "Gentle: 3 passes/day per group · 10m cooldown"
                : "Balanced: 2 passes/day per group · 20m cooldown");
        Toast.makeText(requireContext(), note, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onResume() {
        super.onResume();
        updatePermissionBadges();
        updateStrictnessUi();
        updateGeminiStatusUi();
        refreshGroupsUi();
    }

    @Override
    public void onDestroyView() {
        if (verifyEngine != null) verifyEngine.shutdown();
        super.onDestroyView();
    }

    private void updateGeminiStatusUi() {
        if (tvGeminiStatus == null || getContext() == null) return;
        String key = store.getGeminiApiKey();
        if (key.isEmpty()) {
            tvGeminiStatus.setText("Offline gatekeeper active (add a key to enable Gemini)");
            tvGeminiStatus.setBackgroundResource(R.drawable.bg_pill_neutral);
            tvGeminiStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_secondary));
        } else if (store.isGeminiVerified()) {
            tvGeminiStatus.setText("✓ Connected live · " + store.getGeminiModel());
            tvGeminiStatus.setBackgroundResource(R.drawable.bg_pill_teal_soft);
            tvGeminiStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
        } else {
            String err = store.getGeminiLastError();
            tvGeminiStatus.setText(err.isEmpty() ? "Key saved — tap Test & Save to verify" : "⚠ " + err);
            tvGeminiStatus.setBackgroundResource(R.drawable.bg_pill_coral_soft);
            tvGeminiStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_coral_dark));
        }
    }

    public void refreshGroupsUi() {
        if (!isAdded() || getContext() == null || groupsContainer == null) return;
        groupsContainer.removeAllViews();
        List<AppGroup> groups = store.getAppGroups();
        if (groups.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("No groups yet. Tap \"+ Create new group\" above to bundle apps like Social, Games, or Browsers under one daily limit.");
            empty.setTextSize(13f);
            empty.setBackgroundResource(R.drawable.bg_card);
            empty.setPadding(dp(16), dp(18), dp(16), dp(18));
            empty.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_secondary));
            groupsContainer.addView(empty);
            return;
        }

        Map<String, Integer> usageMap = UsageTracker.getTodayUsageMinutesMap(requireContext());
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (AppGroup g : groups) {
            View card = inflater.inflate(R.layout.item_app_group, groupsContainer, false);
            TextView tvName = card.findViewById(R.id.tvGroupName);
            TextView tvMeta = card.findViewById(R.id.tvGroupUsageMeta);
            TextView tvStatus = card.findViewById(R.id.tvGroupStatusPill);
            LinearLayout iconsRow = card.findViewById(R.id.groupIconsRow);
            ProgressBar pb = card.findViewById(R.id.pbGroupUsage);

            int count = g.packageNames == null ? 0 : g.packageNames.size();
            int used = UsageTracker.getGroupUsageMinutes(g, usageMap);
            int limit = Math.max(5, g.thresholdMinutes);

            tvName.setText(g.name);
            tvMeta.setText(FormatUtil.formatMinutesCompact(used) + " / " + FormatUtil.formatMinutesCompact(limit)
                    + " · " + count + (count == 1 ? " app" : " apps"));
            tvStatus.setText("Edit");
            tvStatus.setBackgroundResource(R.drawable.bg_pill_teal_soft);
            tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
            pb.setProgress(Math.min(100, Math.round((used * 100f) / limit)));

            iconsRow.removeAllViews();
            if (g.packageNames != null) {
                int shown = 0;
                for (String pkg : g.packageNames) {
                    if (shown >= 6) break;
                    ImageView iv = new ImageView(requireContext());
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(26), dp(26));
                    lp.setMarginEnd(dp(6));
                    iv.setLayoutParams(lp);
                    iv.setImageDrawable(UsageTracker.loadAppIcon(requireContext(), pkg));
                    iconsRow.addView(iv);
                    shown++;
                }
            }

            card.setOnClickListener(v -> GroupEditorDialog.show(requireContext(), g, this::refreshGroupsUi));
            groupsContainer.addView(card);
        }
    }

    private void updatePermissionBadges() {
        stylePermBadge(tvPermUsage, PermissionHelper.hasUsageAccess(requireContext()));
        stylePermBadge(tvPermAccess, PermissionHelper.isAccessibilityEnabled(requireContext()));
        stylePermBadge(tvPermNotif, PermissionHelper.hasNotificationPermission(requireContext()));
    }

    private void stylePermBadge(TextView badge, boolean granted) {
        badge.setText(granted ? "Active" : "Enable");
        badge.setBackgroundResource(granted ? R.drawable.bg_pill_teal_soft : R.drawable.bg_pill_coral_soft);
        badge.setTextColor(ContextCompat.getColor(requireContext(),
                granted ? R.color.aetheris_teal : R.color.aetheris_coral_dark));
    }

    private void updateStrictnessUi() {
        String s = store.getStrictness();
        styleStrictBtn(btnGentle, AetherisStore.STRICTNESS_GENTLE.equals(s));
        styleStrictBtn(btnBalanced, AetherisStore.STRICTNESS_BALANCED.equals(s));
        styleStrictBtn(btnFirm, AetherisStore.STRICTNESS_FIRM.equals(s));
    }

    private void styleStrictBtn(TextView btn, boolean selected) {
        btn.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btn.setTextColor(ContextCompat.getColor(requireContext(), selected ? R.color.white : R.color.aetheris_ink));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
